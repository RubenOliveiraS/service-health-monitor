# syntax=docker/dockerfile:1

# 1. The status page (TypeScript → static files).
FROM node:22-alpine AS web
WORKDIR /web
COPY web/package.json web/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY web/ ./
RUN npm run build -- --outDir dist

# 2. The service. Dependencies first, in their own layer, so a code change
#    does not download them again.
FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /build
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN ./mvnw -B -q dependency:go-offline
COPY src/ src/
COPY --from=web /web/dist/ src/main/resources/static/
RUN ./mvnw -B -q package -DskipTests \
    && java -Djarmode=tools -jar target/service-health-monitor-*.jar extract --layers --destination extracted \
       --application-filename service-health-monitor.jar

# 3. Runtime: a JRE only, no build tools, not root.
FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S monitor && adduser -S -G monitor monitor
WORKDIR /app
# From the least to the most often changed, so most layers stay cached between releases.
COPY --from=build /build/extracted/dependencies/ ./
COPY --from=build /build/extracted/snapshot-dependencies/ ./
COPY --from=build /build/extracted/application/ ./
USER monitor
EXPOSE 8080
# Size the heap from the container's memory limit, not the host's.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
    CMD wget -qO- http://localhost:8080/actuator/health > /dev/null || exit 1
ENTRYPOINT ["java", "-jar", "service-health-monitor.jar"]
