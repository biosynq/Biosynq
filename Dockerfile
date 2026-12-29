# Immagine Docker di BIOSYNQ per Render: sito React e backend Spring Boot in un solo servizio.
# Le prime due fasi servono a compilare, nell'immagine finale resta solo la terza (Java e il file .jar).

# ----- Fase 1: sito React -----
FROM node:24-alpine AS frontend
WORKDIR /app/frontend
# Prima solo i file delle dipendenze: se non cambiano, Docker riusa la cache e non rifà "npm ci"
COPY frontend/package.json frontend/package-lock.json ./
# "npm ci" installa esattamente le versioni scritte in package-lock.json
RUN npm ci
COPY frontend/ ./
# Crea la cartella dist/ con il sito compilato
RUN npm run build

# ----- Fase 2: backend, con il sito al suo interno -----
# La versione di Java deve essere la stessa del pom.xml
FROM eclipse-temurin:25-jdk AS backend
WORKDIR /app/backend
# Anche qui prima le dipendenze, per sfruttare la cache
COPY backend/mvnw backend/pom.xml ./
COPY backend/.mvn .mvn
RUN ./mvnw -B dependency:go-offline
COPY backend/src src
# Spring Boot serve da solo i file che trova in resources/static
COPY --from=frontend /app/frontend/dist src/main/resources/static
# I test sono esclusi perché richiedono il database e le chiavi, assenti durante la build
RUN ./mvnw -B package -DskipTests

# ----- Fase 3: immagine finale, con Java per la sola esecuzione -----
FROM eclipse-temurin:25-jre
WORKDIR /app
# Il nome del jar dipende da artifactId e version del pom.xml
COPY --from=backend /app/backend/target/backend-0.0.1-SNAPSHOT.jar app.jar
# Porta predefinita (su Render vale quella della variabile PORT)
EXPOSE 8080
# Limita la memoria di Java al 75% di quella disponibile: il piano gratuito di Render ha 512 MB
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
