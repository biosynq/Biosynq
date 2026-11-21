package com.biosynq.backend.util;

import java.nio.charset.StandardCharsets;        // Indica come trasformare il testo in byte (UTF-8).
import java.security.MessageDigest;              // La classe di Java che calcola gli hash (SHA-256 e altri).
import java.security.NoSuchAlgorithmException;   // Errore lanciato se l'algoritmo richiesto non esiste.
import java.security.SecureRandom;               // Generatore di numeri casuali "crittografici": impossibili da prevedere.
import java.util.Base64;                         // Converte byte in testo leggibile (lettere, cifre, - e _).
import java.util.HexFormat;                      // Converte byte in testo esadecimale (0-9, a-f).

// Strumenti per i token delle stazioni ESP32.
// Il token è la "password" che il server consegna alla stazione alla registrazione:
// poi la stazione lo rimanda in ogni heartbeat e invio dati per dimostrare chi è.
// "final" = nessuno può estendere questa classe; contiene solo metodi static, non serve crearne oggetti.
public final class TokenUtil {

    // Un solo generatore per tutta l'applicazione: crearlo è lento, usarlo è veloce.
    private static final SecureRandom GENERATORE = new SecureRandom();

    // Costruttore privato: impedisce di scrivere "new TokenUtil()", che non avrebbe senso.
    private TokenUtil() {
    }

    // Genera un token nuovo di 32 caratteri casuali, es. "q3Xf9_aB-0LmZt7Kp2WcR8sYvN4hJ6eD".
    public static String generaToken() {
        byte[] byteCasuali = new byte[24];   // 24 byte casuali = 192 bit: indovinarli è impossibile.
        GENERATORE.nextBytes(byteCasuali);   // Riempie l'array con byte casuali.

        // Base64 trasforma ogni 3 byte in 4 caratteri: 24 byte → 32 caratteri.
        // "Url" = usa - e _ invece di + e / ; "withoutPadding" = niente "=" finali.
        // Così il token contiene solo caratteri sicuri dentro un JSON.
        return Base64.getUrlEncoder().withoutPadding().encodeToString(byteCasuali);
    }

    // Calcola l'hash SHA-256 del token: è l'"impronta" che salviamo nel database (colonna token_hash).
    // Stesso token → sempre stessa impronta; dall'impronta però NON si può risalire al token.
    // Risultato: 64 caratteri esadecimali, es. "3f9a1c0b...".
    public static String hash(String token) {
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");               // Prepara il calcolatore SHA-256.
            byte[] impronta = sha256.digest(token.getBytes(StandardCharsets.UTF_8));  // Testo → byte → 32 byte di impronta.
            return HexFormat.of().formatHex(impronta);                                // 32 byte → 64 caratteri esadecimali.
        } catch (NoSuchAlgorithmException e) {
            // Non succede mai: ogni Java è obbligato ad avere SHA-256.
            // Ma Java ci obbliga a gestire l'errore, quindi lo trasformiamo in un errore "di sistema".
            throw new IllegalStateException("SHA-256 non disponibile", e);
        }
    }
}
