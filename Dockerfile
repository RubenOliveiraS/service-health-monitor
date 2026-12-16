# syntax=docker/dockerfile:1

# The build stages run on the machine that builds ($BUILDPLATFORM), whatever the target:
# the page and the .jar are the same on every CPU. Only the last stage is per platform,
# and it runs nothing, so an ARM image is built without emulating ARM.

# 1. The status page (TypeScript → static files).
FROM --platform=$BUILDPLATFORM node:22-alpine AS web
WORKDIR /web
COPY web/package.json web/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY web/ ./
RUN npm run build -- --outDir dist

# 2. The service. Dependencies first, in their own layer, so a code change
#    does not download them again.
FROM --platform=$BUILDPLATFORM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /build
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN ./mvnw -B -q dependency:go-offline
COPY src/ src/
COPY --from=web /web/dist/ src/main/resources/static/
RUN ./mvnw -B -q package -DskipTests \
    && java -Djarmode=tools -jar target/service-health-monitor-*.jar extract --layers --destination extracted \
       --application-filename service-health-monitor.jar

# 3. Runtime: a JRE only, no build tools.
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
# From the least to the most often changed, so most layers stay cached between releases.
# The files belong to root: the service can read them but not change them.
COPY --from=build /build/extracted/dependencies/ ./
COPY --from=build /build/extracted/snapshot-dependencies/ ./
COPY --from=build /build/extracted/application/ ./
# A numeric user that is not root, so Kubernetes can check it (runAsNonRoot).
USER 10001:10001
EXPOSE 8080
# Size the heap from the container's memory limit, not the host's.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
    CMD wget -qO- http://localhost:8080/actuator/health > /dev/null || exit 1
ENTRYPOINT ["java", "-jar", "service-health-monitor.jar"]
