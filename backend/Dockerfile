# --- Stage 1: Build multi-module Maven reactor ---
FROM maven:3.9-eclipse-temurin-21 AS builder
WORKDIR /workspace

COPY backend/pom.xml ./pom.xml
COPY backend/edusecure-api/pom.xml ./edusecure-api/
COPY backend/edusecure-common/pom.xml ./edusecure-common/
COPY backend/edusecure-crypto/pom.xml ./edusecure-crypto/
COPY backend/edusecure-fingerprint/pom.xml ./edusecure-fingerprint/
COPY backend/edusecure-persistence/pom.xml ./edusecure-persistence/
COPY backend/edusecure-security/pom.xml ./edusecure-security/
COPY backend/edusecure-steganography/pom.xml ./edusecure-steganography/
COPY backend/edusecure-watermark/pom.xml ./edusecure-watermark/

RUN mvn -B dependency:go-offline -DskipTests

COPY backend/ .
RUN mvn -B clean package -DskipTests

# --- Stage 2: WildFly runtime with dev CLI configuration ---
FROM quay.io/wildfly/wildfly:latest

USER root

COPY --from=builder /workspace/edusecure-api/target/edusecure-api-1.0.0-SNAPSHOT.war /opt/jboss/wildfly/standalone/deployments/
COPY frontend/pwa /opt/jboss/wildfly/pwa

COPY deployment/wildfly/dev/edusecure-dev.properties /opt/jboss/wildfly/standalone/configuration/edusecure-dev.properties
COPY deployment/wildfly/dev/*.cli /opt/jboss/wildfly/cli-dev/
RUN sed -i 's|C:/edusecure/pwa|/opt/jboss/wildfly/pwa|g' /opt/jboss/wildfly/cli-dev/*.cli \
    && sed -i 's|host\.path=C:/edusecure/pwa|host.path=/opt/jboss/wildfly/pwa|g' /opt/jboss/wildfly/standalone/configuration/edusecure-dev.properties

RUN /opt/jboss/wildfly/bin/jboss-cli.sh --connect --command="embed-server --std-out=echo --properties=/opt/jboss/wildfly/standalone/configuration/edusecure-dev.properties, run-batch --file=/opt/jboss/wildfly/cli-dev/default-host-dev.cli, run-batch --file=/opt/jboss/wildfly/cli-dev/add-host-dev.cli, run-batch --file=/opt/jboss/wildfly/cli-dev/add-api-dev.cli, stop-embedded-server" \
    && chown -R jboss:root /opt/jboss/wildfly

USER jboss
EXPOSE 8080 9990
CMD ["/opt/jboss/wildfly/bin/standalone.sh", "-b", "0.0.0.0", "-bmanagement", "0.0.0.0", "-P", "/opt/jboss/wildfly/standalone/configuration/edusecure-dev.properties"]