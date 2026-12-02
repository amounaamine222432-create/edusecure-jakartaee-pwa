FROM maven:3.9.11-eclipse-temurin-25

WORKDIR /workspace
COPY backend ./backend

CMD ["mvn", "--batch-mode", "--no-transfer-progress", "-f", "backend/pom.xml", "clean", "verify"]
