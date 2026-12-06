FROM maven:3.9.11-eclipse-temurin-25

WORKDIR /workspace
COPY backend ./backend
COPY frontend ./frontend

CMD ["mvn", "--batch-mode", "--no-transfer-progress", "-f", "backend/pom.xml", "clean", "verify"]
