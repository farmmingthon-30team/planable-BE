# syntax=docker/dockerfile:1

# ---- 빌드 단계 ----
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app

# 1) 래퍼와 빌드 스크립트만 먼저 복사해서 의존성을 받는다(소스가 바뀌어도 이 레이어는 재사용).
COPY gradlew ./
COPY gradle/wrapper/ gradle/wrapper/
COPY build.gradle.kts settings.gradle.kts ./
RUN chmod +x gradlew && ./gradlew dependencies --no-daemon > /dev/null

# 2) 소스를 복사하고 실행 jar 를 만든다.
#    build 가 아니라 bootJar: 테스트는 MySQL 이 필요해서 이미지 빌드 중에는 돌리지 않는다.
COPY src/ src/
RUN ./gradlew bootJar --no-daemon \
 && cp "$(ls build/libs/*.jar | grep -v -- '-plain\.jar$')" /app/app.jar

# ---- 실행 단계 ----
FROM eclipse-temurin:21-jre
WORKDIR /app

RUN groupadd --system app && useradd --system --gid app --no-create-home app
COPY --from=build --chown=app:app /app/app.jar /app/app.jar
USER app

ENV SPRING_PROFILES_ACTIVE=prod \
    JAVA_OPTS="-Xms512m -Xmx1g"

EXPOSE 8080
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
