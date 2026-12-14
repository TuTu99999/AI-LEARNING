ARG RUNTIME_IMAGE=easyenglish-all-in-one:local
FROM ${RUNTIME_IMAGE}
COPY ai-service/ielts_ai/agents/feedback.py /opt/english/ai-service/ielts_ai/agents/feedback.py
COPY ai-service/ielts_ai/speaking/pronunciation_feedback.py /opt/english/ai-service/ielts_ai/speaking/pronunciation_feedback.py
