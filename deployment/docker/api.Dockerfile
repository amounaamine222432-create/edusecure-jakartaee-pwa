FROM maven:3.9.11-eclipse-temurin-25 AS build

WORKDIR /workspace
COPY backend ./backend
COPY frontend ./frontend

RUN mvn --batch-mode --no-transfer-progress \
    -f backend/pom.xml clean verify

FROM quay.io/wildfly/wildfly:42.0.0.Final-jdk21 AS wildfly-distribution

FROM eclipse-temurin:25-jre

ENV JBOSS_HOME=/opt/jboss/wildfly
ENV PATH="${JBOSS_HOME}/bin:${PATH}"

COPY --from=wildfly-distribution --chown=1000:0 \
    /opt/jboss/wildfly/ /opt/jboss/wildfly/

# jboss-web.xml lie le WAR a cet hote virtuel. L'alias "api" correspond au
# Host transmis par le reverse proxy Nginx du compose.
RUN ${JBOSS_HOME}/bin/jboss-cli.sh --commands="embed-server,/subsystem=undertow/server=default-server/host=edusecure-api-host:add(alias=[api]),/subsystem=undertow/server=default-server/host=edusecure-pwa-host:add(alias=[web])" \
    && rm -rf ${JBOSS_HOME}/standalone/configuration/standalone_xml_history \
    && chown -R 1000:0 ${JBOSS_HOME} \
    && chmod -R g=u ${JBOSS_HOME}

COPY --from=build --chown=1000:0 \
    /workspace/backend/edusecure-api/target/edusecure-api-1.0.0-SNAPSHOT.war \
    /opt/jboss/wildfly/standalone/deployments/

COPY --from=build --chown=1000:0 /workspace/backend/edusecure-pwa/target/edusecure-pwa-1.0.0-SNAPSHOT.war /opt/jboss/wildfly/standalone/deployments/

COPY --chown=1000:0 deployment/docker/api-entrypoint.sh /opt/jboss/api-entrypoint.sh

# Apply PWA security headers directly in Undertow.
COPY --chown=1000:0 deployment/docker/harden-pwa.cli /opt/jboss/harden-pwa.cli

RUN ${JBOSS_HOME}/bin/jboss-cli.sh --file=/opt/jboss/harden-pwa.cli \
    && rm -rf ${JBOSS_HOME}/standalone/configuration/standalone_xml_history \
    && chown -R 1000:0 ${JBOSS_HOME}/standalone/configuration

USER 1000
EXPOSE 8080

ENTRYPOINT ["/opt/jboss/api-entrypoint.sh"]

