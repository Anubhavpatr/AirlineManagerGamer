FROM gradle:8.14-jdk21 AS build
WORKDIR /workspace
COPY . /workspace
RUN ./gradlew :services:gateway-service:bootJar --no-daemon -x test

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /workspace/services/gateway-service/build/libs/*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
