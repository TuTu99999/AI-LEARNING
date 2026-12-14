"""Check real reading lookups accept 1, 2 and 5 words, and reject 6 words."""
import json
from eval_learning import BASE, ROOT, call, learner


def main():
    session, auth = learner('selection')
    checks = []
    try:
        story = call(session, 'GET', '/stories/31')
        text = story['content']
        for phrase in ['began', 'Rain began', 'walked to the bus stop']:
            start = text.index(phrase)
            result = call(session, 'POST', '/learning/lookup', json={
                'storyId': 31, 'startOffset': start, 'endOffset': start+len(phrase), 'selectedText': phrase})
            assert result['meaning'] and result['selectedText'] == phrase
            checks.append({'words': len(phrase.split()), 'selection': phrase, 'status': 200})
        phrase = 'Rain began just as Mai left'
        start = text.index(phrase)
        call(session, 'POST', '/learning/lookup', expected=400, json={
            'storyId': 31, 'startOffset': start, 'endOffset': start+len(phrase), 'selectedText': phrase})
        checks.append({'words': 6, 'status': 400})
        report = {'status': 'PASS', 'checks': checks, 'test_user_id': auth['userId']}
        (ROOT/'reports/reading-selection-integration.json').write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding='utf-8')
        print(json.dumps(report, ensure_ascii=True, indent=2))
    finally:
        session.post(BASE+'/auth/logout', json={key: auth[key] for key in ('accessToken', 'refreshToken')}, timeout=20)


if __name__ == '__main__':
    main()
