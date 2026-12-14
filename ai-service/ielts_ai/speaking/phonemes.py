"""Bounded CPU speech-to-IPA recognition. No transcript-to-IPA masquerading."""
from __future__ import annotations

import json
import threading
from pathlib import Path

import numpy as np

MODEL_DIRECTORY = Path(__file__).resolve().parents[2] / "models/pronunciation"
MODEL_VERSION = "wav2vec2-ljspeech-gruut-q4-263beb01"
_load_lock = threading.Lock()
_inference_lock = threading.Lock()
_session = None
_vocabulary = None


def _load():
    global _session, _vocabulary
    if _session is None:
        with _load_lock:
            if _session is None:
                import onnxruntime as ort
                path = MODEL_DIRECTORY / "onnx/model_q4.onnx"
                if not path.exists():
                    raise FileNotFoundError("Run scripts/setup_pronunciation.py to install the pinned ONNX model")
                options = ort.SessionOptions()
                options.intra_op_num_threads = 2
                options.inter_op_num_threads = 1
                options.enable_mem_pattern = False
                session = ort.InferenceSession(str(path), options, providers=["CPUExecutionProvider"])
                vocabulary = json.loads((MODEL_DIRECTORY / "vocab.json").read_text(encoding="utf-8"))
                _vocabulary = {int(value): token for token, value in vocabulary.items()}
                _session = session
    return _session, _vocabulary


def prewarm_phoneme_model() -> None:
    """Load the pinned ONNX session before the first Speaking submission."""
    _load()


def decode_ctc(logits: np.ndarray, vocabulary: dict, start: float, duration: float) -> list[dict]:
    """Collapse CTC repeats BEFORE removing blanks; retain approximate timestamps."""
    indices = np.argmax(logits, axis=-1)
    values = logits - logits.max(axis=-1, keepdims=True)
    probabilities = np.exp(values)
    probabilities /= probabilities.sum(axis=-1, keepdims=True)
    result = []
    begin = 0
    while begin < len(indices):
        end = begin + 1
        while end < len(indices) and indices[end] == indices[begin]:
            end += 1
        token = vocabulary.get(int(indices[begin]), "<unk>")
        if token not in {"<pad>", "<s>", "</s>", "<unk>", "[PAD]", "[UNK]", "|"}:
            result.append({"phoneme": token, "start": start + begin / len(indices) * duration,
                           "end": start + end / len(indices) * duration,
                           "confidence": float(probabilities[begin:end, indices[begin]].mean())})
        begin = end
    return result


def align_ctc(logits: np.ndarray, targets: list[int], blank_id: int) -> list[tuple[int, int]]:
    """Reference-guided CTC timing only; never substitute targets for recognized IPA."""
    if not targets or len(targets) > logits.shape[0]:
        return []
    states = np.full(2 * len(targets) + 1, blank_id, dtype=np.int64)
    states[1::2] = targets
    scores = np.full(states.size, -np.inf)
    scores[:2] = logits[0, states[:2]]
    history = np.zeros((logits.shape[0], states.size), dtype=np.int8)
    allow_skip = np.zeros(states.size, dtype=bool)
    allow_skip[2:] = (states[2:] != blank_id) & (states[2:] != states[:-2])
    for frame in range(1, logits.shape[0]):
        one = np.concatenate(([-np.inf], scores[:-1]))
        two = np.concatenate(([-np.inf, -np.inf], scores[:-2]))
        two[~allow_skip] = -np.inf
        choices = np.stack((scores, one, two))
        step = np.argmax(choices, axis=0)
        history[frame] = step
        scores = choices[step, np.arange(states.size)] + logits[frame, states]
    state = states.size - 1 if scores[-1] >= scores[-2] else states.size - 2
    if not np.isfinite(scores[state]):
        return []
    path = np.zeros(logits.shape[0], dtype=np.int64)
    for frame in range(logits.shape[0] - 1, -1, -1):
        path[frame] = state
        state -= int(history[frame, state])
    result = []
    for index in range(len(targets)):
        frames = np.flatnonzero(path == 2 * index + 1)
        result.append((int(frames[0]), int(frames[-1]) + 1) if frames.size else (0, 0))
    return result


def _chunk_offsets(
    sample_count: int,
    sample_rate: int,
    *,
    chunk_seconds: int = 8,
    max_analysis_seconds: float | None = None,
) -> list[int]:
    """Select evenly distributed chunks instead of rescoring every audio frame."""
    chunk_size = sample_rate * chunk_seconds
    minimum_size = sample_rate // 4
    offsets = [
        offset
        for offset in range(0, sample_count, chunk_size)
        if min(chunk_size, sample_count - offset) >= minimum_size
    ]
    if not max_analysis_seconds or max_analysis_seconds <= 0:
        return offsets
    max_chunks = max(1, int(max_analysis_seconds // chunk_seconds))
    if len(offsets) <= max_chunks:
        return offsets
    indices = np.linspace(0, len(offsets) - 1, num=max_chunks)
    return [offsets[index] for index in sorted({int(round(value)) for value in indices})]


def recognize_phonemes(
    samples: np.ndarray,
    sample_rate: int = 16000,
    references=None,
    *,
    max_analysis_seconds: float | None = None,
) -> tuple[list[dict], dict]:
    session, vocabulary = _load()
    result = []
    aligned_words = {}
    token_ids = {token: identifier for identifier, token in vocabulary.items()}
    normalized_ids = {token.replace("͡", ""): identifier for token, identifier in token_ids.items()}
    # Non-overlapping 8-second crops bound attention memory. Boundary words are
    # excluded from error candidates by the analyzer; no duplicated overlap phones.
    chunk_size = sample_rate * 8
    offsets = _chunk_offsets(
        samples.size,
        sample_rate,
        max_analysis_seconds=max_analysis_seconds,
    )
    with _inference_lock:
        for offset in offsets:
            chunk = samples[offset:offset + chunk_size]
            normalized = (chunk - chunk.mean()) / np.sqrt(chunk.var() + 1e-7)
            inputs = {"input_values": normalized[np.newaxis].astype(np.float32)}
            for item in session.get_inputs():
                if item.name == "attention_mask":
                    inputs[item.name] = np.ones((1, chunk.size), dtype=np.int64)
            logits = session.run(None, inputs)[0][0]
            start, duration = offset / sample_rate, chunk.size / sample_rate
            result.extend(decode_ctc(logits, vocabulary, start, duration))
            selected = [item for item in (references or []) if start <= item["start"] and item["end"] <= start + duration]
            targets, owners = [], []
            for item in selected:
                for phone in item["phones"]:
                    identifier = normalized_ids.get(phone)
                    if identifier is not None:
                        targets.append(identifier)
                        owners.append(item["index"])
            spans = align_ctc(logits, targets, token_ids["[PAD]"])
            for owner, (begin, end) in zip(owners, spans):
                if end <= begin:
                    continue
                previous = aligned_words.setdefault(owner, [start + begin / len(logits) * duration, start + end / len(logits) * duration])
                previous[0] = min(previous[0], start + begin / len(logits) * duration)
                previous[1] = max(previous[1], start + end / len(logits) * duration)
    return result, aligned_words
