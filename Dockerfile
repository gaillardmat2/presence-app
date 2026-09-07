# Image de production. La compilation Maven a lieu ici, pendant la construction
# de l'image : c'est ce qui permet a un hebergeur (Render, Railway, Fly...) de
# construire l'application sans qu'aucun outil Java soit installe en local.

# --- etape 1 : compilation -------------------------------------------------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build

# Les dependances d'abord : cette couche est mise en cache tant que le pom
# ne change pas, les constructions suivantes sont donc bien plus rapides.
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src

# La documentation part avec l'application : le pom recopie docs/ dans
# static/docs a la compilation, et l'application la sert sur /docs/....
# L'oublier ici ne casserait rien — Maven ignore en silence un repertoire de
# ressources absent — et la production se retrouverait avec un lien
# « Documentation » qui ne mene nulle part. C'est pourquoi cette ligne existe.
COPY docs ./docs

RUN mvn -B -q clean package -DskipTests

# --- etape 2 : execution ---------------------------------------------------
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

# On n'execute pas l'application en root.
RUN addgroup -S presences && adduser -S presences -G presences
USER presences

COPY --from=build /build/target/presences-*.jar app.jar

ENV SPRING_PROFILES_ACTIVE=prod
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75"

EXPOSE 8080

# La plupart des hebergeurs imposent leur port via la variable PORT.
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -Dserver.port=${PORT:-8080} -jar app.jar"]
