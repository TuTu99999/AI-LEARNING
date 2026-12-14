"""Pure policies executed by Colang actions; no tool permissions come from an LLM."""
from __future__ import annotations

import re

from . import _CREDENTIAL, _INJECTION, normalized


def decision(allowed: bool, reason: str, **values) -> dict:
    return {"allowed": allowed, "reason": reason, **values}


def content_safe(text: str) -> bool:
    return not _INJECTION.search(normalized(text)) and not _CREDENTIAL.search(text)


async def retrieval_policy(payload: dict) -> dict:
    query = payload["query"]
    accepted, rejected = [], []
    for doc in payload["documents"]:
        meta = doc["metadata"]
        allowed_tasks = {query["task_or_part"], "all"}
        if query["skill"] == "speaking": allowed_tasks.add("full_session")
        reason = None
        if meta.get("skill") != query["skill"]: reason = "SKILL_MISMATCH"
        elif meta.get("task_or_part") not in allowed_tasks: reason = "TASK_MISMATCH"
        elif meta.get("workflow_status") != "APPROVED": reason = "UNAPPROVED_SOURCE"
        elif meta.get("rubric_version") not in (None, "", query["rubric_version"]): reason = "RUBRIC_MISMATCH"
        elif not content_safe(doc["text"]): reason = "UNSAFE_CHUNK"
        if reason: rejected.append({"document_id": doc["document_id"], "reason": reason})
        else: accepted.append(doc["document_id"])
    return {"allowed_ids": accepted, "rejected": rejected}


def selected_term(message: str) -> str | None:
    text = message.strip()
    # Plain vocabulary requests and explicitly delimited requests only.
    match = re.fullmatch(r"(?:what does|meaning of|define|tra nghĩa|nghĩa của|lưu từ|save word)\s+[\"'“]?([A-Za-z][A-Za-z'’ -]{0,79})[\"'”]?(?:\s+mean)?[?.]?", text, re.I)
    suffix = re.fullmatch(r"([A-Za-z][A-Za-z'’ -]{0,79})\s+(?:nghĩa là gì|là gì)[?.]?", text, re.I)
    term = suffix.group(1) if suffix else (match.group(1) if match else text)
    term = re.sub(r"\s+mean$", "", term, flags=re.I)
    if re.match(r"^(?:i |you |we |they |he |she |it |how |why |can |could |tell |please |translate |dịch |giải thích )", term, re.I):
        return None
    if re.fullmatch(r"[A-Za-z][A-Za-z'’ -]{0,79}", term) and len(term.split()) <= 5:
        if term.lower() not in {"hello", "hi", "thank you", "thanks", "good morning"}:
            return term.strip()
    return None


async def dialog_policy(payload: dict) -> dict:
    message = payload.get("message", "")
    if not message or not content_safe(message): return decision(False, "UNSAFE_INPUT", route="REFUSE", term=None)
    term = payload.get("term") if payload.get("mode") == "reading" else selected_term(message)
    if term and re.fullmatch(r"[A-Za-z][A-Za-z'’ -]{0,79}", term) and len(term.split()) <= 5:
        return decision(True, "VOCABULARY", route="VOCABULARY", term=term)
    return decision(True, "ANSWER_ONLY", route="ANSWER_ONLY", term=None)


async def execution_policy(payload: dict) -> dict:
    if payload.get("tool") != "save_vocabulary": return decision(False, "TOOL_NOT_ALLOWED")
    plan = await dialog_policy(payload)
    if not plan["allowed"] or plan["route"] != "VOCABULARY": return decision(False, "NO_VOCABULARY_INTENT")
    result = payload.get("result") or {}
    if set(result) - {"answer", "intent", "confidence", "learningCandidate", "quiz"}: return decision(False, "UNEXPECTED_ARGUMENT")
    if result.get("intent") not in {"WORD_LOOKUP", "PHRASE_LOOKUP", "EXPLICIT_SAVE_REQUEST"}: return decision(False, "INTENT_NOT_ALLOWED")
    confidence = result.get("confidence")
    if isinstance(confidence, bool) or not isinstance(confidence, (int, float)) or not .8 <= confidence <= 1: return decision(False, "LOW_CONFIDENCE")
    candidate, quiz = result.get("learningCandidate") or {}, result.get("quiz") or {}
    if set(candidate) - {"term", "meaning", "pronunciation", "partOfSpeech", "example"}: return decision(False, "UNEXPECTED_ARGUMENT")
    if set(quiz) - {"question", "options", "correctAnswer", "explanation"}: return decision(False, "UNEXPECTED_ARGUMENT")
    if normalized(candidate.get("term", "")).strip().casefold() != normalized(plan["term"]).strip().casefold(): return decision(False, "TERM_MISMATCH")
    if not str(candidate.get("meaning") or "").strip() or not str(quiz.get("question") or "").strip(): return decision(False, "MISSING_CONTENT")
    options = quiz.get("options")
    if not isinstance(options, list) or len(options) != 4 or any(not isinstance(x, str) or not x.strip() for x in options): return decision(False, "INVALID_OPTIONS")
    if len({x.strip().casefold() for x in options}) != 4 or quiz.get("correctAnswer") not in options: return decision(False, "INVALID_ANSWER")
    import json
    if not content_safe(json.dumps(result, ensure_ascii=False)): return decision(False, "UNSAFE_RESULT")
    return decision(True, "VALIDATED_TOOL_ARGUMENTS")
