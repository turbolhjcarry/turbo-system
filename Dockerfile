# syntax=docker/dockerfile:1
# 多阶段构建：Maven 编译打包 -> JRE 精简运行

# ---------- Stage 1: build ----------
FROM maven:3.9-eclipse-temurin-17 AS build

WORKDIR /workspace

# 先只拷贝 pom.xml，利用 Docker 层缓存降低依赖重复下载
COPY pom.xml ./
RUN mvn -B -q -DskipTests dependency:go-offline

COPY src ./src
RUN mvn -B -DskipTests package

# ---------- Stage 2: runtime ----------
FROM eclipse-temurin:17-jre

ARG APP_UID=10001
ARG APP_GID=10001

# 非 root 运行
RUN groupadd --system --gid ${APP_GID} turbo \
    && useradd --system --uid ${APP_UID} --gid turbo --no-create-home --shell /usr/sbin/nologin turbo

WORKDIR /app
COPY --from=build --chown=turbo:turbo /workspace/target/turbo-system.jar /app/turbo-system.jar

ENV SPRING_PROFILES_ACTIVE=prod \
    SERVER_PORT=8080 \
    TZ=UTC \
    JAVA_OPTS="-XX:MaxRAMPercentage=75.0 -XX:+UseG1GC -Dfile.encoding=UTF-8"

USER turbo

EXPOSE 8080

# JAVA_OPTS 需要 shell 展开，因此用 sh -c；exec 保证 java 成为 PID 1 并正确收到 SIGTERM
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/turbo-system.jar"]
