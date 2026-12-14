"""Versioned internal grading API used by the backend integration."""

from __future__ import annotations

from datetime import datetime, timezone

from flask import Blueprint, jsonify, request
from pydantic import ValidationError as PydanticValidationError

from ..errors import VersionConflictError
from ..grading import GradingResult, GradingService
from ..prompts import PROMPT_VERSION
from ..schemas.v2 import (
    CriterionResultV2,
    EvaluationResultV2,
    ReviewResultV2,
    SpeakingEvaluationRequestV2,
    VersionSnapshotV2,
    VersionedRequestV2,
    WritingEvaluationRequestV2,
)
from ..writing.schemas import WritingPipelineResult
from ..speaking.schemas import SpeakingPipelineResult
from .common import error_payload, runtime


blueprint = Blueprint("internal_v2", __name__)


@blueprint.get("/internal/v2/health")
def health():
    return jsonify(
        {
            "status": "healthy",
            "schemaVersion": "2.0",
            "timestamp": datetime.now(timezone.utc).isoformat(),
        }
    )


@blueprint.get("/internal/v2/models")
def models():
    state = runtime()
    return jsonify(
        {
            "schemaVersion": "2.0",
            "model": state.settings.llm_model,
            "rubricVersion": state.settings.rubric_version,
            "promptBundleVersion": PROMPT_VERSION,
            "retrievalIndexes": {
                "writing": _writing_index_version(state),
                "speaking": state.speaking_store.corpus_version,
                "speakingQuestions": state.question_store.corpus_version,
            },
        }
    )


@blueprint.post("/internal/v2/writing/evaluate")
def evaluate_writing_v2():
    try:
        value = WritingEvaluationRequestV2.model_validate(
            request.get_json(silent=True) or {}
        )
        state = runtime()
        _validate_versions(value, _writing_index_version(state))
        result = GradingService(state).evaluate_writing(
            value.task,
            value.question,
            value.text,
        )
        response = _build_result(
            request_value=value,
            grading=result,
            skill="writing",
            task=value.task,
            retrieval_index=_writing_index_version(state),
        )
        return jsonify(response.model_dump(by_alias=True, mode="json"))
    except PydanticValidationError as exc:
        return jsonify(_validation_error(exc)), 400
    except VersionConflictError as exc:
        return jsonify({"error": str(exc), "errorType": "VERSION_CONFLICT"}), 409
    except Exception as exc:
        payload, status = error_payload(exc)
        return jsonify(payload), status


@blueprint.post("/internal/v2/speaking/evaluate")
def evaluate_speaking_v2():
    try:
        value = SpeakingEvaluationRequestV2.model_validate(
            request.get_json(silent=True) or {}
        )
        state = runtime()
        _validate_versions(value, state.speaking_store.corpus_version)
        result = GradingService(state).evaluate_speaking(
            [item.model_dump() for item in value.responses],
            value.evaluate_type,
            value.part,
        )
        response = _build_result(
            request_value=value,
            grading=result,
            skill="speaking",
            task=None,
            retrieval_index=state.speaking_store.corpus_version,
        )
        return jsonify(response.model_dump(by_alias=True, mode="json"))
    except PydanticValidationError as exc:
        return jsonify(_validation_error(exc)), 400
    except VersionConflictError as exc:
        return jsonify({"error": str(exc), "errorType": "VERSION_CONFLICT"}), 409
    except Exception as exc:
        payload, status = error_payload(exc)
        return jsonify(payload), status


def _validate_versions(
    request_value: VersionedRequestV2,
    retrieval_index: str | None,
) -> None:
    state = runtime()
    expected = {
        "rubricVersion": state.settings.rubric_version,
        "promptBundleVersion": PROMPT_VERSION,
        "retrievalIndexVersion": retrieval_index,
    }
    actual = {
        "rubricVersion": request_value.rubric_version,
        "promptBundleVersion": request_value.prompt_bundle_version,
        "retrievalIndexVersion": request_value.retrieval_index_version,
    }
    mismatches = [
        f"{name}: expected={expected[name]!r}, received={actual[name]!r}"
        for name in expected
        if actual[name] != expected[name]
    ]
    if mismatches:
        raise VersionConflictError("; ".join(mismatches))


def _build_result(
    request_value: VersionedRequestV2,
    grading: GradingResult,
    skill: str,
    task: str | None,
    retrieval_index: str | None,
) -> EvaluationResultV2:
    if skill == "writing" and grading.pipeline_output is not None:
        return _build_writing_result(
            request_value=request_value,
            pipeline=WritingPipelineResult.model_validate(grading.pipeline_output),
        )
    if skill == "speaking" and grading.pipeline_output is not None:
        return _build_speaking_result(
            request_value=request_value,
            pipeline=SpeakingPipelineResult.model_validate(grading.pipeline_output),
        )
    evaluation = grading.evaluation
    detailed = evaluation["detailed_feedback"]
    criteria = {
        name: CriterionResultV2(
            band=band,
            confidence=None,
            evidenceIds=[],
            feedback=(
                detailed.get(name, "")
                if isinstance(detailed, dict)
                else detailed
            ),
        )
        for name, band in evaluation["criteria_scores"].items()
    }
    state = runtime()
    return EvaluationResultV2(
        schemaVersion="2.0",
        status="COMPLETED",
        requestId=request_value.request_id,
        idempotencyKey=request_value.idempotency_key,
        skill=skill,
        task=task,
        criteria=criteria,
        taskBand=evaluation["overall_band"] if skill == "writing" else None,
        overallBand=evaluation["overall_band"] if skill == "speaking" else None,
        confidence=None,
        review=ReviewResultV2(required=False, performed=False, reasonCodes=[]),
        strengths=evaluation["strengths"],
        priorityImprovements=evaluation["areas_for_improvement"],
        evidence=[],
        versions=VersionSnapshotV2(
            model=state.settings.llm_model,
            rubric=state.settings.rubric_version,
            prompts=PROMPT_VERSION,
            retrievalIndex=retrieval_index or "unavailable",
        ),
    )


def _build_writing_result(
    *,
    request_value: VersionedRequestV2,
    pipeline: WritingPipelineResult,
) -> EvaluationResultV2:
    state = runtime()
    criteria = {
        name: CriterionResultV2(
            band=value.band,
            confidence=value.confidence,
            evidenceIds=value.evidence_ids,
            feedback=value.feedback,
        )
        for name, value in pipeline.criteria.items()
    }
    return EvaluationResultV2(
        schemaVersion="2.0",
        status=pipeline.status,
        requestId=request_value.request_id,
        idempotencyKey=request_value.idempotency_key,
        skill="writing",
        task=pipeline.task,
        criteria=criteria,
        taskBand=pipeline.task_band,
        overallBand=None,
        confidence=pipeline.confidence,
        review=ReviewResultV2(
            required=pipeline.review.required,
            performed=pipeline.review.performed,
            reasonCodes=pipeline.review.reason_codes,
        ),
        strengths=pipeline.strengths,
        priorityImprovements=pipeline.priority_improvements,
        evidence=[item.model_dump() for item in pipeline.evidence],
        versions=VersionSnapshotV2(
            model=state.settings.llm_model,
            rubric=state.settings.rubric_version,
            prompts=PROMPT_VERSION,
            retrievalIndex=pipeline.retrieval_index_version,
        ),
    )


def _build_speaking_result(
    *,
    request_value: VersionedRequestV2,
    pipeline: SpeakingPipelineResult,
) -> EvaluationResultV2:
    state = runtime()
    return EvaluationResultV2(
        schemaVersion="2.0",
        status=pipeline.status,
        requestId=request_value.request_id,
        idempotencyKey=request_value.idempotency_key,
        skill="speaking",
        task=None,
        criteria={
            name: CriterionResultV2(
                band=value.band,
                confidence=value.confidence,
                evidenceIds=value.evidence_ids,
                feedback=value.feedback,
            )
            for name, value in pipeline.criteria.items()
        },
        taskBand=None,
        overallBand=pipeline.overall_band,
        confidence=pipeline.confidence,
        review=ReviewResultV2(
            required=pipeline.review.required,
            performed=pipeline.review.performed,
            reasonCodes=pipeline.review.reason_codes,
        ),
        strengths=pipeline.strengths,
        priorityImprovements=pipeline.priority_improvements,
        evidence=[item.model_dump() for item in pipeline.evidence],
        pronunciationStatus=pipeline.pronunciation_status,
        versions=VersionSnapshotV2(
            model=state.settings.llm_model,
            rubric=state.settings.rubric_version,
            prompts=PROMPT_VERSION,
            retrievalIndex=pipeline.retrieval_index_version,
        ),
    )


def _writing_index_version(state) -> str | None:
    retriever = getattr(state, "writing_retriever", None)
    return retriever.index_version if retriever is not None else state.writing_store.corpus_version


def _validation_error(exc: PydanticValidationError) -> dict:
    return {
        "error": "Request does not match schema v2",
        "errorType": "VALIDATION_ERROR",
        "details": exc.errors(include_url=False, include_context=False),
    }
