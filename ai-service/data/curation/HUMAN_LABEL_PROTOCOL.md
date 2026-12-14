# Two-rater labelling protocol

1. Remove names and other personal information before assignment.
2. Assign each case to two independent qualified raters. They must not see each
   other's labels.
3. Each rater records all four criterion bands, an overall band and concise
   evidence notes. Bands use 0.5 increments.
4. If the overall bands differ, a third qualified adjudicator records the final
   criterion bands, final overall band and rationale.
5. Route cases to either `development` or `golden` before model work begins.
   Never copy or move a golden response into an anchor/index.
6. Run `scripts/validate_golden_data.py`, then
   `scripts/prepare_phase2_data.py --semantic`.

Minimum release inventory: 100 Writing cases and 40 complete Speaking sessions
in the golden split. Speaking sessions must contain Parts 1, 2 and 3 and retain
the audio reference needed by the later audio-aware evaluation phase.

## Demo AI-silver exception

The project owner approved a separate `ai_silver` tier for the local demo. It
uses two independently recorded AI ratings and deterministic half-band
adjudication. AI-silver satisfies the Phase 2 demo data gate only. It must never
be reported as human-labelled or used to claim production IELTS accuracy.
