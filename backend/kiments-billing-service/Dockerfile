FROM maven:3.9.11-eclipse-temurin-21-alpine AS build
WORKDIR /app
COPY pom.xml ./
COPY src src
RUN mvn -B --no-transfer-progress -DskipTests package

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
RUN addgroup -S kiments && adduser -S kiments -G kiments
COPY --from=build /app/target/*.jar app.jar
RUN mkdir -p /app/storage/billing && chown -R kiments:kiments /app
USER kiments
EXPOSE 8084
ENTRYPOINT ["java", "-jar", "/app/app.jar"]

