package com.biosynq.backend.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

// Generazione e hash di token casuali: token delle stazioni, chiavi degli utenti e codici inviati via email.
public final class TokenUtil {

    private static final SecureRandom GENERATORE = new SecureRandom();

    // Classe di soli metodi statici: non va istanziata
    private TokenUtil() {
    }

    // Genera un token casuale di 32 caratteri
    public static String generaToken() {
        byte[] byteCasuali = new byte[24];   // 24 byte = 192 bit, che in Base64 diventano 32 caratteri
        GENERATORE.nextBytes(byteCasuali);

        // Variante "Url" senza padding: solo lettere, cifre, - e _
        return Base64.getUrlEncoder().withoutPadding().encodeToString(byteCasuali);
    }

    // Calcola l'hash SHA-256 del token in esadecimale (64 caratteri).
    // Nel database si salva solo questo, mai il token in chiaro.
    public static String hash(String token) {
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            byte[] impronta = sha256.digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(impronta);
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 è sempre presente in Java: questo caso non dovrebbe verificarsi
            throw new IllegalStateException("SHA-256 non disponibile", e);
        }
    }
}
