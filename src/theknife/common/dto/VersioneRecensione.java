package theknife.common.dto;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Impronta del contenuto per rilevare modifiche concorrenti; non riguarda le password. */
public final class VersioneRecensione {
    private VersioneRecensione() { }
    public static String calcola(int stelle, String testo) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest((stelle + "\n" + testo).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException("SHA-256 non disponibile", e); }
    }
    public static void valida(String versione) {
        if (versione == null || !versione.matches("[0-9a-f]{64}")) throw new IllegalArgumentException("Versione della recensione non valida. Aggiorna l'elenco.");
    }
}
