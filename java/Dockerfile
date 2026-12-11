FROM maven:3.9.11-eclipse-temurin-21@sha256:6fdc855a6ed81d288ca7ca37ac6ff5e9308b612485c0801d70b25a858c83d237 AS build

WORKDIR /app
COPY pom.xml .
COPY src ./src
RUN mvn -B -ntp verify

FROM eclipse-temurin:21-jre-jammy@sha256:a1f290685211bdddc1bae17d9de360807e6e2c21db84111d9420416786905e9c
WORKDIR /app
COPY --from=build /app/target/music-recommendations.jar ./music-recommendations.jar
COPY --from=build /app/target/dependency ./lib
ENTRYPOINT ["java", "-cp", "music-recommendations.jar:lib/*", "ru.arbuzova.recommendations.Main"]
