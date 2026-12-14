FROM easyenglish-all-in-one:local
COPY backend-eng/target/Elearning-0.0.1-SNAPSHOT.jar /opt/english/backend/backend.jar
COPY ai-service/ielts_ai/conversation/speech.py /opt/english/ai-service/ielts_ai/conversation/speech.py
COPY ai-service/ielts_ai/routes/conversation.py /opt/english/ai-service/ielts_ai/routes/conversation.py
