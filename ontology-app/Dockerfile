FROM gcr.io/distroless/java25-debian13:nonroot
WORKDIR /app
COPY target/java-codegraph-*.jar app.jar
EXPOSE 8080
CMD ["app.jar"]
