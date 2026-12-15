package theknife.network;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import theknife.common.dto.ProfiloUtente;

/** Messaggi TK1: campi separati da TAB, testi codificati Base64 UTF-8 (non cifrati). */
public final class ProtocolloAutenticazione {
    private ProtocolloAutenticazione() { }
    public static String codifica(String text) {
        return Base64.getEncoder().encodeToString((text == null ? "" : text).getBytes(StandardCharsets.UTF_8));
    }
    public static String decodifica(String text) {
        byte[] bytes = Base64.getDecoder().decode(text);
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString();
        } catch (java.nio.charset.CharacterCodingException e) {
            throw new IllegalArgumentException("Testo UTF-8 non valido");
        }
    }
    public static String login(String username, String password) {
        return "TK1\tLOGIN\t" + codifica(username) + "\t" + codifica(password);
    }
    public static String profilo(String operation, ProfiloUtente user) {
        return String.join("\t", "TK1", "OK", operation, Integer.toString(user.id()),
                codifica(user.username()), codifica(user.nome()), codifica(user.cognome()),
                user.ruolo().name(), codifica(user.domicilio()));
    }
    public static ProfiloUtente leggiProfilo(String response, String operation) {
        String[] parts = response.split("\t", -1);
        if (parts.length != 9 || !parts[0].equals("TK1") || !parts[1].equals("OK") || !parts[2].equals(operation)) {
            throw new IllegalArgumentException("Risposta profilo non valida");
        }
        return new ProfiloUtente(Integer.parseInt(parts[3]), decodifica(parts[4]), decodifica(parts[5]),
                decodifica(parts[6]), ProfiloUtente.Ruolo.valueOf(parts[7]), decodifica(parts[8]));
    }
    public static String errore(String code, String message) {
        return "TK1\tERROR\t" + code + "\t" + codifica(message);
    }
}
