# ---- Etapa 1: build com Maven ----
FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /workspace

# Baixa dependências numa camada separada (cache entre builds quando só o código muda)
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B -q -DskipTests package

# ---- Etapa 2: imagem final só com o JRE ----
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

RUN addgroup -S app && adduser -S app -G app
COPY --from=build /workspace/target/simple-task-queue-api-*.jar app.jar
USER app

EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
