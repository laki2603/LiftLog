FROM maven:3.9.11-eclipse-temurin-25 AS build
WORKDIR /src
COPY pom.xml .
COPY core-domain ./core-domain
COPY backend ./backend
RUN mvn -B -pl backend -am -DskipTests package
FROM eclipse-temurin:25-jre
WORKDIR /app
RUN groupadd -r liftlog && useradd -r -g liftlog liftlog
COPY --from=build /src/backend/target/backend-1.0.0.jar /app/app.jar
USER liftlog
EXPOSE 8080
ENTRYPOINT ["java","-XX:MaxRAMPercentage=65.0","-jar","/app/app.jar"]
