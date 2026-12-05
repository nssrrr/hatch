# syntax=docker/dockerfile:1
# Builds any one Hatch service. The build context is services/, and SERVICE picks the Maven module:
#   docker build --build-arg SERVICE=platform-service -t hatch/platform-service services
# Tests don't run here (they need Docker themselves). Run ./mvnw verify before building images.
# Base images are named in full (docker.io/library/...): Podman, which builds the Meta simulator on its server, refuses
# short names that more than one registry could answer. Docker treats both forms as the same image.

FROM docker.io/library/eclipse-temurin:25-jdk AS build
ARG SERVICE
WORKDIR /build
COPY . .
RUN chmod +x mvnw
# The Maven cache survives between builds, so dependencies download once for all five services
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -q -pl "${SERVICE}" -am package -DskipTests
RUN cp "${SERVICE}/target/${SERVICE}-0.0.1-SNAPSHOT.jar" /build/app.jar

FROM docker.io/library/eclipse-temurin:25-jre
RUN useradd --system --uid 10001 hatch
WORKDIR /app
COPY --from=build /build/app.jar app.jar
USER hatch
# Use most of the container's memory limit for the heap, instead of Java's default quarter
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75.0"
ENTRYPOINT ["java", "-jar", "app.jar"]
