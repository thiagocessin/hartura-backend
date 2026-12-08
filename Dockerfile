# ---------- etapa de build ----------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app

# copia o pom primeiro para aproveitar o cache de dependências
COPY pom.xml .
RUN mvn -B dependency:go-offline

COPY src ./src
RUN mvn -B clean package -DskipTests

# ---------- etapa de execução ----------
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

RUN addgroup -S hartura && adduser -S hartura -G hartura
USER hartura

COPY --from=build /app/target/*.jar app.jar

EXPOSE 8080

# MaxRAMPercentage respeita o limite de memória do container
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]