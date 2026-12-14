# IELTS corpus curation

Runtime retrieval must only use records with `workflow_status=APPROVED` and
`split=anchor`. Files ending in `_candidates.jsonl` are quarantined migration
output and must not be indexed automatically.

Directory roles:

- `rubrics/`: versioned source manifests and normalized criterion documents.
- `anchors/`: retrieval examples. Legacy imports start as unverified candidates.
- `development/`: labelled hold-out cases allowed for offline evaluation and
  calibration analysis; these records are excluded from every runtime retrieval
  index. Expected labels must never be inserted into runtime agent prompts.
- `golden/`: locked evaluation cases; `label_tier` distinguishes human-gold from
  owner-approved AI-silver. Never use either tier for retrieval or prompt tuning.
- `question_bank/`: unscored Speaking prompts in their own corpus/index.
- `licenses/`: source and permitted-use registry.
- `reports/`: generated duplicate, leakage, distribution and agreement reports.

Files ending in `_approved.jsonl` mirror the approved runtime corpus. Candidate
files are kept empty when no draft records remain.

Run `python scripts/prepare_phase2_data.py --semantic` after changing a corpus.
The command exits successfully when the demo AI-silver gate passes. Production
limitations remain explicit in `production_blockers` until human-gold and
audio-aware Speaking targets are satisfied.
