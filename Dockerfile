# Dockerfile
FROM eclipse-temurin:23-jdk-alpine AS build
WORKDIR /app

# Install Maven directly (simpler approach)
RUN apk add --no-cache maven

# Copy pom.xml
COPY pom.xml .

# Download dependencies
RUN mvn dependency:go-offline -B

# Copy source code
COPY src ./src

# Build the application
RUN mvn clean package -DskipTests

# Production stage
FROM eclipse-temurin:25-jre-alpine
WORKDIR /app

# Copy the built JAR from build stage
COPY --from=build /app/target/starcreator-webservice-*.jar app.jar

# Run as an unprivileged user; reports are written under /app/target
RUN addgroup -S app && adduser -S app -G app && mkdir target && chown app:app target
USER app

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "-Dspring.profiles.active=${SPRING_PROFILE:prod}", "app.jar"]