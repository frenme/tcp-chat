FROM maven:3.6.3-jdk-11 AS build
WORKDIR /src
COPY pom.xml .
COPY src src
RUN mvn -B -q package -DskipTests
RUN jlink --add-modules java.base,java.logging,jdk.crypto.ec --strip-debug --no-header-files --no-man-pages --output /opt/jre

FROM debian:10.8-slim
RUN useradd --system --create-home --uid 10001 chat && mkdir /data && chown chat /data
COPY --from=build /opt/jre /opt/jre
COPY --from=build /src/target/chat-1.0.jar /app/chat.jar
USER chat
VOLUME /data
EXPOSE 5000
ENTRYPOINT ["/opt/jre/bin/java", "-cp", "/app/chat.jar", "chat.ChatServer", "5000", "/data/server.key"]
