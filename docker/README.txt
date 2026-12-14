EASYENGLISH - ONE IMAGE, ONE CONTAINER

Includes: web (Nginx), Spring Boot backend, Python AI service, MariaDB,
Redis, 9Router and the local ONNX/Whisper models. Android stays on the emulator.

The Dockerfile uses separate backend, Java runtime (jlink), web, router,
Python dependency and final runtime stages. Build tools, Python test suites
and pip caches are excluded from the final stage. MariaDB uses core runtime
packages; the empty system database is created in the volume on first boot.

FIRST RUN / START AGAIN (PowerShell, from the project root):
  .\run-docker.ps1

Rebuild after changing code:
  .\run-docker.ps1 -Build

Web: http://localhost:8088
Android emulator backend: http://10.0.2.2:8081/api/
9Router dashboard: http://localhost:20129
Demo account created on the first start: admin / admin

Docker Desktop must be running. Ports 8088 and 8081 must be free.
Stop an old host backend before starting this container on port 8081.
The first build downloads dependencies and takes longer than later starts.

The private file docker/local/runtime.env is generated from existing local
AI/backend env files. The current 9Router database is backed up consistently
to docker/local/router-seed and imported into the volume only on first use.
Neither file is included in the image or committed. Do not share these files
unless you intend to share the provider credentials they contain.

On another machine, create docker/local/runtime.env using runtime.env.example,
create docker/local/router-seed, then run docker compose up -d.
Configure your own providers in the 9Router dashboard if no seed is supplied.
LLM calls still need a configured provider and internet connection.

The image contains only schema and five demo exams, not personal accounts or
history from the host database. New accounts, history, AI jobs, Redis data and
9Router settings are stored in the persistent english-data volume.

Stop while keeping data:
  docker compose down

Inspect logs:
  docker compose logs --tail 100

Image name: easyenglish-all-in-one:local
Export for another computer:
  docker save -o easyenglish-all-in-one.tar easyenglish-all-in-one:local
Import on that computer:
  docker load -i easyenglish-all-in-one.tar

This packaging is intended for local demo/testing. It binds published ports
to localhost; do not publish the 9Router dashboard publicly.
