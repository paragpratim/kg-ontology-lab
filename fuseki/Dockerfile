FROM ubuntu:22.04 AS download

ARG FUSEKI_VERSION=6.3.0
ARG FUSEKI_SHA512=18bb611a667d70842243b423fecd36c247e43d495d12889908e38711b57bea547d07641bd8b6dcacba6e40c019e6fce736adb3240e63799676bfba31c3e3bc7f

RUN apt-get update \
    && apt-get install -y --no-install-recommends curl ca-certificates \
    && rm -rf /var/lib/apt/lists/* \
    && curl -fsSL "https://archive.apache.org/dist/jena/binaries/apache-jena-fuseki-${FUSEKI_VERSION}.tar.gz" -o /tmp/fuseki.tar.gz \
    && echo "${FUSEKI_SHA512}  /tmp/fuseki.tar.gz" | sha512sum -c - \
    && mkdir -p /opt/fuseki /fuseki/databases/codegraph \
    && tar -xzf /tmp/fuseki.tar.gz --strip-components=1 -C /opt/fuseki \
    && rm /tmp/fuseki.tar.gz \
    && chown -R 10001:10001 /fuseki

FROM gcr.io/distroless/java25-debian13:nonroot
COPY --from=download /opt/fuseki/fuseki-server.jar /opt/fuseki/fuseki-server.jar
COPY --from=download /opt/fuseki/log4j2.properties /opt/fuseki/log4j2.properties
COPY --from=download --chown=10001:10001 /fuseki /fuseki
ENV FUSEKI_BASE=/fuseki
WORKDIR /fuseki
USER 10001:10001
EXPOSE 3030
ENTRYPOINT ["/usr/bin/java", "-Xmx4G", "-Dlog4j.configurationFile=/opt/fuseki/log4j2.properties", "-cp", "/opt/fuseki/fuseki-server.jar:/fuseki/extra/*", "org.apache.jena.fuseki.main.cmds.FusekiServerUICmd"]
CMD ["--update", "--loc=/fuseki/databases/codegraph", "/codegraph"]
