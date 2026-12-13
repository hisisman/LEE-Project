# syntax=docker/dockerfile:1.7
# Tüm modülleri tek aşamada derler (BuildKit bu aşamayı servisler arasında paylaşır),
# ardından MODULE argümanıyla seçilen servisin jar'ını küçük bir JRE imajına kopyalar.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
COPY common common
COPY auth-service auth-service
COPY room-service room-service
COPY reservation-service reservation-service
COPY payment-service payment-service
COPY refund-function refund-function
COPY api-gateway api-gateway
RUN --mount=type=cache,target=/root/.m2,sharing=locked \
    mvn -B -q package -DskipTests -Dmaven.wagon.http.retryHandler.count=3

FROM eclipse-temurin:21-jre-alpine
ARG MODULE
WORKDIR /app
COPY --from=build /src/${MODULE}/target/app.jar app.jar
ENV JAVA_OPTS="-XX:MaxRAMPercentage=60 -XX:+UseSerialGC -Xss512k"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
