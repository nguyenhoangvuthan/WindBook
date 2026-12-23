"""Automatic checks for drafted IELTS Reading questions. A question that passes still needs a human-style key review."""
import re

COPIED_WORDS = 8
GAP = '____'


def norm(text):
    text = text.replace('’', "'").replace('‘', "'")
    return ' '.join(re.findall(r"[a-z0-9]+(?:'[a-z]+)?", text.lower()))


def bare(text):
    return re.sub(r'^(the|a|an) ', '', norm(text))


def unnumbered(text):
    """Drops the list number a model likes to put before a question or an answer."""
    return re.sub(r'^\s*\d{1,2}[.)]\s+', '', text)


def gap_sentence(sentence, answer):
    """Replaces [answer] in [sentence] with a gap, or returns None unless it occurs exactly once as whole words."""
    pattern = r'(?<!\w)' + re.escape(answer.strip()).replace('’', "'").replace("'", "['’]") + r'(?!\w)'
    gapped, count = re.subn(pattern, GAP, sentence, flags=re.I)
    return gapped if count == 1 else None


def reject(question, passage, blind):
    """Returns why [question] cannot be used, or None. [blind] is the answer given without seeing the key."""
    text = f" {norm(' '.join(passage['paragraphs']))} "
    kind, prompt, answers = question['type'], question['prompt'], question['answers']
    evidence = norm(question['evidence'])
    if answers != ['NOT GIVEN'] and (len(evidence.split()) < 3 or f' {evidence} ' not in text):
        return 'evidence'
    if kind == 'COMPLETION':
        if len(re.findall(r'_{2,}', prompt)) != 1:
            return 'gap'
        for answer in answers:
            value = norm(answer)
            if not 1 <= len(answer.split()) <= 3 or f' {value} ' not in text or f' {value} ' in f' {norm(prompt)} ':
                return 'answer'
    if kind in ('CHOICE', 'HEADING'):
        options = [norm(o) for o in question['options']]
        letters = [chr(65 + i) for i in range(len(options))]
        if len(set(options)) != len(options) or '' in options or answers[0] not in letters:
            return 'options'
    words = norm(prompt.replace(GAP, ' ')).split()
    if kind != 'HEADING' and any(f" {' '.join(words[i:i + COPIED_WORDS])} " in text for i in range(len(words) - COPIED_WORDS + 1)):
        return 'copied'
    same = bare(blind) in [bare(a) for a in answers] if kind == 'COMPLETION' else blind == answers[0]
    return None if same else 'blind'
