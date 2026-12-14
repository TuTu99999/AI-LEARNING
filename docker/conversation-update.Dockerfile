FROM easyenglish-all-in-one:local
COPY backend-eng/target/Elearning-0.0.1-SNAPSHOT.jar /opt/english/backend/backend.jar
COPY ai-service/ielts_ai/app.py /opt/english/ai-service/ielts_ai/app.py
COPY ai-service/ielts_ai/runtime.py /opt/english/ai-service/ielts_ai/runtime.py
COPY ai-service/ielts_ai/conversation/ /opt/english/ai-service/ielts_ai/conversation/
COPY ai-service/ielts_ai/routes/conversation.py /opt/english/ai-service/ielts_ai/routes/conversation.py
