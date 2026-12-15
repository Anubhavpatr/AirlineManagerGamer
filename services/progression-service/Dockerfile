FROM gradle:8.14-jdk21 AS build
WORKDIR /workspace
COPY . /workspace
# One Gradle home for all service images, used by one build at a time: 13 parallel builds that each download
# every dependency get "429 Too Many Requests" from Maven Central.
RUN --mount=type=cache,id=airline-manager-gradle,target=/gradle-home,sharing=locked \
    GRADLE_USER_HOME=/gradle-home ./gradlew :services:progression-service:bootJar --no-daemon --build-cache -x test

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S app && adduser -S app -G app
WORKDIR /app
COPY --from=build /workspace/services/progression-service/build/libs/*.jar app.jar
USER app
EXPOSE 8089
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
