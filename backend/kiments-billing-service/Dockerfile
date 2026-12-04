FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /app
COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY src src
RUN chmod +x mvnw && ./mvnw -B -DskipTests package

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
RUN addgroup -S kiments && adduser -S kiments -G kiments
COPY --from=build /app/target/*.jar app.jar
RUN mkdir -p /app/storage/billing && chown -R kiments:kiments /app
USER kiments
EXPOSE 8084
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
