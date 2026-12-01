# RutaPedidosWeb: Maven (Java 21) -> Apache Tomcat 10.1
# pom.xml genera target/RutaPedidosWeb.war (codigo compilado para Java 17).

FROM maven:3-eclipse-temurin-21 AS build
WORKDIR /app

COPY pom.xml ./
COPY src ./src
RUN mvn -B -ntp -DskipTests clean package

FROM tomcat:10.1-jre21-temurin

# Desplegar la aplicacion en https://<servicio>.onrender.com/
RUN rm -rf /usr/local/tomcat/webapps/*
COPY --from=build /app/target/RutaPedidosWeb.war /usr/local/tomcat/webapps/ROOT.war

# Render define PORT=10000 por defecto; Tomcat debe escucharlo.
ENV PORT=10000
EXPOSE 10000
CMD ["sh", "-c", "sed -i \"s/port=\\\"8080\\\"/port=\\\"${PORT}\\\"/\" /usr/local/tomcat/conf/server.xml && exec catalina.sh run"]
