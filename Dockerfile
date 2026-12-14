# syntax=docker/dockerfile:1
FROM maven:3.9.9-eclipse-temurin-17 AS backend
WORKDIR /build
COPY backend-eng/pom.xml ./
COPY backend-eng/src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp -DskipTests package

FROM backend AS java-runtime
RUN "$JAVA_HOME/bin/jlink" \
    --add-modules java.base,java.compiler,java.desktop,java.instrument,java.logging,java.management,java.naming,java.net.http,java.prefs,java.rmi,java.security.jgss,java.security.sasl,java.sql,java.transaction.xa,java.xml,jdk.attach,jdk.charsets,jdk.crypto.ec,jdk.jfr,jdk.management,jdk.management.agent,jdk.unsupported,jdk.zipfs \
    --strip-debug --no-header-files --no-man-pages --compress=2 --output /opt/java-runtime

FROM node:22-bookworm-slim AS web
WORKDIR /build
COPY frontend/package.json frontend/package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci --ignore-scripts --no-audit --no-fund
COPY frontend/index.html frontend/vite.config.js ./
COPY frontend/public ./public
COPY frontend/src ./src
ENV VITE_API_URL=/api NODE_OPTIONS=--max-old-space-size=2048
RUN npm run build

FROM node:22-bookworm-slim AS router
WORKDIR /opt/router
RUN --mount=type=cache,target=/root/.npm npm install --ignore-scripts --omit=dev --no-audit --no-fund 9router@0.5.95 better-sqlite3@13.0.3 sql.js@1.14.1
RUN apt-get update && apt-get install -y --no-install-recommends binutils \
    && strip --strip-unneeded /usr/local/bin/node \
    && find /opt/router -type f -name '*.js.map' -delete

FROM python:3.12-slim-bookworm AS python-deps
COPY ai-service/requirements_rag.txt /tmp/requirements.txt
RUN python -m venv /opt/venv
RUN --mount=type=cache,target=/root/.cache/pip /opt/venv/bin/pip install --no-compile \
    -r /tmp/requirements.txt gunicorn==23.0.0 pymysql==1.1.2 supervisor==4.3.0 'setuptools<81' \
    && /opt/venv/bin/pip uninstall -y pip \
    && find /opt/venv -type d \( -name __pycache__ -o -name tests \) -prune -exec rm -rf {} +

FROM python:3.12-slim-bookworm AS runtime
ENV PATH="/opt/venv/bin:/opt/java/bin:${PATH}" JAVA_HOME=/opt/java
ENV DEBIAN_FRONTEND=noninteractive PYTHONUNBUFFERED=1 PYTHONDONTWRITEBYTECODE=1 \
    HF_HOME=/opt/english/ai-service/models/huggingface \
    OPENAI_BASE_URL=http://127.0.0.1:20128/v1 OPENAI_MODEL=cx/gpt-5.6-luna \
    AI_JOB_STORE_PATH=/data/ai/evaluation_jobs.sqlite3 AI_ROLLOUT_MODE=new \
    AI_SERVICE_HOST=127.0.0.1 AI_SERVICE_PORT=5000 EMBEDDING_THREADS=2 WHISPER_CPU_THREADS=2 \
    OMP_NUM_THREADS=2 OPENBLAS_NUM_THREADS=2 AI_PREWARM_PROVIDER=false \
    AI_SERVICE_URL=http://127.0.0.1:5000 REDIS_HOST=127.0.0.1 \
    DB_URL="jdbc:mysql://127.0.0.1:3306/elearning2?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Ho_Chi_Minh" \
    DB_USERNAME=easyenglish RAG_EXAMPLES_PATH=/opt/english/ai-service/rag_examples.json \
    WEB_CORS_ORIGINS=http://localhost:8080,http://127.0.0.1:8080,http://localhost:5173 \
    JAVA_TOOL_OPTIONS="-Xms64m -Xmx384m -XX:+UseSerialGC -XX:ActiveProcessorCount=2" \
    EMAIL_VERIFICATION_ENABLED=false
RUN apt-get update && apt-get install -y --no-install-recommends \
    mariadb-server-core mariadb-client-core mariadb-common redis-server nginx libgomp1 libsndfile1 libfontconfig1 libfreetype6 ca-certificates \
    && groupadd --system mysql \
    && useradd --system --gid mysql --home-dir /nonexistent --no-create-home mysql \
    && rm -rf /var/lib/apt/lists/*
COPY --from=python-deps /opt/venv /opt/venv
COPY --from=java-runtime /opt/java-runtime /opt/java
COPY --from=router /usr/local/bin/node /usr/local/bin/node
COPY --from=router /opt/router /opt/router
COPY --from=backend /build/target/Elearning-0.0.1-SNAPSHOT.jar /opt/english/backend/backend.jar
COPY --from=web /build/build /var/www/english
WORKDIR /opt/english/ai-service
COPY ai-service/api_service_rag.py ai-service/rag_examples.json ai-service/speaking_question_bank.json ./
COPY ai-service/ielts_ai ./ielts_ai
COPY ai-service/config ./config
COPY ai-service/data/rubrics ./data/rubrics
COPY ai-service/data/error_guidance ./data/error_guidance
COPY ai-service/models ./models
COPY ai-service/faiss* ./
COPY docker /opt/english/docker
COPY ai-service/data/licenses ./data/licenses
RUN mkdir -p /etc/supervisor \
    && cp /opt/english/docker/nginx.conf /etc/nginx/nginx.conf \
    && cp /opt/english/docker/supervisord.conf /etc/supervisor/supervisord.conf \
    && chmod +x /opt/english/docker/entrypoint.sh \
    && mkdir -p /run/mysqld /data /var/log/english
EXPOSE 8080 8081 20128
VOLUME ["/data"]
HEALTHCHECK --interval=15s --timeout=10s --start-period=180s --retries=5 CMD ["python", "/opt/english/docker/healthcheck.py"]
ENTRYPOINT ["/opt/english/docker/entrypoint.sh"]
