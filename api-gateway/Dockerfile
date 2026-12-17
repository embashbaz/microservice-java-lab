# ───────────── Stage 1: build ─────────────
# A big image with Maven + the full JDK. Used only to compile; thrown away afterwards.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build

# Copy pom.xml first and download dependencies on their own layer.
# Docker caches each step: as long as pom.xml doesn't change, this slow step is skipped
# on rebuilds, even when you change Java code.
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B -q package -DskipTests

# ───────────── Stage 2: runtime ─────────────
# A small image with only the Java runtime (JRE), with no Maven, compiler or source code.
FROM eclipse-temurin:21-jre
WORKDIR /app

# curl is used by the Docker health check.
RUN apt-get update && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*

# Don't run as root inside the container.
RUN groupadd --system spring && useradd --system --gid spring spring
USER spring

# Take ONLY the built jar from stage 1.
COPY --from=build /build/target/*.jar app.jar

EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]