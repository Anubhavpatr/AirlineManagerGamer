FROM gradle:8.14-jdk21 AS build
WORKDIR /workspace
COPY . /workspace
RUN ./gradlew :services:wallet-service:bootJar --no-daemon -x test

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S app && adduser -S app -G app
WORKDIR /app
COPY --from=build /workspace/services/wallet-service/build/libs/*.jar app.jar
USER app
EXPOSE 8083
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
