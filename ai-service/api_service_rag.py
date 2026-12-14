"""Executable entrypoint for the IELTS AI service.

Application code lives in ``ielts_ai``. Keeping this file small preserves the
existing ``python api_service_rag.py`` command without coupling routes, models,
retrieval and persistence in one module.
"""

from ielts_ai import create_app


app = create_app()


if __name__ == "__main__":
    settings = app.extensions["ielts_runtime"].settings
    print("=" * 60)
    print("IELTS AI service")
    print(f"Embedding: {settings.embedding_model} ({settings.embedding_backend})")
    print(f"Transcription: faster-whisper {settings.whisper_model}")
    print(f"LLM: {settings.llm_model} via {settings.llm_base_url}")
    print("=" * 60)
    app.run(
        debug=False,
        host=settings.host,
        port=settings.port,
        use_reloader=False,
    )
