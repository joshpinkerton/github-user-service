# syntax=docker/dockerfile:1

# ---- Build stage: compile and package the boot jar inside the image ----------------
# Self-contained so no local JDK/Gradle is required to produce the artifact.
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace

# Copy build inputs first (wrapper + build scripts) so Docker can cache the dependency
# download layer independently of source changes.
COPY gradlew ./
COPY gradle ./gradle
COPY settings.gradle.kts build.gradle.kts ./
RUN chmod +x gradlew

COPY src ./src
RUN ./gradlew clean bootJar --no-daemon

# ---- Runtime stage: slim JRE, non-root, just the boot jar --------------------------
FROM eclipse-temurin:21-jre AS runtime
WORKDIR /app

# Run as an unprivileged user rather than root.
RUN useradd --system --uid 1001 --create-home appuser
USER appuser

# Copy only the executable boot jar (the -plain.jar is left behind).
COPY --from=build /workspace/build/libs/github-user-service-*-SNAPSHOT.jar app.jar

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
