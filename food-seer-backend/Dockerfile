# FoodSeer backend: build the Spring Boot jar with Maven, run it on a JRE.
# Used by docker-compose.yml at the repo root; tests run in CI, not here.

FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
COPY src ./src
# The cache mount keeps downloaded dependencies between builds.
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -DskipTests package \
    && cp target/csc-510-*.jar /src/app.jar

FROM eclipse-temurin:21-jre
WORKDIR /app
# Run as a normal user, with a directory it owns for the fitness files
# (docker-compose.yml mounts a volume there).
RUN useradd --system --create-home foodseer \
    && mkdir -p /data/fitness && chown foodseer /data/fitness
COPY --from=build /src/app.jar /app/app.jar
USER foodseer
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
