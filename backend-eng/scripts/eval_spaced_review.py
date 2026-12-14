"""Exercise the real scheduler API with isolated demo learners, without touching user progress."""
import json
from concurrent.futures import ThreadPoolExecutor
from eval_learning import BASE, ROOT, call, learner, sql


def literal(value):
    return "CONVERT(0x" + value.encode("utf-8").hex() + " USING utf8mb4)"


def fixture(user_id, term, reviewed=False, future=False):
    fields = {
        'user_id': str(int(user_id)), 'term': literal(term), 'normalized_term': literal(term),
        'meaning': literal('kiên cường; có khả năng phục hồi'),
        'quiz_question': literal('What does ' + term + ' mean?'),
        'option_one': literal('resilient'), 'option_two': literal('fragile'),
        'option_three': literal('slow'), 'option_four': literal('quiet'),
        'correct_answer': literal('resilient'), 'confidence': '1.0', 'active': '1',
        'next_review_at': 'UTC_TIMESTAMP()+INTERVAL 1 DAY' if future else 'UTC_TIMESTAMP()-INTERVAL 1 SECOND',
        'create_at': 'UTC_TIMESTAMP()', 'update_at': 'UTC_TIMESTAMP()',
        'review_count': '5' if reviewed else '0', 'correct_streak': '3' if reviewed else '0',
        'interval_days': '6' if reviewed else '0', 'review_version': '0',
        'example': literal('She remained resilient after the setback.'),
    }
    if reviewed:
        fields.update(srs_version=literal('sm2-learning-v1'), review_state=literal('REVIEW'),
                      learning_step='0', review_repetitions='2', ease_factor='2.5', lapses='0')
    return int(sql('INSERT INTO user_vocabulary_quizzes (' + ','.join(fields) + ') VALUES (' +
                   ','.join(fields.values()) + '); SELECT LAST_INSERT_ID();'))


def make_due(card):
    sql(f'UPDATE user_vocabulary_quizzes SET next_review_at=UTC_TIMESTAMP()-INTERVAL 1 SECOND WHERE id={card}')


def reveal(session, card, version=0):
    return call(session, 'POST', f'/learning/review/{card}/reveal', json={'reviewVersion': version})


def rate(session, answer, rating, expected=200):
    return call(session, 'POST', f"/learning/review/{answer['id']}/rate", expected=expected,
                json={'reviewVersion': answer['reviewVersion'], 'attemptToken': answer['attemptToken'], 'rating': rating})


def main():
    sessions = []
    checks = []
    try:
        alice, auth = learner('srs'); sessions.append((alice, auth))
        bob, bob_auth = learner('srs-owner'); sessions.append((bob, bob_auth))
        new = fixture(auth['userId'], 'resilient')
        hard = fixture(auth['userId'], 'adapt', reviewed=True)
        lapse = fixture(auth['userId'], 'persist', reviewed=True)
        future = fixture(auth['userId'], 'navigate', future=True)
        due = call(alice, 'GET', '/learning/review/due')
        assert {card['id'] for card in due} == {new, hard, lapse}
        assert all('meaning' not in card and 'correctAnswer' not in card for card in due)
        call(alice, 'POST', f'/learning/review/{future}/reveal', expected=409, json={'reviewVersion': 0})
        call(bob, 'POST', f'/learning/review/{new}/reveal', expected=404, json={'reviewVersion': 0})
        call(bob, 'POST', f'/learning/review/{new}/rate', expected=404,
             json={'reviewVersion': 0, 'attemptToken': 'invalid', 'rating': 'GOOD'})
        call(alice, 'POST', f'/learning/review/{new}/rate', expected=409,
             json={'reviewVersion': 0, 'attemptToken': 'invalid', 'rating': 'GOOD'})
        checks.append('Due-only queue, hidden answer, account isolation and reveal-before-rating')

        front = reveal(alice, new)
        assert front['attemptToken'] == reveal(alice, new)['attemptToken']
        assert int(sql(f'SELECT review_count FROM user_vocabulary_quizzes WHERE id={new}')) == 0
        assert {r['rating']: r['delaySeconds'] for r in front['ratings']} == {
            'AGAIN': 60, 'HARD': 300, 'GOOD': 600, 'EASY': 345600}
        first = rate(alice, front, 'GOOD')
        assert first['state'] == 'LEARNING' and first['delaySeconds'] == 600
        rate(alice, front, 'GOOD', expected=409)
        saved = call(alice, 'POST', f'/learning/cards/{new}/activate')
        assert saved['nextReviewAt'] == first['nextReviewAt'] and saved['reviewCount'] == 1
        make_due(new)
        second = rate(alice, reveal(alice, new, 1), 'GOOD')
        assert second['state'] == 'REVIEW' and second['delaySeconds'] == 86400
        checks.append('Learning 10 minutes -> 1 day, reveal is read-only for progress, replay/resave protection')

        answer = reveal(alice, hard)
        assert {r['rating']: r['delaySeconds'] for r in answer['ratings']} == {
            'AGAIN': 60, 'HARD': 8*86400, 'GOOD': 15*86400, 'EASY': 20*86400}
        assert rate(alice, answer, 'HARD')['delaySeconds'] == 8*86400
        assert float(sql(f'SELECT ease_factor FROM user_vocabulary_quizzes WHERE id={hard}')) == 2.36
        lost = rate(alice, reveal(alice, lapse), 'AGAIN')
        assert lost['state'] == 'RELEARNING' and lost['delaySeconds'] == 60
        assert sql(f'SELECT lapses FROM user_vocabulary_quizzes WHERE id={lapse}') == '1'
        make_due(lapse)
        rate(alice, reveal(alice, lapse, 1), 'AGAIN')
        assert sql(f'SELECT lapses FROM user_vocabulary_quizzes WHERE id={lapse}') == '1'
        checks.append('Adaptive long-term intervals, forgetting/relearning and no repeated lapse penalty')

        make_due(new)
        answer = reveal(alice, new, 2)
        body = {'reviewVersion': 2, 'attemptToken': answer['attemptToken'], 'rating': 'EASY'}
        with ThreadPoolExecutor(max_workers=2) as executor:
            responses = list(executor.map(lambda _: alice.post(BASE+f'/learning/review/{new}/rate', json=body, timeout=30), range(2)))
        assert sorted(response.status_code for response in responses) == [200, 409]
        assert sql(f'SELECT COUNT(*) FROM vocabulary_reviews WHERE card_id={new} AND review_version=2') == '1'
        checks.append('Concurrent double rating commits exactly one history event')

        make_due(future)
        expired = reveal(alice, future)
        sql(f'UPDATE user_vocabulary_quizzes SET revealed_at=UTC_TIMESTAMP()-INTERVAL 31 MINUTE WHERE id={future}')
        rate(alice, expired, 'GOOD', expected=409)
        renewed = reveal(alice, future)
        assert renewed['attemptToken'] != expired['attemptToken']
        rate(alice, renewed, 'GOOD')
        summary = call(alice, 'GET', '/learning/review/summary')
        assert summary['reviewedToday'] == 4
        checks.append('Expired attempt rotation; today counts distinct reviewed cards')

        ui, ui_auth = learner('srs-ui'); sessions.append((ui, ui_auth))
        ui_card = fixture(ui_auth['userId'], 'resilient')
        report = {'status': 'PASS', 'checks': checks, 'summary': summary,
                  'ui_fixture': {'username': sql(f"SELECT username FROM users WHERE id={int(ui_auth['userId'])}"),
                                 'user_id': ui_auth['userId'], 'card_id': ui_card}}
        (ROOT/'reports/spaced-review-integration.json').write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding='utf-8')
        print(json.dumps(report, ensure_ascii=True, indent=2))
    finally:
        for session, auth in sessions:
            session.post(BASE+'/auth/logout', json={key: auth[key] for key in ('accessToken', 'refreshToken')}, timeout=20)


if __name__ == '__main__':
    main()
