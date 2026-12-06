# DEV image built from locally packaged WAR artifacts.
FROM quay.io/wildfly/wildfly:42.0.0.Final-jdk21 AS wildfly-distribution

FROM eclipse-temurin:25-jre

ENV JBOSS_HOME=/opt/jboss/wildfly
ENV PATH="${JBOSS_HOME}/bin:${PATH}"

COPY --from=wildfly-distribution --chown=1000:0 \
    /opt/jboss/wildfly/ /opt/jboss/wildfly/

RUN ${JBOSS_HOME}/bin/jboss-cli.sh --commands="embed-server,/subsystem=undertow/server=default-server/host=edusecure-iam-host:add(alias=[iam]),/subsystem=undertow/application-security-domain=other:write-attribute(name=integrated-jaspi,value=false)" \
    && rm -rf ${JBOSS_HOME}/standalone/configuration/standalone_xml_history \
    && chown -R 1000:0 ${JBOSS_HOME} \
    && chmod -R g=u ${JBOSS_HOME}

COPY --chown=1000:0 \
    artifacts/iam/edusecure-iam-1.0.0-SNAPSHOT.war \
    ${JBOSS_HOME}/standalone/deployments/

COPY --chown=1000:0 \
    deployment/docker/api-entrypoint.sh \
    /opt/jboss/api-entrypoint.sh

COPY --chown=0:0 --chmod=0555 \
    deployment/docker/prod/read-cs-master.sh \
    /opt/jboss/read-cs-master.sh

COPY --chown=1000:0 \
    deployment/docker/prod/provision-credential-store.cli \
    /opt/jboss/provision-credential-store.cli

COPY --chown=1000:0 \
    deployment/docker/prod/iam-entrypoint-prod.sh \
    /opt/jboss/iam-entrypoint-prod.sh

COPY --chown=1000:0 \
    deployment/docker/prod/harden-tls.cli \
    /opt/jboss/harden-tls.cli

RUN ${JBOSS_HOME}/bin/jboss-cli.sh \
    --file=/opt/jboss/harden-tls.cli \
    && rm -rf ${JBOSS_HOME}/standalone/configuration/standalone_xml_history \
    && chown -R 1000:0 ${JBOSS_HOME}/standalone/configuration

COPY --chown=1000:0 \
    deployment/docker/dev/provision-iam-tls-dev.cli \
    /opt/jboss/provision-iam-tls-dev.cli

# Dedicated development configuration.
COPY --chown=0:0 --chmod=0444 deployment/wildfly/dev/edusecure-dev.properties /opt/edusecure/profiles/edusecure-dev.properties

COPY --chown=0:0 --chmod=0555 deployment/docker/dev/entrypoint-dev.sh /opt/jboss/entrypoint-dev.sh

USER 1000

EXPOSE 8443

ENTRYPOINT ["/bin/sh", "/opt/jboss/entrypoint-dev.sh"]
