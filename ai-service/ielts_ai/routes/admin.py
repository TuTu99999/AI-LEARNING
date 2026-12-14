"""RAG inspection and maintenance routes."""

from __future__ import annotations

from collections import Counter
from datetime import datetime

from flask import Blueprint, jsonify, request

from .common import error_payload, runtime


blueprint = Blueprint("admin", __name__)


@blueprint.post("/api/examples/add")
def add_example():
    try:
        payload = request.get_json(silent=True) or {}
        example_type = payload.get("type")
        text = str(payload.get("text") or "").strip()
        evaluation = payload.get("evaluation")
        if not text or not isinstance(evaluation, dict):
            return jsonify({"error": "Missing text or evaluation"}), 400
        metadata = dict(payload.get("metadata") or {})
        metadata["type"] = example_type
        state = runtime()
        stores = {"speaking": state.speaking_store, "writing": state.writing_store}
        store = stores.get(example_type)
        if store is None:
            return jsonify({"error": "Invalid type"}), 400
        store.add(text, evaluation, metadata)
        return jsonify(
            {
                "message": f"Example added to {example_type} store",
                "total": len(store.examples),
            }
        )
    except Exception as exc:
        payload, status = error_payload(exc)
        return jsonify(payload), status


@blueprint.post("/api/examples/search")
def search_examples():
    try:
        payload = request.get_json(silent=True) or {}
        example_type = payload.get("type", "speaking")
        if example_type not in {"speaking", "writing"}:
            return jsonify({"error": "Invalid type"}), 400
        state = runtime()
        store = state.speaking_store if example_type == "speaking" else state.writing_store
        results = store.search(str(payload.get("query") or ""), int(payload.get("k", 3)))
        return jsonify({"query": payload.get("query", ""), "results": results})
    except Exception as exc:
        payload, status = error_payload(exc)
        return jsonify(payload), status


@blueprint.post("/api/admin/reload-examples")
def reload_examples():
    try:
        state = runtime()
        state.reload()
        return jsonify(
            {
                "success": True,
                "message": "Examples reloaded successfully",
                "speaking_count": len(state.speaking_store.examples),
                "speaking_question_count": len(state.question_store.examples),
                "writing_count": len(state.writing_store.examples),
                "timestamp": datetime.now().isoformat(),
            }
        )
    except Exception as exc:
        payload, status = error_payload(exc)
        return jsonify(payload), status


@blueprint.get("/api/admin/rag-examples")
def rag_examples():
    state = runtime()
    rows = []
    for skill, store in (
        ("speaking", state.speaking_store),
        ("writing", state.writing_store),
    ):
        rows.extend(
            {
                "id": f"{skill}_{index}",
                "text": text,
                "evaluation": example,
                "metadata": metadata,
            }
            for index, (text, example, metadata) in enumerate(
                zip(store.texts, store.examples, store.metadata)
            )
        )
    requested_type = request.args.get("type")
    requested_band = request.args.get("band")
    requested_task = request.args.get("task")
    if requested_type:
        rows = [row for row in rows if row["metadata"].get("type") == requested_type]
    if requested_band:
        try:
            band = float(requested_band)
            rows = [row for row in rows if row["metadata"].get("band") == band]
        except ValueError:
            pass
    if requested_task:
        rows = [row for row in rows if row["metadata"].get("task") == requested_task]
    return jsonify({"result": rows, "total": len(rows)})


@blueprint.get("/api/admin/examples/stats")
def example_stats():
    state = runtime()

    def bands(store):
        return dict(Counter(item.get("band", 0) for item in store.metadata))

    def parts(store):
        values = []
        for item in store.metadata:
            values.extend(item.get("parts", []))
            if item.get("part"):
                values.append(item["part"])
        return dict(Counter(values))

    return jsonify(
        {
            "speaking": {
                "total": len(state.speaking_store.examples),
                "by_band": bands(state.speaking_store),
                "by_part": parts(state.speaking_store),
            },
            "writing": {
                "total": len(state.writing_store.examples),
                "by_band": bands(state.writing_store),
                "by_task": dict(
                    Counter(
                        item.get("task", "unknown")
                        for item in state.writing_store.metadata
                        if "task" in item
                    )
                ),
            },
            "total": len(state.speaking_store.examples) + len(state.writing_store.examples),
            "last_loaded": datetime.now().isoformat(),
        }
    )
