package theknife.common.dto;

import java.nio.charset.StandardCharsets;

/** Contenuto scritto dal cliente, senza autore o identificatori di sessione. */
public record DatiRecensione(int stelle, String testo) {
    public static final int MAX_TESTO_BYTES = 1024 * 1024;
    public void valida() {
        if (stelle < 1 || stelle > 5) throw new IllegalArgumentException("Scegli un voto da 1 a 5 stelle.");
        if (testo == null || testo.isBlank()) throw new IllegalArgumentException("Scrivi il testo della recensione.");
        if (testo.indexOf('\0') >= 0 || !StandardCharsets.UTF_8.newEncoder().canEncode(testo)) {
            throw new IllegalArgumentException("Il testo contiene caratteri non validi.");
        }
        if (testo.length() > MAX_TESTO_BYTES || testo.getBytes(StandardCharsets.UTF_8).length > MAX_TESTO_BYTES) {
            throw new IllegalArgumentException("Testo troppo lungo: il limite e 1 MB.");
        }
    }
}
