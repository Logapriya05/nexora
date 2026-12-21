# syntax=docker/dockerfile:1
# One image for the whole app: Spring Boot also serves the built React files, so the browser sees a single
# origin (cookies and CSRF work as in development) and no separate web server container is needed.

FROM node:22-alpine AS frontend
WORKDIR /src
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

FROM eclipse-temurin:21-jdk AS backend
WORKDIR /src
# Dependencies first: this layer is reused until pom.xml changes.
COPY backend/.mvn/ .mvn/
COPY backend/mvnw backend/pom.xml ./
RUN ./mvnw -B -ntp dependency:go-offline
COPY backend/src/ src/
COPY --from=frontend /src/dist/ src/main/resources/static/
# Tests run in CI (mvnw verify); they need Docker, which is not available inside an image build.
RUN ./mvnw -B -ntp package -DskipTests \
 && java -Djarmode=tools -jar target/nexora-backend-*.jar extract --layers --launcher --destination /layers

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S nexora && adduser -S -G nexora -H nexora
WORKDIR /app
# Files belong to root, so the running process cannot change its own code.
COPY --from=backend /layers/dependencies/ ./
COPY --from=backend /layers/spring-boot-loader/ ./
COPY --from=backend /layers/snapshot-dependencies/ ./
COPY --from=backend /layers/application/ ./
USER nexora
EXPOSE 8080
ENV JAVA_OPTS="-XX:MaxRAMPercentage=60 -XX:+ExitOnOutOfMemoryError"
HEALTHCHECK --interval=10s --timeout=3s --start-period=60s --retries=5 \
  CMD wget -q -O /dev/null http://127.0.0.1:8080/actuator/health || exit 1
# exec: Java becomes process 1 and receives the stop signal, so requests can finish.
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS org.springframework.boot.loader.launch.JarLauncher"]
