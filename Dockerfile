# syntax=docker/dockerfile:1
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -q -B dependency:go-offline
COPY src src
RUN --mount=type=cache,target=/root/.m2 mvn -q -B -DskipTests package && cp target/statemint.jar /statemint.jar

FROM eclipse-temurin:21-jre-jammy
RUN useradd --system --uid 10001 statemint
USER statemint
WORKDIR /app
COPY --from=build /statemint.jar /app/statemint.jar
ENV STATEMINT_HOST=0.0.0.0 JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
EXPOSE 8086
HEALTHCHECK --interval=10s --timeout=3s --start-period=30s --retries=5 \
  CMD bash -c 'exec 3<>/dev/tcp/127.0.0.1/8086 && printf "GET /api/v1/health HTTP/1.0\r\n\r\n" >&3 && grep -q "\"UP\"" <&3'
ENTRYPOINT ["java", "-jar", "/app/statemint.jar"]
