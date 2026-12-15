package theknife.network;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** Protocollo iniziale di collegamento: una riga UTF-8 per messaggio, massimo 8192 byte. */
public final class ProtocolloCollegamento {
    public static final int PORTA = 5050;
    public static final int MAX_BYTES = 8192;
    private ProtocolloCollegamento() { }

    /**
     * Legge fino a LF, accettando anche CRLF. Un EOF a meta messaggio e un errore.
     * @param input stream del socket
     * @return messaggio o null se il peer chiude senza inviare altri dati
     * @throws IOException per messaggi incompleti, troppo lunghi o errori di rete
     */
    public static String leggi(InputStream input) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int value;
        while ((value = input.read()) != -1) {
            if (value == '\n') {
                String line = bytes.toString(StandardCharsets.UTF_8);
                return line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
            }
            if (bytes.size() >= MAX_BYTES) throw new IOException("Messaggio troppo lungo");
            bytes.write(value);
        }
        if (bytes.size() != 0) throw new EOFException("Messaggio incompleto");
        return null;
    }

    /**
     * Scrive un messaggio e il delimitatore LF, senza consentire righe aggiuntive.
     * @param output stream del socket
     * @param message messaggio
     * @throws IOException per errore di rete
     * @throws IllegalArgumentException se il messaggio non rispetta il formato
     */
    public static void scrivi(OutputStream output, String message) throws IOException {
        if (message == null || message.contains("\n") || message.contains("\r")
                || message.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw new IllegalArgumentException("Messaggio non valido");
        }
        output.write((message + "\n").getBytes(StandardCharsets.UTF_8));
        output.flush();
    }
}
