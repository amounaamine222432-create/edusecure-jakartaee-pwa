# Build from the CI-attested IAM WAR.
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
    deployment/docker/prod/provision-iam-tls.cli \
    /opt/jboss/provision-iam-tls.cli

# Immutable production profile.
COPY --chown=0:0 --chmod=0444 deployment/wildfly/prod/edusecure-prod.properties /opt/edusecure/profiles/edusecure-prod.properties

COPY --chown=0:0 --chmod=0555 deployment/docker/prod/require-prod-profile.sh /opt/jboss/require-prod-profile.sh

RUN sha256sum /opt/edusecure/profiles/edusecure-prod.properties > /opt/edusecure/profiles/prod.sha256 \
    && chmod 0444 /opt/edusecure/profiles/prod.sha256 \
    && chmod 0555 /opt/edusecure /opt/edusecure/profiles

USER 1000

# Validate immutable production profile as runtime user.
RUN test "$(id -u)" = "1000" \
    && test -x /opt/edusecure \
    && test -x /opt/edusecure/profiles \
    && test ! -w /opt/edusecure \
    && test ! -w /opt/edusecure/profiles \
    && test -f /opt/edusecure/profiles/edusecure-prod.properties \
    && test -r /opt/edusecure/profiles/edusecure-prod.properties \
    && test ! -w /opt/edusecure/profiles/edusecure-prod.properties \
    && test ! -L /opt/edusecure/profiles/edusecure-prod.properties \
    && test ! -w /opt/edusecure/profiles/prod.sha256 \
    && sha256sum --check --status /opt/edusecure/profiles/prod.sha256 \
    && EDUSECURE_ENVIRONMENT=prod \
       EDUSECURE_SECRET_MODE=elytron \
       EDUSECURE_STORAGE=postgres \
       /bin/sh /opt/jboss/require-prod-profile.sh


EXPOSE 8443

ENTRYPOINT ["/bin/sh", "/opt/jboss/iam-entrypoint-prod.sh"]
