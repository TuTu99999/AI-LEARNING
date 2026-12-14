# AI evaluation rollback runbook

## Trigger conditions

- Valid-request error rate reaches 1% over at least 20 submissions.
- p95 evaluation latency exceeds the configured SLO for 15 minutes.
- Mean absolute shadow score delta exceeds 1.0 band over at least 20 matched cases.
- Reviewer rate exceeds 30%, schema failures recur, or evidence validation regresses.

## Rollback

1. Set `AI_ROLLOUT_MODE=legacy` and `AI_CANARY_PERCENTAGE=0`.
2. Restart only the AI service workers; do not mutate completed evaluations.
3. Verify `/api/health` reports `rollout.mode=legacy`.
4. Verify `/internal/metrics` stops receiving new-pipeline samples.
5. Preserve version IDs, result hashes and aggregate metrics for incident review.
6. Requeue only jobs that are `FAILED`; never requeue `COMPLETED` jobs automatically.

## Recovery

Fix and evaluate on development data, lock a new config version, then repeat shadow
mode before restoring canary traffic. Never change model/provider silently.
