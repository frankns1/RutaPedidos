# RutaPedidosWeb - Render / Apache Tomcat 10.1 / Java 21
# El pom.xml compila con --release 17 y genera RutaPedidosWeb.war.
# No copiar rutapedidos.properties: contiene datos privados y se sustituye
# por variables de entorno RUTAPEDIDOS_* definidas en Render.

FROM maven:3-eclipse-temurin-21 AS build
WORKDIR /app

COPY pom.xml ./
COPY src/main/java ./src/main/java/
COPY src/main/webapp ./src/main/webapp/

# AppConfig exige que exista este recurso, aunque sus valores se obtengan
# de variables de entorno. Nunca incluir credenciales dentro de la imagen.
RUN mkdir -p src/main/resources \
    && touch src/main/resources/rutapedidos.properties \
    && mvn -B -ntp -DskipTests clean package \
    && test -s target/RutaPedidosWeb.war

FROM tomcat:10.1-jre21-temurin

# Ajustar memoria para pruebas con el plan gratis de 512 MB de Render.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60.0 -XX:+UseSerialGC"
ENV PORT=10000

# Desactivar el puerto de apagado de Tomcat (8005): no es HTTP y puede
# provocar la advertencia 'Invalid shutdown command [HEAD / HTTP/1.1]'.
RUN sed -i -E 's/<Server port="[0-9]+"/<Server port="-1"/' "$CATALINA_HOME/conf/server.xml" \
    && grep -q '<Server port="-1"' "$CATALINA_HOME/conf/server.xml" \
    && rm -rf "$CATALINA_HOME/webapps/"*

# ROOT.war permite abrir https://nombre.onrender.com/ sin ruta adicional.
COPY --from=build /app/target/RutaPedidosWeb.war "$CATALINA_HOME/webapps/ROOT.war"

EXPOSE 10000

# El conector HTTP debe escuchar en el PORT proporcionado por Render.
# Solo el conector cambia de puerto; el puerto de apagado sigue desactivado.
CMD ["sh", "-c", "sed -i \"s/port=\\\"8080\\\"/port=\\\"${PORT:-10000}\\\"/\" \"$CATALINA_HOME/conf/server.xml\" && grep -q \"port=\\\"${PORT:-10000}\\\"\" \"$CATALINA_HOME/conf/server.xml\" && exec catalina.sh run"]
