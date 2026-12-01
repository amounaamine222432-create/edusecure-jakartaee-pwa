# Built on GitHub Actions from the verified CI WAR, never from unverified source on Azure.
FROM quay.io/wildfly/wildfly:42.0.0.Final-jdk21 AS wildfly-distribution
FROM eclipse-temurin:25-jre
ENV JBOSS_HOME=/opt/jboss/wildfly
ENV PATH="${JBOSS_HOME}/bin:${PATH}"
COPY --from=wildfly-distribution --chown=1000:0 /opt/jboss/wildfly/ /opt/jboss/wildfly/
RUN ${JBOSS_HOME}/bin/jboss-cli.sh --commands="embed-server,/subsystem=undertow/server=default-server/host=edusecure-api-host:add(alias=[api])" \
    && rm -rf ${JBOSS_HOME}/standalone/configuration/standalone_xml_history \
    && chown -R 1000:0 ${JBOSS_HOME} && chmod -R g=u ${JBOSS_HOME}
COPY --chown=1000:0 artifacts/api/edusecure-api-1.0.0-SNAPSHOT.war ${JBOSS_HOME}/standalone/deployments/
COPY --chown=1000:0 deployment/docker/api-entrypoint.sh /opt/jboss/api-entrypoint.sh
USER 1000
EXPOSE 8080
ENTRYPOINT ["/opt/jboss/api-entrypoint.sh"]
