FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
COPY src src
RUN mvn -B clean package

FROM tomcat:10.1-jdk21-temurin
ENV ROUTEMIND_CLOUD=true
COPY --from=build /build/target/routemindai-backend.war /usr/local/tomcat/webapps/ROOT.war
RUN mkdir -p /opt/routemind && cd /opt/routemind && jar xf /usr/local/tomcat/webapps/ROOT.war WEB-INF/classes WEB-INF/lib
CMD ["sh", "-ec", "sed -i 's/port=\"8080\"/port=\"'${PORT:-8080}'\"/' conf/server.xml && exec catalina.sh run"]
