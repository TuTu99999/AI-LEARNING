"""Render measured pronunciation evidence without LLM-invented error labels."""
from __future__ import annotations


def _number(value, decimals=2) -> str:
    return f"{value:.{decimals}f}" if isinstance(value, (int, float)) else "--"


def _location(item: dict) -> str:
    return f"{_number(item.get('start'))}–{_number(item.get('end'))} giây"


def build_pronunciation_feedback(responses: list[dict], band: float | None, *, include_band: bool = True) -> str | None:
    """A candidate flag is not proof; null/false flags never become errors.

    Return None for legacy submissions without this analysis, preserving the
    existing basic-audio feedback path. Do not fabricate missing observations.
    """
    analyzed = [(response, (response.get("audio_features") or {}).get("pronunciation_analysis"))
                for response in responses]
    analyzed = [(response, analysis) for response, analysis in analyzed if analysis]
    if not analyzed:
        return None
    paragraphs = ([f"Pronunciation: {_number(band, 1)} — điểm AI ước lượng thử nghiệm, "
                   "chưa được hiệu chuẩn với giám khảo IELTS. Các số đo dưới đây không tự quy đổi thành band."]
                  if include_band else [])
    for response, analysis in analyzed:
        part = str(response.get("part", "audio")).replace("part", "Part ")
        lines = [part + ":"]
        phonemes = analysis.get("phonemes") or {}
        candidates = phonemes.get("mismatch_candidates") or []
        samples = phonemes.get("samples") or []
        example = next((item for item in candidates if item.get("phoneme_mismatch_candidate") is True),
                       samples[0] if samples else None)
        if example:
            label = "nghi vấn đối chiếu IPA" if example.get("phoneme_mismatch_candidate") is True else "quan sát IPA, không gắn cờ lỗi"
            lines.append(f"Âm vị ({label}): ‘{example['word']}’ tại {_location(example)}, "
                         f"dự đoán /{example['observed_ipa']}/, tham chiếu /{example['expected_ipa']}/.")
        else:
            lines.append("Âm vị: chưa đủ bằng chứng đối chiếu từ/IPA.")

        stress = (analysis.get("word_stress") or {}).get("samples") or []
        flagged = next((item for item in stress if item.get("stress_mismatch_candidate") is True), None)
        if flagged:
            lines.append(f"Trọng âm: nghi vấn ở ‘{flagged['word']}’ tại {_location(flagged)}; "
                         f"âm tiết nổi bật ước lượng {flagged['observed_primary_stress']}, "
                         f"trọng âm chính tham chiếu {flagged['expected_primary_stress']}. Cần nghe lại để xác minh.")
        else:
            lines.append("Trọng âm: chưa có nghi vấn đủ điều kiện gắn cờ; không có nghĩa mọi từ đều đúng.")
        observed = flagged or next((item for item in stress if len(item.get("vowel_prominence") or []) >= 2), None)
        if observed:
            positions = set(observed.get("expected_primary_stress") or []) | set(observed.get("observed_primary_stress") or [])
            vowels = observed["vowel_prominence"]
            relevant = [item for item in vowels if item["syllable"] in positions] or vowels[:2]
            cues = "; ".join(f"âm tiết {item['syllable']}: {_number(item['energy_dbfs'])} dBFS, "
                             f"{_number(item['duration_ms'], 1)} ms"
                             for item in relevant[:3])
            lines.append(f"Dấu hiệu nguyên âm của ‘{observed['word']}’: {cues}. "
                         "Đây là năng lượng/thời lượng ở vùng IPA ước lượng, không phải nhãn trọng âm đã xác nhận.")

        prosody = analysis.get("prosody") or {}
        if prosody.get("pitch_median_hz") is not None:
            lines.append(f"Ngữ điệu: F0 trung vị {_number(prosody['pitch_median_hz'])} Hz; "
                         f"độ rộng cao độ P10–P90 {_number(prosody.get('pitch_range_semitones'))} bán âm.")
            endings = prosody.get("phrase_endings") or []
            if endings:
                ending = endings[0]
                contour = {"rising": "lên", "falling": "xuống", "level": "tương đối ngang"}.get(ending["contour"], "chưa rõ")
                lines.append(f"Đoạn cuối {_location(ending)}: cao độ {contour} "
                             f"({_number(ending['change_semitones'])} bán âm). "
                             "Hướng cao độ riêng lẻ không chứng minh ngữ điệu đúng/sai.")
        else:
            lines.append("Ngữ điệu: chưa đo được F0 hữu thanh đáng tin cậy.")
        paragraphs.append("\n".join(lines))
    paragraphs.append("Giới hạn: nhận dạng IPA, căn thời gian ASR/CTC và ước lượng prominence có thể sai; "
                      "từ điển US chỉ là tham chiếu, không coi accent khác là lỗi. "
                      "Luyện tập: nghe lại các mốc trên, đối chiếu bản ghi với phát âm từ điển và tự ghi âm lại trong câu.")
    return "\n\n".join(paragraphs)
