# Open Code Studio — Local Build & Companion Environment
FROM eclipse-temurin:21-jdk-jammy

RUN apt-get update && apt-get install -y \
    curl unzip git nodejs npm \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /workspace
COPY . /workspace

CMD ["bash", "-c", "echo 'Open Code Studio workspace container ready. Run gradle :app:assembleDebug or start local OpenCode/Hermes services.' && tail -f /dev/null"]
