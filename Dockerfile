FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY pom.xml ./
COPY src ./src
# Тесты не гоняем в образе: интеграционным тестам нужен Docker, их место в CI.
RUN mvn -B -Dmaven.test.skip=true package

FROM eclipse-temurin:21-jre
WORKDIR /app
RUN groupadd --system app && useradd --system --gid app app
COPY --from=build --chown=app:app /workspace/target/*.jar app.jar
# Приложение работает не под root.
USER app
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
