"""Experimental IPA/stress comparison and directly measured pitch/energy.

Word boundaries come from ASR, IPA from a separate audio model. Neither is gold;
CMU variants are US references, not a rule that other accents are incorrect.
"""
from __future__ import annotations

import logging
import math
import re
from functools import lru_cache
from time import perf_counter

import numpy as np

from .phonemes import MODEL_VERSION, recognize_phonemes

ARPABET_IPA = dict(zip(
    "AA AE AH AO AW AY B CH D DH EH ER EY F G HH IH IY JH K L M N NG OW OY P R S SH T TH UH UW V W Y Z ZH".split(),
    "ɑ æ ʌ ɔ aʊ aɪ b tʃ d ð ɛ ɚ eɪ f ɡ h ɪ i dʒ k l m n ŋ oʊ ɔɪ p ɹ s ʃ t θ ʊ u v w j z ʒ".split()))
VOWELS = {"ɑ", "æ", "ʌ", "ɔ", "aʊ", "aɪ", "ɛ", "ɚ", "eɪ", "ɪ", "i", "oʊ", "ɔɪ", "ʊ", "u", "ə", "ɝ"}
WEAK_FORM_WORDS = frozenset("a an the i i'm my our your his her its it to of for from and or "
                            "but as at by in on with is are am was were be been have has had "
                            "do does can could should would will shall he she we you they them us".split())
LOGGER = logging.getLogger(__name__)


@lru_cache(maxsize=1)
def _dictionary():
    import cmudict
    return cmudict.dict()


def normalize_phone(phone: str) -> str:
    return phone.replace("ˈ", "").replace("ˌ", "").replace("͡", "").replace("ɝ", "ɚ").replace("g", "ɡ")


def edit_distance(left: list[str], right: list[str]) -> int:
    previous = list(range(len(right) + 1))
    for i, a in enumerate(left, 1):
        current = [i]
        for j, b in enumerate(right, 1):
            current.append(min(current[-1] + 1, previous[j] + 1, previous[j - 1] + (a != b)))
        previous = current
    return previous[-1]


def expected_variants(word: str) -> list[list[str]]:
    variants = []
    for entry in _dictionary().get(word.lower(), []):
        phones = []
        for symbol in entry:
            base = re.sub(r"[012]", "", symbol)
            phone = ARPABET_IPA.get(base, base)
            if base == "AH" and symbol.endswith("0"):
                phone = "ə"
            mark = "ˈ" if symbol.endswith("1") else "ˌ" if symbol.endswith("2") else ""
            phones.append(mark + phone)
        variants.append(phones)
    return variants


def primary_stress(phones: list[str]) -> list[int]:
    syllable = 0
    positions = []
    for phone in phones:
        if normalize_phone(phone) in VOWELS:
            syllable += 1
            if "ˈ" in phone:
                positions.append(syllable)
    return positions


def compare_word(word: dict, tokens: list[dict], samples=None, sample_rate=16000) -> dict | None:
    text = re.sub(r"[^a-z']", "", word.get("word", "").lower())
    variants = expected_variants(text)
    if not variants or not tokens:
        return None
    observed = [item["phoneme"] for item in tokens]
    normalized = [normalize_phone(phone) for phone in observed]
    expected = min(variants, key=lambda variant: edit_distance([normalize_phone(p) for p in variant], normalized))
    distance = edit_distance([normalize_phone(phone) for phone in expected], normalized)
    confidence = float(np.mean([item["confidence"] for item in tokens]))
    ratio = distance / max(len(expected), len(observed), 1)
    # This model predicts IPA WITHOUT stress marks. Never pretend its tokens
    # contain word stress: estimate vowel prominence from the actual waveform.
    prominence = vowel_prominence(tokens, samples, sample_rate) if samples is not None else []
    ordered_prominence = sorted(prominence, key=lambda item: item["prominence"], reverse=True)
    observed_stress = [ordered_prominence[0]["syllable"]] if len(prominence) > 1 else []
    expected_stress = primary_stress(expected)
    syllables = sum(normalize_phone(phone) in VOWELS for phone in expected)
    boundary = int(float(word["start"]) // 8) != int(float(word["end"]) // 8)
    reliable = confidence >= 0.70 and float(word.get("probability", 0)) >= 0.70 and not boundary
    stress_patterns = [primary_stress(variant) for variant in variants]
    # A small energy difference or uncertain phone alignment is not proof of
    # incorrect lexical stress. Keep weak observations visible, but unflagged.
    strong_contrast = len(ordered_prominence) > 1 and (
        ordered_prominence[0]["energy_dbfs"] - ordered_prominence[1]["energy_dbfs"] >= 3.0)
    stress_reliable = reliable and len(prominence) == syllables and syllables > 1 and ratio == 0 and strong_contrast
    return {"word": text, "start": round(float(word["start"]), 3), "end": round(float(word["end"]), 3),
            "expected_ipa": " ".join(expected), "observed_ipa": " ".join(observed),
            "phoneme_distance_ratio": round(ratio, 3), "model_confidence": round(confidence, 3),
            "expected_primary_stress": expected_stress, "observed_primary_stress": observed_stress,
            "vowel_prominence": prominence,
            "stress_mismatch_candidate": (observed_stress not in stress_patterns)
                if stress_reliable and observed_stress else None,
            # Reduced function words and very short spans are especially vulnerable
            # to accent/coarticulation/alignment artifacts. Keep their measurements,
            # but never suggest correcting them from this model alone.
            "phoneme_mismatch_candidate": reliable and ratio >= 0.50 and text not in WEAK_FORM_WORDS
                and float(word["end"]) - float(word["start"]) >= 0.12}


def vowel_prominence(tokens: list[dict], samples: np.ndarray, sample_rate: int) -> list[dict]:
    """Within-word intensity/duration cues, not verified syllable stress labels."""
    vowels = [item for item in tokens if normalize_phone(item["phoneme"]) in VOWELS]
    observations = []
    for index, token in enumerate(vowels, 1):
        start, end = float(token["start"]), float(token["end"])
        crop = samples[max(0, int(start * sample_rate)):min(samples.size, int(end * sample_rate))]
        if not crop.size:
            continue
        energy = 20 * math.log10(max(float(np.sqrt(np.mean(crop ** 2))), 1e-8))
        observations.append({"syllable": index, "phone": token["phoneme"], "start": round(start, 3),
            "end": round(end, 3), "energy_dbfs": round(energy, 2), "duration_ms": round((end - start) * 1000, 2)})
    if observations:
        energy = np.array([item["energy_dbfs"] for item in observations])
        duration = np.array([item["duration_ms"] for item in observations])
        scores = (energy - energy.mean()) / max(float(energy.std()), 1.0)
        scores += 0.5 * (duration - duration.mean()) / max(float(duration.std()), 10.0)
        for item, value in zip(observations, scores):
            item["prominence"] = round(float(value), 3)
    return observations


def measure_prosody(samples: np.ndarray, sample_rate: int, segments: list[dict]) -> dict:
    import parselmouth
    sound = parselmouth.Sound(samples.astype(np.float64), sampling_frequency=sample_rate)
    pitch = sound.to_pitch_ac(time_step=0.01, pitch_floor=65, pitch_ceiling=500)
    times = pitch.xs()
    frequencies = pitch.selected_array["frequency"]
    voiced = frequencies > 0
    valid = frequencies[voiced]
    summary = {"method": "praat-autocorrelation", "voiced_frame_ratio": round(float(voiced.mean()), 3),
               "pitch_median_hz": round(float(np.median(valid)), 2) if valid.size else None,
               "pitch_range_semitones": round(float(12 * np.log2(np.percentile(valid, 90) / np.percentile(valid, 10))), 2)
                    if valid.size else None, "phrase_endings": [], "word_prominence_samples": []}
    for segment in segments[:12]:
        end = float(segment.get("end", 0))
        start = max(float(segment.get("start", 0)), end - 0.8)
        first = frequencies[(times >= start) & (times < (start + end) / 2) & voiced]
        last = frequencies[(times >= (start + end) / 2) & (times <= end) & voiced]
        if first.size >= 3 and last.size >= 3:
            change = float(12 * np.log2(np.median(last) / np.median(first)))
            summary["phrase_endings"].append({"start": round(start, 3), "end": round(end, 3),
                "change_semitones": round(change, 2), "contour": "rising" if change > 1.5 else "falling" if change < -1.5 else "level"})
    words = [word for segment in segments for word in segment.get("words", [])]
    for word in words[:12]:
        start, end = float(word["start"]), float(word["end"])
        crop = samples[max(0, int(start * sample_rate)):min(samples.size, int(end * sample_rate))]
        f0 = frequencies[(times >= start) & (times <= end) & voiced]
        if crop.size and f0.size:
            rms = float(np.sqrt(np.mean(crop ** 2)))
            summary["word_prominence_samples"].append({"word": word["word"], "start": round(start, 3), "end": round(end, 3),
                "pitch_median_hz": round(float(np.median(f0)), 2), "energy_dbfs": round(20 * math.log10(max(rms, 1e-8)), 2)})
    return summary


def analyze_pronunciation(
    samples: np.ndarray,
    sample_rate: int,
    segments: list[dict],
    *,
    max_phoneme_seconds: float | None = 32.0,
) -> dict:
    started = perf_counter()
    analysis = {"version": "2026-10-08.2", "status": "EXPERIMENTAL", "phoneme_model": MODEL_VERSION,
                "phoneme_analysis_cap_seconds": max_phoneme_seconds,
                "limitations": ["Not calibrated against IELTS human-gold audio",
                    "ASR word boundaries and predicted IPA/stress can be incorrect",
                    "CMU US pronunciation variants are references, not accent correctness rules",
                    "Pitch/energy contours are measured, not automatic proof of correct intonation"]}
    try:
        analysis["prosody"] = measure_prosody(samples, sample_rate, segments)
    except (ImportError, RuntimeError) as exc:
        LOGGER.warning("Prosody unavailable: %s", type(exc).__name__)
        analysis["prosody"] = {"status": "UNAVAILABLE", "reason": type(exc).__name__}
    try:
        words = [word for segment in segments for word in segment.get("words", [])]
        references = []
        for index, word in enumerate(words):
            variants = expected_variants(re.sub(r"[^a-z']", "", word["word"].lower()))
            if variants:
                references.append({"index": index, "start": float(word["start"]), "end": float(word["end"]),
                    "phones": [normalize_phone(phone) for phone in variants[0]]})
        phones, aligned_words = recognize_phonemes(
            samples,
            sample_rate,
            references,
            max_analysis_seconds=max_phoneme_seconds,
        )
        observations = []
        for index, word in enumerate(words):
            span = aligned_words.get(index)
            if span is None:
                continue
            aligned = {**word, "start": span[0], "end": span[1]}
            tokens = [item for item in phones if span[0] <= (item["start"] + item["end"]) / 2 < span[1]]
            comparison = compare_word(aligned, tokens, samples, sample_rate)
            if comparison:
                observations.append(comparison)
        candidates = [item for item in observations if item["phoneme_mismatch_candidate"]]
        stress = [item for item in observations if len(item["expected_primary_stress"]) and
                  sum(normalize_phone(p) in VOWELS for p in item["expected_ipa"].split()) > 1]
        analysis["phonemes"] = {"status": "EXPERIMENTAL", "recognized_token_count": len(phones),
            "alignment": "reference-guided-ctc; recognized IPA remains greedy audio output",
            "words_compared": len(observations), "total_asr_words": len(words),
            "mean_distance_ratio": round(float(np.mean([item["phoneme_distance_ratio"] for item in observations])), 3) if observations else None,
            "samples": observations[:4], "mismatch_candidates": candidates[:6]}
        analysis["word_stress"] = {"status": "EXPERIMENTAL", "method": "recognized-vowel-energy-duration-vs-cmu-stress",
            "samples": sorted(stress, key=lambda item: item["stress_mismatch_candidate"] is True, reverse=True)[:6]}
    except (FileNotFoundError, ImportError, RuntimeError) as exc:
        LOGGER.warning("Phoneme analysis unavailable: %s", type(exc).__name__)
        analysis["phonemes"] = {"status": "UNAVAILABLE", "reason": type(exc).__name__}
        analysis["word_stress"] = {"status": "UNAVAILABLE", "reason": "Phoneme model unavailable"}
        analysis["status"] = "PARTIAL"
    analysis["elapsed_ms"] = round((perf_counter() - started) * 1000, 2)
    return analysis
