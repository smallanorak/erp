# syntax=docker/dockerfile:1
# 多阶段构建：先在 Maven 镜像里打包，再拷进精简 JRE 镜像，最终镜像约 250MB

FROM maven:3.9-eclipse-temurin-17 AS builder
WORKDIR /build

# 先只拷 POM，让依赖层可缓存，改代码不重新下依赖
COPY pom.xml .
COPY lite-erp-common/pom.xml      lite-erp-common/
COPY lite-erp-framework/pom.xml   lite-erp-framework/
COPY lite-erp-system/pom.xml      lite-erp-system/
COPY lite-erp-masterdata/pom.xml  lite-erp-masterdata/
COPY lite-erp-inventory/pom.xml   lite-erp-inventory/
COPY lite-erp-finance/pom.xml     lite-erp-finance/
COPY lite-erp-purchase/pom.xml    lite-erp-purchase/
COPY lite-erp-sales/pom.xml       lite-erp-sales/
COPY lite-erp-server/pom.xml      lite-erp-server/
RUN mvn -B -q -DskipTests dependency:go-offline

COPY . .
RUN mvn -B -DskipTests clean package

FROM eclipse-temurin:17-jre

ENV TZ=Asia/Shanghai \
    JAVA_OPTS="-Xms256m -Xmx512m -XX:+UseG1GC -Dfile.encoding=UTF-8 -Duser.timezone=Asia/Shanghai"

RUN ln -snf /usr/share/zoneinfo/$TZ /etc/localtime && echo $TZ > /etc/timezone \
    && groupadd -r liteerp && useradd -r -g liteerp liteerp

WORKDIR /app
COPY --from=builder /build/lite-erp-server/target/lite-erp.jar /app/app.jar

RUN mkdir -p /app/logs && chown -R liteerp:liteerp /app
USER liteerp

EXPOSE 8080

# 镜像内无 curl/wget，用 bash 的 /dev/tcp 探活，避免额外装包
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
    CMD bash -c 'exec 3<>/dev/tcp/127.0.0.1/8080' || exit 1

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar --spring.profiles.active=${SPRING_PROFILES_ACTIVE:-prod}"]