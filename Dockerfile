# 多阶段构建：构建层留 Maven 和源码，运行层只留 JRE + jar
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src

# 先只拷 pom 并预热依赖：pom 不变时这一层能命中缓存
COPY pom.xml .
RUN mvn -B -ntp dependency:go-offline

COPY src ./src
# 测试已经在 CI 的 build job 里跑过，这里只出 jar，避免重复跑
RUN mvn -B -ntp package -DskipTests

FROM eclipse-temurin:21-jre AS runtime
WORKDIR /app

# 非 root 运行：容器逃逸时少一半杀伤力
RUN useradd --create-home --uid 10001 appuser
COPY --from=build /src/target/calculator-*.jar app.jar
USER appuser

ENV PORT=8080
EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
