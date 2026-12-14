# Small patch layer for an existing all-in-one local image.
# The root multi-stage Dockerfile remains the complete build from source.
FROM easyenglish-all-in-one:local
RUN /usr/local/bin/python -m pip --python /opt/venv install --no-cache-dir --no-compile nemoguardrails==0.24.1
COPY ai-service/ielts_ai/jobs.py ai-service/ielts_ai/orchestrator.py /opt/english/ai-service/ielts_ai/
COPY ai-service/ielts_ai/llm.py /opt/english/ai-service/ielts_ai/llm.py
COPY ai-service/ielts_ai/app.py /opt/english/ai-service/ielts_ai/app.py
COPY ai-service/ielts_ai/retrieval/hybrid.py ai-service/ielts_ai/retrieval/models.py /opt/english/ai-service/ielts_ai/retrieval/
COPY ai-service/ielts_ai/routes/health.py ai-service/ielts_ai/routes/common.py /opt/english/ai-service/ielts_ai/routes/
COPY ai-service/ielts_ai/routes/guardrails.py /opt/english/ai-service/ielts_ai/routes/guardrails.py
COPY ai-service/ielts_ai/guardrails/ /opt/english/ai-service/ielts_ai/guardrails/
COPY frontend/build/ /var/www/english/
COPY backend-eng/target/Elearning-0.0.1-SNAPSHOT.jar /opt/english/backend/backend.jar
