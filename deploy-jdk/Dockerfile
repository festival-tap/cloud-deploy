FROM eclipse-temurin:24-jre-alpine

WORKDIR /app
COPY deploy-jdk-*.jar /app/deploy-jdk.jar
COPY modules/ /app/modules/

ENV APP_PORT=8080
EXPOSE 8080

CMD ["sh", "-c", "java -Xmx256m --module-path /app/deploy-jdk.jar:/app/modules --module com.festivaltap.deploy.jdk/com.festivaltap.deploy.jdk.impl.factory.AuthJdkAppStarter ${APP_PORT}"]
