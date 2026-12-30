package com.biosynq.backend.service;

import com.biosynq.backend.dto.RispostaComandiDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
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
// I file in resources/firmware sono generati dallo script firmware/pubblica.mjs:
//   stazione.bin         il programma per l'ESP32
//   stazione.properties  numero di build, hash e firma
// Questa classe decide a quali stazioni proporre l'aggiornamento e lo consegna. La firma si crea con una chiave
// privata che non si trova sul server, e viene verificata dalla stazione prima del download.
@Service
public class FirmwareService {

    private static final Logger log = LoggerFactory.getLogger(FirmwareService.class);

    private final String stazioniAbilitate;   // "" (nessuna), "tutte" oppure un elenco di id, es. "12,15"

    // Contenuto dei due file, letto una sola volta all'avvio. build = 0: nessun aggiornamento disponibile
    private byte[] file;
    private int build = 0;
    private String sha256;
    private String firma;

    public FirmwareService(@Value("${firmware.stazioni:}") String stazioniAbilitate) {
        this.stazioniAbilitate = stazioniAbilitate.trim();
        carica();
    }

    // Carica i due file. Se mancano o non sono validi il server si avvia comunque, senza aggiornamenti da proporre.
    private void carica() {
        ClassPathResource descrizione = new ClassPathResource("firmware/stazione.properties");
        ClassPathResource programma = new ClassPathResource("firmware/stazione.bin");
        if (!descrizione.exists() || !programma.exists()) {
            return;   // nessun aggiornamento pubblicato
        }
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
            this.build = Integer.parseInt(dati.getProperty("build"));   // impostato per ultimo: attiva l'aggiornamento solo se il resto è valido
            log.info("Firmware {} disponibile ({} byte) per le stazioni: {}", build, file.length,
                    stazioniAbilitate.isEmpty() ? "nessuna" : stazioniAbilitate);
        } catch (IOException | NoSuchAlgorithmException | NumberFormatException e) {
            log.error("Firmware ignorato: file non leggibile", e);
        }
    }

    // Aggiunge alla risposta i dati dell'aggiornamento, se disponibile per questa stazione.
    // La versione dichiarata è del tipo "1.0.0+3": conta il numero di build dopo il "+".
    public void proponi(Long idStazione, String versione, RispostaComandiDto risposta) {
        int installato = numeroBuild(versione);
        // Build 0: firmware senza aggiornamento a distanza, da aggiornare via USB
        if (installato == 0 || installato >= build || !abilitata(idStazione)) {
            return;
        }
        risposta.setAggBuild(build);
        risposta.setAggByte(file.length);
        risposta.setAggSha256(sha256);
        risposta.setAggFirma(firma);
    }

    // Restituisce il file da scaricare, 404 se non c'è un aggiornamento per questa stazione.
    public byte[] file(Long idStazione) {
        if (build == 0 || !abilitata(idStazione)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "nessun aggiornamento");
        }
        return file;
    }

    // Estrae il numero di build: "1.0.0+3" → 3, 0 se manca o il formato non è valido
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
