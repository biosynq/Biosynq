# =====================================================================
# BIOSYNQ - Immagine Docker per Render (sito React + backend Spring Boot in UN solo servizio)
# Render legge questo file, costruisce l'immagine e la avvia: sul suo server non serve
# installare né Node né Java, sta tutto qui dentro.
#
# "Multi-stage": tre fasi. Le prime due servono solo a COMPILARE e poi vengono buttate;
# nell'immagine finale resta solo la terza (Java + il file .jar), molto più leggera.
# =====================================================================

# ---------------------------------------------------------------------
# FASE 1 - "frontend": compila il sito React in file statici (HTML, JS, CSS)
# ---------------------------------------------------------------------
# Immagine ufficiale con Node 24 (la stessa versione che usiamo sul PC). "alpine" = Linux minimo, scarica meno.
FROM node:24-alpine AS frontend
# Da qui in poi tutti i comandi lavorano nella cartella /app/frontend dentro il container
WORKDIR /app/frontend
# Copio PRIMA solo i due file delle dipendenze: Docker ricorda ogni passo ("cache"),
# quindi se cambio solo il codice React e non le dipendenze, "npm ci" non viene rifatto.
COPY frontend/package.json frontend/package-lock.json ./
# "npm ci" installa ESATTAMENTE le versioni scritte in package-lock.json (più sicuro di "npm install")
RUN npm ci
# Ora copio il resto del frontend (i sorgenti in src/, public/, index.html, vite.config.js...)
COPY frontend/ ./
# "vite build" produce la cartella dist/ con il sito pronto (file minimizzati)
RUN npm run build

# ---------------------------------------------------------------------
# FASE 2 - "backend": compila Spring Boot in un unico file .jar, CON il sito dentro
# ---------------------------------------------------------------------
# JDK = Java completo di compilatore. Versione 25 come in pom.xml (<java.version>25</java.version>)
FROM eclipse-temurin:25-jdk AS backend
WORKDIR /app/backend
# Come sopra: prima solo ciò che serve a scaricare le dipendenze Maven (wrapper + pom.xml)
COPY backend/mvnw backend/pom.xml ./
COPY backend/.mvn .mvn
# Scarica in anticipo tutte le librerie del pom.xml: passo lento, così resta in cache
# finché non cambia il pom.xml. "-B" = modalità batch (niente colori/domande nel log)
RUN ./mvnw -B dependency:go-offline
# Copio i sorgenti Java
COPY backend/src src
# Il trucco del "server unico": i file del sito compilati nella fase 1 vanno in resources/static.
# Spring Boot serve da solo tutto quello che trova lì (es. GET /index.html, /assets/...).
COPY --from=frontend /app/frontend/dist src/main/resources/static
# Compila e crea il .jar. "-DskipTests" = non esegue i test qui (servirebbero DB e chiavi, che nel build non ci sono)
RUN ./mvnw -B package -DskipTests

# ---------------------------------------------------------------------
# FASE 3 - immagine finale: solo Java per ESEGUIRE (JRE, senza compilatore) + il jar
# ---------------------------------------------------------------------
FROM eclipse-temurin:25-jre
WORKDIR /app
# Prendo dalla fase 2 solo il jar finito (nome da pom.xml: artifactId-version.jar) e lo chiamo app.jar
COPY --from=backend /app/backend/target/backend-0.0.1-SNAPSHOT.jar app.jar
# Documenta la porta su cui ascolta Spring Boot (server.port in application.properties)
EXPOSE 8080
# Comando di avvio. MaxRAMPercentage=75: Java usa al massimo il 75% della RAM del container
# (il piano gratuito di Render ne dà 512 MB; senza limite Java rischia di farsi chiudere per memoria finita).
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
