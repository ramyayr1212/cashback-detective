FROM node:26.13.1-bookworm-slim@sha256:0042e17d232a87a2cd485be1da7900fca4d10a4ad11b29e9285da1d2e54798c9 AS node
FROM eclipse-temurin:21-jdk-jammy@sha256:d8f38a1b0dd10ea48bfdd161614157d29ef6154ca86371446dcd54cadcda8faf AS build
ARG SOURCE_DATE_EPOCH=1796342400
WORKDIR /build
RUN apt-get update \
    && apt-get install -y --no-install-recommends libatomic1 unzip \
    && rm -rf /var/lib/apt/lists/*
COPY --from=node /usr/local/bin/node /usr/local/bin/node
COPY --from=node /usr/local/lib/node_modules/npm /usr/local/lib/node_modules/npm
RUN ln -s ../lib/node_modules/npm/bin/npm-cli.js /usr/local/bin/npm
COPY pom.xml mvnw ./
COPY .mvn/wrapper/maven-wrapper.properties .mvn/wrapper/maven-wrapper.properties
COPY frontend/package.json frontend/package-lock.json frontend/tsconfig.json frontend/vite.config.ts frontend/index.html frontend/
COPY frontend/src frontend/src
COPY fixtures/synthetic/reconciliation/statement.csv fixtures/synthetic/reconciliation/policy.json fixtures/synthetic/reconciliation/
COPY src/main src/main
RUN ./mvnw -B -ntp -Pproduction -Dmaven.test.skip=true package \
    && touch -d "@$SOURCE_DATE_EPOCH" target/cashback-detective-0.1.0-SNAPSHOT.jar

FROM eclipse-temurin:21-jre-jammy@sha256:a1f290685211bdddc1bae17d9de360807e6e2c21db84111d9420416786905e9c
WORKDIR /app
COPY --from=build /build/target/cashback-detective-0.1.0-SNAPSHOT.jar /app/application.jar
USER 10001:10001
EXPOSE 8080
STOPSIGNAL SIGTERM
HEALTHCHECK --interval=10s --timeout=3s --start-period=25s --retries=5 \
    CMD ["bash", "-ec", "exec 3<>/dev/tcp/127.0.0.1/8080; printf 'GET /healthz HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n' >&3; read -r protocol status remainder <&3; test \"$status\" = 200"]
ENTRYPOINT ["java", "-jar", "/app/application.jar"]
