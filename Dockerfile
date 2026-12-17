# syntax=docker/dockerfile:1
# One Dockerfile for every Spring Boot module. Pick the module with a build argument:
#   docker build --build-arg MODULE=order-service -t flashsale/order-service .

############ Stage 1: build the jar (JDK + Maven, thrown away afterwards) ############
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace
ARG MODULE

COPY . .
RUN chmod +x mvnw

# --mount=type=cache keeps ~/.m2 between builds: dependencies download only once
RUN --mount=type=cache,target=/root/.m2,sharing=locked \
    ./mvnw -B -q -pl ${MODULE} -am package -DskipTests \
 && cp ${MODULE}/target/*.jar app.jar \
 && java -Djarmode=tools -jar app.jar extract --layers --destination extracted

############ Stage 2: run (small JRE image, no build tools, no source) ############
FROM eclipse-temurin:21-jre
WORKDIR /app

# never run as root inside the container
RUN groupadd --system spring && useradd --system --gid spring spring
USER spring

# one Docker layer per Spring Boot layer, least-changing first:
# a code change rebuilds only the small "application" layer
COPY --from=build /workspace/extracted/dependencies/ ./
COPY --from=build /workspace/extracted/spring-boot-loader/ ./
COPY --from=build /workspace/extracted/snapshot-dependencies/ ./
COPY --from=build /workspace/extracted/application/ ./

# size the heap from the container's memory limit, not the host's RAM
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"

ENTRYPOINT ["java", "-jar", "app.jar"]
