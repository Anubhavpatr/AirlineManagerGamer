FROM gradle:8.14-jdk21 AS build
WORKDIR /workspace
COPY . /workspace
RUN ./gradlew :services:progression-service:bootJar --no-daemon -x test

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S app && adduser -S app -G app
WORKDIR /app
COPY --from=build /workspace/services/progression-service/build/libs/*.jar app.jar
USER app
EXPOSE 8089
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
