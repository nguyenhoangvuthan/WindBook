"""Drafts IELTS Reading questions for chosen passages with the local model, answers them blind and filters them.

usage: draft.py [--only TFNG|CHOICE|COMPLETION|HEADING] <passages.json> <out dir> <passage id>...
The model server is shared: every request waits until nobody else is using it and never replaces another loaded model.
"""
import json
import os
import random
import sys
import time
import urllib.request

from checks import GAP, gap_sentence, reject, unnumbered

SERVER, WORKER, MODEL = 'http://127.0.0.1:8080', 'http://127.0.0.1:5800', 'code-think'
TEXT = {'type': 'string'}


def obj(**fields):
    return {'type': 'object', 'properties': fields, 'required': list(fields), 'additionalProperties': False}


def arr(item, count):
    return {'type': 'array', 'items': item, 'minItems': count, 'maxItems': count}


def get(url):
    with urllib.request.urlopen(url, timeout=5) as reply:
        return json.load(reply)


def in_use():
    running = get(f'{SERVER}/running')['running']
    if not running:
        return False
    if running[0]['model'] != MODEL:
        return True
    try:
        return any(slot['is_processing'] for slot in get(f'{WORKER}/slots'))
    except OSError:
        return True


def wait_until_free(limit=900):
    started = time.time()
    while in_use():
        if time.time() - started > limit:
            sys.exit('The model is still in use by another program; try again later.')
        time.sleep(2)


def ask(prompt, schema, tokens):
    wait_until_free()
    body = {'model': MODEL, 'messages': [{'role': 'user', 'content': prompt}], 'max_tokens': tokens, 'temperature': 0.3,
            'chat_template_kwargs': {'enable_thinking': False},
            'response_format': {'type': 'json_schema', 'json_schema': {'name': 'reply', 'schema': schema}}}
    request = urllib.request.Request(f'{SERVER}/v1/chat/completions', json.dumps(body).encode(), {'Content-Type': 'application/json'})
    with urllib.request.urlopen(request, timeout=300) as reply:
        return json.loads(json.load(reply)['choices'][0]['message']['content'])


RULES = """You write IELTS Academic Reading questions at band 7 to 8 for the passage below.
Use your own words: never copy more than five words in a row from the passage into a question.
Every question must be answerable from the passage alone. "evidence" is one sentence or clause copied exactly from the passage."""


def statements(passage, source, shuffle):
    questions = []
    claim = obj(statement=TEXT, evidence=TEXT)
    reply = ask(RULES + """
Write statements for a True / False / Not Given task, spread over the whole passage.
- "true": 4 statements the passage clearly says, reworded.
- "false": 4 statements the passage clearly contradicts. The evidence is the sentence that contradicts them.
- "not_given": 4 statements about people or things in the passage, on a detail the passage never tells. They must sound plausible, and
  the passage must neither support nor contradict them. "evidence" is empty.""" + source,
                obj(true=arr(claim, 4), false=arr(claim, 4), not_given=arr(claim, 4)), 1800)
    for key, answer in (('true', 'TRUE'), ('false', 'FALSE'), ('not_given', 'NOT GIVEN')):
        questions += [{'type': 'TFNG', 'prompt': c['statement'], 'options': [], 'answers': [answer],
                       'evidence': '' if key == 'not_given' else c['evidence']} for c in reply[key]]
    return questions


def choices(passage, source, shuffle):
    questions = []
    reply = ask(RULES + """
Write 7 multiple-choice questions on ideas, reasons and purposes, not on single words. "right" is the only correct answer.
"wrong" has 3 options that the passage shows to be wrong or never supports; none of them may also be true. Keep all four similar in length.""" + source,
                obj(questions=arr(obj(question=TEXT, right=TEXT, wrong=arr(TEXT, 3), evidence=TEXT), 7)), 1800)
    for item in reply['questions']:
        options = [item['right'], *item['wrong']]
        shuffle.shuffle(options)
        questions.append({'type': 'CHOICE', 'prompt': unnumbered(item['question']), 'options': options,
                          'answers': [chr(65 + options.index(item['right']))], 'evidence': item['evidence']})
    return questions


def completions(passage, source, shuffle):
    """One request per paragraph: asked about the whole passage at once, the model copies its first sentences."""
    questions = []
    for paragraph in passage['paragraphs']:
        reply = ask(f"""You write sentence-completion questions for IELTS Academic Reading at band 7 to 8.
From the paragraph below make 2 items, on two different sentences.
"evidence": one sentence copied exactly from the paragraph.
"term": a specific noun phrase of one to three words copied exactly from that evidence, the detail a reader has to find.
"statement": what the evidence means, told to a friend in everyday words of your own. Change the word order, replace the verbs and adjectives
with synonyms, and keep only the term unchanged. It must be a complete sentence that contains the term.

PARAGRAPH
{paragraph}""", obj(items=arr(obj(evidence=TEXT, term=TEXT, statement=TEXT), 2)), 500)
        questions += [{'type': 'COMPLETION', 'prompt': gap_sentence(q['statement'], q['term']) or q['statement'], 'options': [],
                       'answers': [q['term']], 'evidence': q['evidence']} for q in reply['items']]
    return questions


def headings(passage, source, shuffle):
    questions = []
    count = len(passage['paragraphs'])
    reply = ask(RULES + f"""
Write one heading of 4 to 9 words for each of the {count} paragraphs, in order, giving its main idea, and 3 extra headings that fit no paragraph.
"evidence" is the sentence of that paragraph that best shows its main idea.""" + source,
                obj(headings=arr(obj(heading=TEXT, evidence=TEXT), count), extra=arr(TEXT, 3)), 900)
    options = [h['heading'] for h in reply['headings']] + reply['extra']
    shuffle.shuffle(options)
    questions += [{'type': 'HEADING', 'prompt': f'Paragraph {chr(65 + i)}', 'options': options,
                   'answers': [chr(65 + options.index(h['heading']))], 'evidence': h['evidence']} for i, h in enumerate(reply['headings'])]
    return questions


WRITERS = {'TFNG': statements, 'CHOICE': choices, 'COMPLETION': completions, 'HEADING': headings}


def draft(passage, kinds=tuple(WRITERS)):
    text = '\n\n'.join(f'{chr(65 + i)}. {p}' for i, p in enumerate(passage['paragraphs']))
    source = f'\n\nPASSAGE\n{text}'
    shuffle = random.Random(passage['id'])
    questions = [q for kind in kinds for q in WRITERS[kind](passage, source, shuffle)]
    order = list(range(len(questions)))
    shuffle.shuffle(order)
    blind = {}
    for kind, how, answer in (
            ('TFNG', 'Answer TRUE, FALSE or NOT GIVEN. NOT GIVEN means the passage neither says nor contradicts it.', {'enum': ['TRUE', 'FALSE', 'NOT GIVEN']}),
            ('CHOICE', 'Answer with the letter of the only correct option.', {'enum': list('ABCD')}),
            ('COMPLETION', 'Fill each gap with one to three words copied from the passage.', TEXT),
            ('HEADING', 'Choose the letter of the heading that fits each paragraph.', {'enum': list('ABCDEFGHIJKLMNOP')})):
        # A completion without a gap has no answer to give and would shift the others.
        chosen = [i for i in order if questions[i]['type'] == kind and (kind != 'COMPLETION' or GAP in questions[i]['prompt'])]
        if not chosen:
            continue
        lines = []
        for number, i in enumerate(chosen, 1):
            q = questions[i]
            letters = '' if kind == 'HEADING' else ''.join(f'\n   {chr(65 + k)}. {o}' for k, o in enumerate(q['options']))
            lines.append(f"{number}. {q['prompt']}{letters}")
        shown = '\n\nHEADINGS\n' + '\n'.join(f'{chr(65 + k)}. {o}' for k, o in enumerate(questions[chosen[0]]['options'])) if kind == 'HEADING' else ''
        reply = ask(f'Answer these IELTS Reading questions from the passage only. {how}{source}{shown}\n\nQUESTIONS\n' + '\n'.join(lines),
                    obj(answers=arr(answer, len(chosen))), 600)
        blind.update(zip(chosen, map(unnumbered, reply['answers'])))

    for i, q in enumerate(questions):
        q['id'] = f"{passage['id']}-{q['type'][:2].lower()}{i + 1:02d}"
        q['blind'] = blind.get(i, '')
        q['rejected'] = reject(q, passage, q['blind'])
    return {'passage': passage, 'questions': questions}


if __name__ == '__main__':
    arguments = sys.argv[1:]
    only = arguments[1] if arguments[0] == '--only' else None
    source_file, out, *wanted_ids = arguments[2:] if only else arguments
    with open(source_file, encoding='utf-8') as file:
        known = {p['id']: p for p in json.load(file)}
    os.makedirs(out, exist_ok=True)
    for wanted in wanted_ids:
        started = time.time()
        result = draft(known[wanted], (only,) if only else tuple(WRITERS))
        with open(os.path.join(out, f"{wanted}{'-' + only if only else ''}.json"), 'w', encoding='utf-8') as file:
            json.dump(result, file, ensure_ascii=False, indent=1)
        kept = [q['type'] for q in result['questions'] if not q['rejected']]
        print(wanted, f'{time.time() - started:.0f}s', len(result['questions']), 'drafted,', len(kept), 'kept',
              {k: kept.count(k) for k in WRITERS}, flush=True)
