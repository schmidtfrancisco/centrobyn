# syntax=docker/dockerfile:1

# Versión de Java: tiene que coincidir con <java.version> del pom.xml.
# Declarada antes del primer FROM para poder usarla en todas las etapas.
ARG JAVA_VERSION=25

# =====================================================================
# Etapa 1: BUILD — compila con Maven + JDK y extrae las capas del jar
# =====================================================================
FROM maven:3.9-eclipse-temurin-${JAVA_VERSION} AS build
WORKDIR /workspace

# 1) Primero SOLO el pom: las dependencias cambian poco, así que esta
#    capa queda cacheada mientras no toques el pom.xml.
COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q dependency:go-offline

# 2) Después el código fuente: esto cambia seguido, va al final.
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q package -DskipTests \
 && cp target/*.jar application.jar

# 3) Partimos el fat jar en capas (dependencias / loader / snapshots / tu código)
RUN java -Djarmode=tools -jar application.jar extract --layers --destination extracted

# =====================================================================
# Etapa 2: RUNTIME — solo JRE + las capas, sin Maven ni JDK ni código fuente
# =====================================================================
FROM eclipse-temurin:${JAVA_VERSION}-jre AS runtime
WORKDIR /app

# Usuario de sistema sin privilegios, sin shell de login ni home
RUN groupadd --system spring \
 && useradd --system --gid spring --no-create-home --shell /usr/sbin/nologin spring

# Capas ordenadas de la que MENOS cambia a la que MÁS cambia
COPY --from=build /workspace/extracted/dependencies/          ./
COPY --from=build /workspace/extracted/spring-boot-loader/    ./
COPY --from=build /workspace/extracted/snapshot-dependencies/ ./
COPY --from=build /workspace/extracted/application/           ./

USER spring

# JAVA_TOOL_OPTIONS la lee la JVM sola; se puede pisar desde docker-compose
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75.0 -XX:+ExitOnOutOfMemoryError"

EXPOSE 8080

# Forma exec (JSON): java es el PID 1 y recibe el SIGTERM de `docker stop`
ENTRYPOINT ["java", "-jar", "application.jar"]
