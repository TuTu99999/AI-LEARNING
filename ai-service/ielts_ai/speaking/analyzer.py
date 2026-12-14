"""Fast deterministic transcript/audio analysis for IELTS Speaking."""

from __future__ import annotations

import re

from .schemas import (
    SPEAKING_CRITERIA,
    SpeakingAnalyzerResult,
    SpeakingEvidence,
    SpeakingResponseInput,
)


class DeterministicSpeakingAnalyzer:
    """Create grounded evidence without an additional LLM request."""

    def analyze(self, responses: list[SpeakingResponseInput]) -> SpeakingAnalyzerResult:
        covered = list(dict.fromkeys(item.part for item in responses))
        missing = [part for part in ("part1", "part2", "part3") if part not in covered]
        evidence: list[SpeakingEvidence] = []
        for response_index, response in enumerate(responses, 1):
            if len(evidence) >= 18:
                break
            quote = self._quote(response.text)
            for criterion_index, criterion in enumerate(SPEAKING_CRITERIA[:-1], 1):
                evidence.append(
                    SpeakingEvidence(
                        evidence_id=f"transcript-{response_index}-{criterion_index}",
                        source_type="transcript",
                        part=response.part,
                        criterion=criterion,
                        quote=quote,
                        reason="Exact transcript excerpt for deterministic analysis",
                    )
                )

        warnings = sorted(
            {
                reason
                for response in responses
                if response.audio_features is not None
                for reason in response.audio_features.quality.reason_codes
            }
        )
        return SpeakingAnalyzerResult(
            covered_parts=covered,
            missing_parts=missing,
            evidence=evidence,
            provisional_band_range=(3.0, 8.5),
            audio_quality_warnings=warnings,
        )

    @staticmethod
    def _quote(text: str) -> str:
        match = re.search(r"\S(?:.*?)(?:[.!?](?:\s|$)|$)", text.strip())
        return (match.group(0).strip() if match else text.strip())[:500]
