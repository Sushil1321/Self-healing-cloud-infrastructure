FROM docker:27-cli AS docker-cli

FROM eclipse-temurin:17-jre-jammy

RUN apt-get update \
    && apt-get install -y --no-install-recommends ca-certificates git \
    && rm -rf /var/lib/apt/lists/*

COPY --from=docker-cli /usr/local/bin/docker /usr/local/bin/docker
COPY target/backend-0.0.1-SNAPSHOT.jar /app/backend.jar

ENV JAVA_TOOL_OPTIONS="-XX:InitialRAMPercentage=20 -XX:MaxRAMPercentage=55"
EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/app/backend.jar"]
