"""Drafts IELTS Reading questions for chosen passages with the local model, answers them blind and filters them.

usage: draft.py <passages.json> <out dir> <passage id>...
The model server is shared: every request waits until nobody else is using it and never replaces another loaded model.
"""
import json
import os
import random
import sys
import time
import urllib.request

from checks import gap_sentence, reject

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


def draft(passage):
    text = '\n\n'.join(f'{chr(65 + i)}. {p}' for i, p in enumerate(passage['paragraphs']))
    source = f'\n\nPASSAGE\n{text}'
    shuffle = random.Random(passage['id'])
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

    reply = ask(RULES + """
Write 7 multiple-choice questions on ideas, reasons and purposes, not on single words. "right" is the only correct answer.
"wrong" has 3 options that the passage shows to be wrong or never supports; none of them may also be true. Keep all four similar in length.""" + source,
                obj(questions=arr(obj(question=TEXT, right=TEXT, wrong=arr(TEXT, 3), evidence=TEXT), 7)), 1800)
    for item in reply['questions']:
        options = [item['right'], *item['wrong']]
        shuffle.shuffle(options)
        questions.append({'type': 'CHOICE', 'prompt': item['question'], 'options': options,
                          'answers': [chr(65 + options.index(item['right']))], 'evidence': item['evidence']})

    reply = ask(RULES + """
Write 9 sentence-completion questions. Each is one sentence that rewords an idea of the passage and lacks one term.
"answer" is one to three words copied exactly from the passage, a specific noun phrase, not a common verb or adjective.
"before" is the sentence up to the missing term, "after" the rest. Do not write the answer in "before" or "after".""" + source,
                obj(questions=arr(obj(before=TEXT, answer=TEXT, after=TEXT, evidence=TEXT), 9)), 1500)
    questions += [{'type': 'COMPLETION', 'prompt': gap_sentence(q['before'], q['after']), 'options': [],
                   'answers': [q['answer']], 'evidence': q['evidence']} for q in reply['questions']]

    count = len(passage['paragraphs'])
    reply = ask(RULES + f"""
Write one heading of 4 to 9 words for each of the {count} paragraphs, in order, giving its main idea, and 3 extra headings that fit no paragraph.
"evidence" is the sentence of that paragraph that best shows its main idea.""" + source,
                obj(headings=arr(obj(heading=TEXT, evidence=TEXT), count), extra=arr(TEXT, 3)), 900)
    options = [h['heading'] for h in reply['headings']] + reply['extra']
    shuffle.shuffle(options)
    questions += [{'type': 'HEADING', 'prompt': f'Paragraph {chr(65 + i)}', 'options': options,
                   'answers': [chr(65 + options.index(h['heading']))], 'evidence': h['evidence']} for i, h in enumerate(reply['headings'])]

    order = list(range(len(questions)))
    shuffle.shuffle(order)
    blind = {}
    for kind, how, answer in (
            ('TFNG', 'Answer TRUE, FALSE or NOT GIVEN. NOT GIVEN means the passage neither says nor contradicts it.', {'enum': ['TRUE', 'FALSE', 'NOT GIVEN']}),
            ('CHOICE', 'Answer with the letter of the only correct option.', {'enum': list('ABCD')}),
            ('COMPLETION', 'Fill each gap with one to three words copied from the passage.', TEXT),
            ('HEADING', 'Choose the letter of the heading that fits each paragraph.', {'enum': [chr(65 + i) for i in range(len(options))]})):
        chosen = [i for i in order if questions[i]['type'] == kind]
        lines = []
        for number, i in enumerate(chosen, 1):
            q = questions[i]
            letters = '' if kind == 'HEADING' else ''.join(f'\n   {chr(65 + k)}. {o}' for k, o in enumerate(q['options']))
            lines.append(f"{number}. {q['prompt']}{letters}")
        shown = '\n\nHEADINGS\n' + '\n'.join(f'{chr(65 + k)}. {o}' for k, o in enumerate(options)) if kind == 'HEADING' else ''
        reply = ask(f'Answer these IELTS Reading questions from the passage only. {how}{source}{shown}\n\nQUESTIONS\n' + '\n'.join(lines),
                    obj(answers=arr(answer, len(chosen))), 600)
        blind.update(zip(chosen, reply['answers']))

    for i, q in enumerate(questions):
        q['id'] = f"{passage['id']}-{i + 1:02d}"
        q['blind'] = blind[i]
        q['rejected'] = reject(q, passage, blind[i])
    return {'passage': passage, 'questions': questions}


if __name__ == '__main__':
    with open(sys.argv[1], encoding='utf-8') as file:
        known = {p['id']: p for p in json.load(file)}
    out = sys.argv[2]
    os.makedirs(out, exist_ok=True)
    for wanted in sys.argv[3:]:
        started = time.time()
        result = draft(known[wanted])
        with open(os.path.join(out, f'{wanted}.json'), 'w', encoding='utf-8') as file:
            json.dump(result, file, ensure_ascii=False, indent=1)
        kept = [q['type'] for q in result['questions'] if not q['rejected']]
        print(wanted, f'{time.time() - started:.0f}s', len(result['questions']), 'drafted,', len(kept), 'kept',
              {k: kept.count(k) for k in ('TFNG', 'CHOICE', 'COMPLETION', 'HEADING')}, flush=True)
