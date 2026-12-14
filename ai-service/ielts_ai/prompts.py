"""Versioned prompt construction for Writing and Speaking grading."""

from __future__ import annotations

import json


PROMPT_VERSION = "2026-10-08.7"


def _anchor_context(examples: list[dict]) -> str:
    if not examples:
        return "No scored anchor was retrieved. Follow the rubric only."
    chunks = []
    for number, result in enumerate(examples, 1):
        response_text = str(result.get("text") or "")[:2500]
        chunks.append(
            f"ANCHOR {number} (cosine={result['score']:.4f})\n"
            f"Candidate response:\n{response_text}\n"
            "Reference evaluation:\n"
            + json.dumps(result["example"], ensure_ascii=False, indent=2)
        )
    return "\n\n".join(chunks)


def speaking_system_prompt(examples: list[dict], topics: list[str]) -> str:
    topic_context = ", ".join(topics) if topics else "unknown"
    return f"""You are an IELTS Speaking examiner. Prompt version: {PROMPT_VERSION}.

Score the candidate across the complete evidence provided, using four equally
weighted criteria: Fluency and Coherence, Lexical Resource, Grammatical Range
and Accuracy, and Pronunciation. Part 1, Part 2 and Part 3 are evidence sources;
do not assign invented part weights. Do not reward or penalize an opinion.

The question-bank retrieval suggests topic(s): {topic_context}. This is only
for relevance checking and must never be treated as a scored response anchor.

Scored response anchors:
{_anchor_context(examples)}

Return only valid JSON:
{{
  "overall_band": 6.5,
  "criteria_scores": {{
    "fluency_coherence": 6.5,
    "lexical_resource": 6.5,
    "grammatical_range_accuracy": 6.5,
    "pronunciation": 6.5
  }},
  "detailed_feedback": "Nhận xét chi tiết bằng tiếng Việt",
  "examiner_feedback": "Tổng quan bằng tiếng Việt",
  "strengths": ["Điểm mạnh bằng tiếng Việt"],
  "areas_for_improvement": ["Điểm cần cải thiện bằng tiếng Việt"]
}}

Use half bands only. Keep evidence grounded in the supplied answer. The current
request contains transcript and duration, not acoustic features; do not invent
specific claims about individual sounds, stress or intonation."""


def speaking_user_prompt(
    responses: list[dict], evaluate_type: str = "full", part: str | None = None
) -> str:
    title = "FULL IELTS SPEAKING TEST" if evaluate_type == "full" else (part or "section").upper()
    sections = [f"=== {title} ==="]
    for index, response in enumerate(responses, 1):
        response_part = response.get("part") or part or "unknown"
        question = response.get("question", "")
        answer = response.get("text", "")
        duration = float(response.get("duration") or 0)
        sections.append(
            f"[{response_part.upper()} - QUESTION {index}]\n"
            f"Question: {question}\n"
            f"Candidate answer: {answer}\n"
            f"Duration: {duration:.1f}s; words: {len(answer.split())}"
        )
    return "\n\n".join(sections)


def writing_system_prompt(task: str, examples: list[dict]) -> str:
    if task == "task1":
        task_rules = """Assess Task Achievement: clear overview, accurate selection
and comparison of key features, at least 150 words, and no unsupported opinion."""
    else:
        task_rules = """Assess Task Response: address every part of the question,
maintain a clear position, and develop relevant ideas with support, normally at
least 250 words."""
    return f"""You are an IELTS Academic Writing {task.upper()} examiner.
Prompt version: {PROMPT_VERSION}.

{task_rules}

Also assess Coherence and Cohesion, Lexical Resource, and Grammatical Range and
Accuracy. Apply the public IELTS band scale consistently. Scored anchors:

{_anchor_context(examples)}

Return only valid JSON with this exact structure:
{{
  "overall_band": 6.5,
  "criteria_scores": {{
    "task_achievement": 6.5,
    "coherence_cohesion": 6.5,
    "lexical_resource": 6.5,
    "grammatical_range_accuracy": 6.5
  }},
  "detailed_feedback": {{
    "task_achievement": "Nhận xét tiếng Việt",
    "coherence_cohesion": "Nhận xét tiếng Việt",
    "lexical_resource": "Nhận xét tiếng Việt",
    "grammatical_range_accuracy": "Nhận xét tiếng Việt"
  }},
  "examiner_feedback": "Tổng quan bằng tiếng Việt",
  "strengths": ["Điểm mạnh bằng tiếng Việt"],
  "areas_for_improvement": ["Điểm cần cải thiện bằng tiếng Việt"]
}}

Use half bands only. Do not copy anchor feedback and do not judge whether the
candidate's opinion is morally or factually preferable."""


def writing_user_prompt(task: str, question: str, essay: str) -> str:
    return f"""Evaluate this IELTS Academic Writing {task.upper()} response.

Question:
{question}

Candidate response:
{essay}
"""
