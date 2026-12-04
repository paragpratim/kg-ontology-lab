FROM eclipse-temurin:25-jre-jammy
WORKDIR /app
COPY target/java-codegraph-*.jar app.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
