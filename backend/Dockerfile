# syntax=docker/dockerfile:1
# 백엔드 이미지 (#35). 빌드 컨텍스트는 저장소 루트: docker build -f backend/Dockerfile .
# jar는 아키텍처와 상관없어서 빌드 단계는 실행하는 PC 아키텍처로 돌리고(QEMU 없이 빠르게),
# 최종 단계만 amd64/arm64(Oracle 무료 ARM)로 만듭니다.

FROM --platform=$BUILDPLATFORM eclipse-temurin:25-jdk AS build
WORKDIR /src/backend
COPY backend/gradlew backend/settings.gradle backend/build.gradle ./
COPY backend/gradle ./gradle
RUN chmod +x gradlew && ./gradlew --no-daemon -q dependencies > /dev/null
COPY backend/src ./src
# 테스트는 CI(backend_ci.yml)에서 따로 돌림
RUN ./gradlew --no-daemon -q bootJar -x test \
 && cp "$(ls build/libs/*.jar | grep -v -- '-plain.jar' | head -1)" /app.jar

FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=build /app.jar /app/app.jar
# 코스·RPM 데이터 (raw, scripts는 넣지 않음)
COPY data/courses.json data/rpm.sample.json /app/data/
ENV DATA_DIR=/app/data
# root가 아닌 사용자로 실행
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
