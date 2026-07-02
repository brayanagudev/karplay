FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build

COPY pom.xml .
RUN mvn -q -B dependency:go-offline

COPY src ./src
RUN mvn -q -B -DskipTests package

FROM eclipse-temurin:17-jre-alpine
WORKDIR /app

RUN addgroup -S karpay && adduser -S karpay -G karpay
COPY --from=build /build/target/ach-validation-service.jar app.jar
RUN chown karpay:karpay app.jar
USER karpay

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
