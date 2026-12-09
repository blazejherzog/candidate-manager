FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace
COPY . .
RUN --mount=type=cache,target=/root/.m2 \
    ./mvnw -B -q -DskipTests package \
    && cp cm-app/target/cm-app-*.jar /workspace/application.jar

FROM eclipse-temurin:21-jre
RUN groupadd --system candidate-manager \
    && useradd --system --gid candidate-manager --no-create-home --shell /usr/sbin/nologin candidate-manager
WORKDIR /opt/candidate-manager
COPY --from=build /workspace/application.jar application.jar
USER candidate-manager
EXPOSE 8080
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
HEALTHCHECK --interval=15s --timeout=5s --start-period=180s --retries=3 \
    CMD curl --fail --silent --output /dev/null http://127.0.0.1:8080/actuator/health/readiness || exit 1
ENTRYPOINT ["java", "-jar", "/opt/candidate-manager/application.jar"]
