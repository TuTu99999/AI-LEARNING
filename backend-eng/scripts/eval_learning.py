"""End-to-end checks against the local Docker demo; creates two isolated test learners."""
import json
import os
import subprocess
import time
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
from pathlib import Path

import requests

ROOT = Path(__file__).resolve().parents[2]
BASE = os.getenv('LEARNING_TEST_API', 'http://localhost:8088/api')
checks = []


def call(session, method, path, expected=200, **kwargs):
    response = session.request(method, BASE + path, timeout=150, **kwargs)
    assert response.status_code == expected, f'{method} {path}: {response.status_code} {response.text[:180]}'
    return response.json().get('result') if expected == 200 else response


def learner(suffix):
    stamp = str(time.time_ns())
    username = f'learning-eval-{suffix}-{stamp[-9:]}'
    password = 'LearningTest@123'
    session = requests.Session()
    response = session.post(BASE + '/users', json={'username': username, 'password': password, 'fullName': 'Learning Eval',
        'email': username + '@example.invalid', 'phoneNumber': '0' + stamp[-9:], 'gender': 'OTHER', 'dob': '2000/01/01'}, timeout=30)
    assert response.ok, f'Registration failed: {response.status_code}'
    auth = call(session, 'POST', '/auth/login', json={'username': username, 'password': password})
    session.headers['Authorization'] = 'Bearer ' + auth['accessToken']
    return session, auth


def sql(query):
    environment = dict(os.environ, DOCKER_CONFIG=str(ROOT / 'docker/client'))
    return subprocess.check_output(['docker', 'compose', 'exec', '-T', 'english', 'mariadb', '--socket=/run/mysqld/mysqld.sock',
        '-u', 'root', 'elearning2', '-N', '-e', query], cwd=ROOT, env=environment, text=True, encoding='utf-8').strip()


def main():
    alice, auth_a = learner('a')
    bob, auth_b = learner('b')
    try:
        stories = call(alice, 'GET', '/stories?level=BEGINNER')
        assert stories
        story = call(alice, 'GET', f"/stories/{stories[0]['id']}")
        assert story['content'] and story['translation']
        text = story['content']; term = 'umbrella'; start = text.lower().index(term)
        payload = {'storyId': story['story']['id'], 'startOffset': start, 'endOffset': start + len(term), 'selectedText': text[start:start + len(term)]}
        invalid = dict(payload, selectedText='forged')
        call(alice, 'POST', '/learning/lookup', expected=400, json=invalid)
        checks.append('Bilingual story and invalid selection validation')
        mark = call(alice, 'POST', '/learning/lookup', json=payload)
        assert mark['meaning'] and not mark['savedForReview']
        same = call(alice, 'POST', '/learning/lookup', json=payload)
        assert same['id'] == mark['id']
        saved = call(alice, 'GET', f"/learning/stories/{payload['storyId']}/highlights")
        assert saved[0]['id'] == mark['id'] and saved[0]['selectedText'] == payload['selectedText']
        checks.append('Persistent yellow highlight, cached meaning, duplicate lookup')
        assert call(alice, 'GET', '/learning/review/summary')['total'] == 0
        assert call(bob, 'GET', f"/learning/stories/{payload['storyId']}/highlights") == []
        card_id = int(mark['cardId'])
        call(bob, 'POST', f'/learning/cards/{card_id}/activate', expected=404)
        call(bob, 'POST', f'/learning/review/{card_id}', expected=404, json={'selectedAnswer': 'x', 'reviewVersion': 0})
        call(bob, 'DELETE', f"/learning/highlights/{mark['id']}", expected=404)
        checks.append('Cross-account highlights/cards/review/delete isolation')
        # A phrase can overlap a previously looked-up word; this used to fail with HTTP 400.
        word_start = text.index('began')
        word = call(alice, 'POST', '/learning/lookup', json={
            'storyId': payload['storyId'], 'startOffset': word_start,
            'endOffset': word_start + 5, 'selectedText': 'began'})
        phrase_start = text.index('Rain began')
        phrase_payload = {'storyId': payload['storyId'], 'startOffset': phrase_start,
                          'endOffset': phrase_start + 10, 'selectedText': 'Rain began'}
        phrase = call(alice, 'POST', '/learning/lookup', json=phrase_payload)
        assert phrase['meaning'] and phrase['id'] != word['id']
        assert call(alice, 'POST', '/learning/lookup', json=phrase_payload)['id'] == phrase['id']
        checks.append('Fresh word lookup, overlapping phrase lookup and exact cached meaning')
        call(alice, 'POST', f'/learning/cards/{card_id}/activate')
        due = call(alice, 'GET', '/learning/review/due')
        assert len(due) == 1 and 'correctAnswer' not in due[0] and 'meaning' not in due[0]
        correct = sql(f'SELECT correct_answer FROM user_vocabulary_quizzes WHERE id={card_id}')
        wrong = next(option for option in due[0]['options'] if option != correct)
        result = call(alice, 'POST', f'/learning/review/{card_id}', json={'selectedAnswer': wrong, 'reviewVersion': 0})
        assert not result['correct'] and result['intervalDays'] == 0
        when = datetime.fromisoformat(result['nextReviewAt'].replace('Z', '+00:00'))
        assert 50 < (when - datetime.now(timezone.utc)).total_seconds() <= 70
        call(alice, 'POST', f'/learning/review/{card_id}', expected=409, json={'selectedAnswer': correct, 'reviewVersion': 0})
        assert call(alice, 'GET', '/learning/review/due') == []
        checks.append('Wrong answer schedules one-minute learning; replay blocked')
        # Advance only this test card to simulate the next review without waiting.
        sql(f'UPDATE user_vocabulary_quizzes SET next_review_at=UTC_TIMESTAMP()-INTERVAL 1 SECOND WHERE id={card_id}')
        body = {'selectedAnswer': correct, 'reviewVersion': result['reviewVersion']}
        with ThreadPoolExecutor(max_workers=2) as executor:
            responses = list(executor.map(lambda _: alice.post(BASE + f'/learning/review/{card_id}', json=body, timeout=30), range(2)))
        assert sorted(response.status_code for response in responses) == [200, 409]
        success = next(response.json()['result'] for response in responses if response.status_code == 200)
        assert success['correct'] and success['intervalDays'] == 0
        when = datetime.fromisoformat(success['nextReviewAt'].replace('Z', '+00:00'))
        assert 590 < (when - datetime.now(timezone.utc)).total_seconds() <= 610
        card = call(alice, 'POST', f'/learning/cards/{card_id}/activate')
        assert card['nextReviewAt'] == success['nextReviewAt'] and card['reviewCount'] == 2
        checks.append('Correct answer advances learning to ten minutes; concurrent submission and resave cannot reset progress')
        report = {'status': 'PASS', 'checks': checks, 'story_id': payload['storyId'], 'highlight_id': mark['id'], 'card_id': card_id,
                  'test_user_id': auth_a['userId'], 'next_review_at': success['nextReviewAt']}
        (ROOT / 'reports/learning-integration.json').write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding='utf-8')
        print(json.dumps(report, ensure_ascii=True, indent=2), flush=True)
    finally:
        for session, auth in [(alice, auth_a), (bob, auth_b)]:
            session.post(BASE + '/auth/logout', json={key: auth[key] for key in ('accessToken', 'refreshToken')}, timeout=20)


if __name__ == '__main__':
    main()
