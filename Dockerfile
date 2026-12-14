# ---------- Etapa 1: build ----------
# Usamos la imagen oficial de Maven: ya trae Maven instalado, así no hay que
# descargar la distribución desde repo.maven.apache.org en cada build.
FROM maven:3.10.0-eclipse-temurin-21 AS build
WORKDIR /app

# Copiamos primero el pom para aprovechar la caché de capas
COPY pom.xml .

# Descargamos dependencias con reintentos (red del build puede ser inestable)
# y con caché persistente de ~/.m2 entre builds.
RUN --mount=type=cache,target=/root/.m2 \
    for i in 1 2 3 4 5; do \
        mvn -B dependency:go-offline && exit 0; \
        echo "Fallo la descarga de dependencias (intento $i/5), reintentando..."; \
        sleep 5; \
    done; \
    echo "No se pudieron descargar las dependencias" >&2; exit 1

# Ahora el código fuente y el empaquetado
COPY src src
RUN --mount=type=cache,target=/root/.m2 mvn -B clean package -DskipTests

# ---------- Etapa 2: runtime ----------
FROM eclipse-temurin:21-jre
WORKDIR /app

# Usuario sin privilegios
RUN useradd --system --uid 1001 spring
COPY --from=build /app/target/*.jar app.jar
USER spring

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
