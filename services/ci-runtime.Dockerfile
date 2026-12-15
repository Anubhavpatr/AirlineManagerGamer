# Used only by the `images` job of .github/workflows/ci.yml. The `backend` job has already built and
# tested the jar, so this file runs no Gradle and downloads nothing from Maven Central (run 21 failed on
# "429 Too Many Requests"). docker compose and local builds keep using services/<service>/Dockerfile.
# Keep the runtime part equal to the last stage of those files.
#
# Build context: a folder that holds <service>.jar.
FROM eclipse-temurin:21-jre-alpine
ARG SERVICE
ARG PORT
RUN addgroup -S app && adduser -S app -G app
WORKDIR /app
COPY ${SERVICE}.jar app.jar
USER app
EXPOSE ${PORT}
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
