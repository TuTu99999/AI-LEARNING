"""Application service adapters for Writing and audio-aware Speaking grading."""

from __future__ import annotations

from dataclasses import dataclass, field
from typing import Any

from .prompts import speaking_system_prompt, speaking_user_prompt
from .runtime import Runtime
from .schemas.legacy import SpeakingLlmEvaluation
from .scoring import SPEAKING_CRITERIA, normalize_evaluation
from .speaking.pipeline import SpeakingPipeline
from .writing.pipeline import WritingPipeline
from .writing.schemas import WritingPipelineResult
from .speaking.schemas import SpeakingPipelineResult
from .agents.feedback import FeedbackAgent


@dataclass(frozen=True)
class GradingResult:
    evaluation: dict[str, Any]
    retrieved_examples: int
    llm_attempt_count: int
    json_repaired: bool
    retrieved_topics: list[str] = field(default_factory=list)
    pipeline_output: dict[str, Any] | None = None


class GradingService:
    def __init__(self, runtime: Runtime) -> None:
        self.runtime = runtime

    def evaluate_writing(
        self,
        task: str,
        question: str,
        essay: str,
    ) -> GradingResult:
        pipeline_result = WritingPipeline(self.runtime).evaluate(
            task=task,
            question=question,
            essay=essay,
        )
        evaluation = WritingPipeline.to_legacy(pipeline_result)
        retrieved_examples = sum(
            item.get("document_type") == "anchor_response"
            for item in pipeline_result.retrieval_audit
        )
        return GradingResult(
            evaluation=evaluation,
            retrieved_examples=retrieved_examples,
            llm_attempt_count=(
                pipeline_result.analyzer_attempt_count
                + pipeline_result.examiner_attempt_count
                + pipeline_result.reviewer_attempt_count
            ),
            json_repaired=pipeline_result.json_repaired,
            pipeline_output=pipeline_result.model_dump(),
        )

    def evaluate_speaking(
        self,
        responses: list[dict[str, Any]],
        evaluate_type: str,
        part: str | None,
    ) -> GradingResult:
        if getattr(self.runtime, "speaking_retriever", None) is None:
            return self._evaluate_speaking_legacy(responses, evaluate_type, part)
        pipeline_result = SpeakingPipeline(self.runtime).evaluate(
            responses=responses,
            evaluate_type=evaluate_type,
            part=part,
        )
        evaluation = SpeakingPipeline.to_legacy(pipeline_result)
        return GradingResult(
            evaluation=evaluation,
            retrieved_examples=sum(
                item.get("document_type") == "anchor_response"
                for item in pipeline_result.retrieval_audit
            ),
            retrieved_topics=[],
            llm_attempt_count=(
                pipeline_result.analyzer_attempt_count
                + pipeline_result.examiner_attempt_count
                + pipeline_result.reviewer_attempt_count
            ),
            json_repaired=pipeline_result.json_repaired,
            pipeline_output=pipeline_result.model_dump(),
        )

    def review(self, skill: str, payload: dict, result: dict) -> dict:
        """Finalize a provisional score in a background worker."""
        if skill == "writing":
            reviewed = WritingPipeline(self.runtime).review(
                task=payload["task"],
                question=payload["question"],
                essay=payload["text"],
                score=WritingPipelineResult.model_validate(
                    {key: result[key] for key in WritingPipelineResult.model_fields if key in result}
                ),
            )
            return {**reviewed.model_dump(), **WritingPipeline.to_legacy(reviewed)}
        else:
            reviewed = SpeakingPipeline(self.runtime).review(
                responses=payload["responses"],
                evaluate_type=payload.get("evaluate_type", "full"),
                part=payload.get("part"),
                score=SpeakingPipelineResult.model_validate(
                    {key: result[key] for key in SpeakingPipelineResult.model_fields if key in result}
                ),
            )
            return {**reviewed.model_dump(), **SpeakingPipeline.to_legacy(reviewed)}

    def feedback(self, skill: str, payload: dict, result: dict) -> dict:
        return FeedbackAgent(self.runtime.llm).run(
            skill=skill, payload=payload, score=result
        ).model_dump()

    def _evaluate_speaking_legacy(
        self,
        responses: list[dict[str, Any]],
        evaluate_type: str,
        part: str | None,
    ) -> GradingResult:
        combined = " ".join(
            f"Question: {item.get('question', '')} Answer: {item.get('text', '')}"
            for item in responses
        )
        anchors = self.runtime.speaking_store.search(combined, k=3)
        structured = self.runtime.llm.complete_structured(
            speaking_system_prompt(anchors, []),
            speaking_user_prompt(responses, evaluate_type, part),
            SpeakingLlmEvaluation,
        )
        evaluation = normalize_evaluation(
            structured.value.model_dump(), SPEAKING_CRITERIA
        )
        return GradingResult(
            evaluation=evaluation,
            retrieved_examples=len(anchors),
            llm_attempt_count=structured.attempt_count,
            json_repaired=structured.repaired,
        )
