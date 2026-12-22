package com.biosynq.backend.service;

import com.biosynq.backend.dto.RispostaComandiDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;   // Legge un valore da application.properties.
import org.springframework.core.io.ClassPathResource;        // Un file dentro il programma (cartella src/main/resources).
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Properties;

// Aggiornamento a distanza delle stazioni.
// Il file da distribuire lo prepara lo script firmware/pubblica.mjs, che crea due file in resources/firmware:
//   stazione.bin         il programma per l'ESP32
//   stazione.properties  numero di versione, dimensione, impronta e firma
// Questa classe decide a quali stazioni proporlo e lo consegna. NON può crearne uno falso:
// la firma si fa con una chiave privata che non sta sul server, e la stazione la controlla prima di scaricare.
@Service
public class FirmwareService {

    private static final Logger log = LoggerFactory.getLogger(FirmwareService.class);

    private final String stazioniAbilitate;   // "", "tutte" oppure un elenco di id: "12,15"

    // Contenuto dei due file, letto una volta sola all'avvio. build = 0 → nessun aggiornamento disponibile.
    private byte[] file;
    private int build = 0;
    private String sha256;
    private String firma;

    public FirmwareService(@Value("${firmware.stazioni:}") String stazioniAbilitate) {
        this.stazioniAbilitate = stazioniAbilitate.trim();
        carica();
    }

    // Legge i due file. Se mancano o sono rovinati il server parte lo stesso, semplicemente senza aggiornamenti:
    // un problema qui non deve mai fermare il sito.
    private void carica() {
        ClassPathResource descrizione = new ClassPathResource("firmware/stazione.properties");
        ClassPathResource programma = new ClassPathResource("firmware/stazione.bin");
        if (!descrizione.exists() || !programma.exists()) {
            return;   // non è mai stato pubblicato nessun aggiornamento
        }
        // try con le parentesi: i due file si chiudono da soli alla fine, anche in caso di errore.
        try (InputStream d = descrizione.getInputStream(); InputStream p = programma.getInputStream()) {
            Properties dati = new Properties();
            dati.load(d);
            byte[] letto = p.readAllBytes();
            String impronta = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(letto));
            if (!impronta.equals(dati.getProperty("sha256"))) {
                log.error("Firmware ignorato: il file non corrisponde alla sua impronta");
                return;
            }
            this.file = letto;
            this.sha256 = impronta;
            this.firma = dati.getProperty("firma");
            this.build = Integer.parseInt(dati.getProperty("build"));   // per ultimo: "acceso" solo se il resto è a posto
            log.info("Firmware {} disponibile ({} byte) per le stazioni: {}", build, file.length,
                    stazioniAbilitate.isEmpty() ? "nessuna" : stazioniAbilitate);
        } catch (IOException | NoSuchAlgorithmException | NumberFormatException e) {
            log.error("Firmware ignorato: file non leggibile", e);
        }
    }

    // Aggiunge alla risposta la proposta di aggiornamento, se per questa stazione ce n'è una.
    // versione è quella dichiarata dalla stazione, es. "1.0.0+3": conta il numero dopo il "+".
    public void proponi(Long idStazione, String versione, RispostaComandiDto risposta) {
        int installato = numeroBuild(versione);
        // installato == 0: firmware vecchio, che non sa aggiornarsi da solo → va aggiornato col cavo USB.
        if (installato == 0 || installato >= build || !abilitata(idStazione)) {
            return;
        }
        risposta.setAggBuild(build);
        risposta.setAggByte(file.length);
        risposta.setAggSha256(sha256);
        risposta.setAggFirma(firma);
    }

    // Il file da scaricare; 404 se per questa stazione non c'è niente.
    public byte[] file(Long idStazione) {
        if (build == 0 || !abilitata(idStazione)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "nessun aggiornamento");
        }
        return file;
    }

    // "1.0.0+3" → 3    "1.0.0", null o testo strano → 0
    private int numeroBuild(String versione) {
        if (versione == null || !versione.matches("[0-9.]+\\+[0-9]{1,9}")) {
            return 0;
        }
        return Integer.parseInt(versione.substring(versione.indexOf('+') + 1));
    }

    private boolean abilitata(Long idStazione) {
        if (stazioniAbilitate.equalsIgnoreCase("tutte")) {
            return true;
        }
        for (String id : stazioniAbilitate.split(",")) {
            if (id.trim().equals(String.valueOf(idStazione))) {
                return true;
            }
        }
        return false;
    }
}
