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
# Google's copy of Maven Central, for Maven itself and the libraries: downloads from Maven Central can fail on Render's shared
# servers, and then no new version goes online (seen on 2026-12-24).
ENV MVNW_REPOURL=https://maven-central.storage-download.googleapis.com/maven2
RUN mkdir -p /root/.m2 && echo "<settings><mirrors><mirror><id>google</id><mirrorOf>central</mirrorOf><url>$MVNW_REPOURL</url></mirror></mirrors></settings>" \
  > /root/.m2/settings.xml
# Dependencies first: this layer is reused until pom.xml changes.
COPY backend/.mvn/ .mvn/
COPY backend/mvnw backend/pom.xml ./
RUN ./mvnw -B -ntp dependency:go-offline
COPY backend/src/ src/
COPY --from=frontend /src/dist/ src/main/resources/static/
# Tests and Checkstyle run in CI (mvnw verify); the tests need Docker, which is not available inside an image build.
RUN ./mvnw -B -ntp package -DskipTests -Dcheckstyle.skip \
 && java -Djarmode=tools -jar target/nexora-backend-*.jar extract --layers --application-filename app.jar --destination /layers

FROM eclipse-temurin:21-jre-alpine
# The base image can be some days behind the fixes of Alpine.
RUN apk upgrade --no-cache && addgroup -S nexora && adduser -S -G nexora -H nexora
WORKDIR /app
# Files belong to root, so the running process cannot change its own code.
COPY --from=backend /layers/dependencies/ ./
COPY --from=backend /layers/snapshot-dependencies/ ./
COPY --from=backend /layers/application/ ./
# Class data sharing: start once without a database, stop before serving, and keep the parsed classes. Later starts read them
# from this file, which saves about half of the start time on a slow processor (DECISIONS.md D31). Java ignores the file
# if it does not fit.
RUN java -XX:ArchiveClassesAtExit=app.jsa -XX:+UseSerialGC -Dspring.context.exit=onRefresh \
    -Dspring.datasource.url=jdbc:postgresql://127.0.0.1:1/none -Dspring.flyway.enabled=false \
    -Dspring.jpa.hibernate.ddl-auto=none -Dspring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect \
    -Dspring.jpa.properties.hibernate.boot.allow_jdbc_metadata_access=false -jar app.jar
USER nexora
EXPOSE 8080
ENV JAVA_OPTS="-XX:MaxRAMPercentage=60 -XX:+ExitOnOutOfMemoryError"
HEALTHCHECK --interval=10s --timeout=3s --start-period=60s --retries=5 \
  CMD wget -q -O /dev/null http://127.0.0.1:8080/actuator/health || exit 1
# exec: Java becomes process 1 and receives the stop signal, so requests can finish.
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -XX:SharedArchiveFile=app.jsa -jar app.jar"]
