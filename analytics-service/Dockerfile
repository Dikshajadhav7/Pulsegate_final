# syntax=docker/dockerfile:1.7
# Build context is the repository root: the module needs the parent pom and
# pulsegate-common. docker build -f analytics-service/Dockerfile .

FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
# Bounded so several image builds can run on a laptop-sized Docker VM.
ENV MAVEN_OPTS="-Xmx768m -XX:+UseSerialGC"
COPY . .
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q -pl analytics-service -am package -Dmaven.test.skip=true

# Splitting the jar into layers keeps dependencies, which rarely change, in
# their own image layer so a code change only ships the application layer.
FROM eclipse-temurin:21-jre-alpine AS extract
WORKDIR /extract
COPY --from=build /workspace/analytics-service/target/analytics-service.jar app.jar
RUN java -Djarmode=tools -jar app.jar extract --layers --launcher --destination layers

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S -g 10001 pulsegate && adduser -S -u 10001 -G pulsegate pulsegate
WORKDIR /app
COPY --from=extract /extract/layers/dependencies/ ./
COPY --from=extract /extract/layers/spring-boot-loader/ ./
COPY --from=extract /extract/layers/snapshot-dependencies/ ./
COPY --from=extract /extract/layers/application/ ./
USER 10001
EXPOSE 8083
ENV SPRING_PROFILES_ACTIVE=prod \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
HEALTHCHECK --interval=15s --timeout=3s --start-period=60s --retries=5 \
    CMD wget -qO- http://localhost:8083/actuator/health/readiness > /dev/null || exit 1
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
