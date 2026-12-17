# Imperial Palace — hospedagem (Java 21 + React, visual igual ao do Git)
# 1) Compila o frontend (gera src/main/resources/static)
FROM node:22-alpine AS frontend
WORKDIR /app/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

# 2) Compila o Java com o site já dentro
FROM maven:3.9-eclipse-temurin-21 AS backend
WORKDIR /app
COPY pom.xml ./
COPY src/ ./src/
COPY --from=frontend /app/src/main/resources/static ./src/main/resources/static
RUN mvn -q -DskipTests package

# 3) Roda só o Java (banco H2 em /app/data)
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=backend /app/target/*.jar app.jar
RUN mkdir -p /app/data
ENV SERVER_PORT=8080
ENV DB_PATH=/app/data/imperial-palace
EXPOSE 8080
# A hospedagem manda a porta em PORT; sem PORT, usa 8080.
CMD ["sh", "-c", "SERVER_PORT=${PORT:-8080} java -jar app.jar"]
