package theknife.service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** Hash per gli account JDBC; i vecchi SHA-256 sono verificati soltanto per compatibilita. */
final class PasswordUtenti {
    private static final String PREFIX = "pbkdf2-sha256";
    private static final int ITERATIONS = 600_000;
    private static final SecureRandom RANDOM = new SecureRandom();
    private PasswordUtenti() { }

    static String crea(String password) {
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        byte[] key = deriva(password, salt, ITERATIONS);
        try {
            return PREFIX + "$" + ITERATIONS + "$" + Base64.getEncoder().encodeToString(salt)
                    + "$" + Base64.getEncoder().encodeToString(key);
        } finally { Arrays.fill(key, (byte) 0); }
    }

    static boolean verifica(String password, String stored) {
        if (password == null || stored == null) return false;
        byte[] actual = null;
        try {
            if (stored.matches("[0-9a-fA-F]{64}")) {
                actual = MessageDigest.getInstance("SHA-256").digest(password.getBytes(StandardCharsets.UTF_8));
                return MessageDigest.isEqual(actual, HexFormat.of().parseHex(stored));
            }
            String[] fields = stored.split("\\$", -1);
            if (fields.length != 4 || !fields[0].equals(PREFIX)) return false;
            int iterations = Integer.parseInt(fields[1]);
            // Limite sul formato salvato per evitare costi arbitrari dovuti a dati corrotti.
            if (iterations < ITERATIONS || iterations > 2_000_000) return false;
            byte[] salt = Base64.getDecoder().decode(fields[2]), expected = Base64.getDecoder().decode(fields[3]);
            if (salt.length != 16 || expected.length != 32) return false;
            actual = deriva(password, salt, iterations);
            return MessageDigest.isEqual(actual, expected);
        } catch (IllegalArgumentException e) {
            return false;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Algoritmo password non disponibile", e);
        } finally { if (actual != null) Arrays.fill(actual, (byte) 0); }
    }

    private static byte[] deriva(String password, byte[] salt, int iterations) {
        char[] chars = password.toCharArray();
        PBEKeySpec spec = new PBEKeySpec(chars, salt, iterations, 256);
        Arrays.fill(chars, '\0');
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Algoritmo password non disponibile", e);
        } finally { spec.clearPassword(); }
    }
}
