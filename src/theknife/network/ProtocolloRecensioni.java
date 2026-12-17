package theknife.network;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import theknife.common.dto.*;
import theknife.service.api.ServizioRecensioni;
import static theknife.network.ProtocolloAutenticazione.*;

/** Scritture e lista personale TK1 con testi suddivisi in parti, senza troncamenti. */
public final class ProtocolloRecensioni {
    public static final String AGGIUNGI = "REVIEW_ADD", MODIFICA = "REVIEW_EDIT", ELIMINA = "REVIEW_DELETE", MIE = "MY_REVIEWS";
    private static final String DATA = "TK1\tREVIEW_DATA\t";
    private static final int PART_SIZE = 6000;
    private static final int MAX_UPLOAD = ((DatiRecensione.MAX_TESTO_BYTES + 2) / 3) * 4;
    public static final int MAX_ELENCO = 16 * 1024 * 1024;
    private ProtocolloRecensioni() { }

    /** Metadati della scrittura; l'autore non e un campo del protocollo. */
    public record Scrittura(String operazione, int id, String versione, DatiRecensione dati) { }

    public static boolean eScrittura(String message) {
        return message.equals("TK1\t" + AGGIUNGI) || message.startsWith("TK1\t" + AGGIUNGI + "\t")
                || message.equals("TK1\t" + MODIFICA) || message.startsWith("TK1\t" + MODIFICA + "\t");
    }

    public static List<String> scrittura(String operation, int id, String versione, DatiRecensione dati) {
        if (!AGGIUNGI.equals(operation) && !MODIFICA.equals(operation)) throw new IllegalArgumentException();
        String text = codifica(dati.testo());
        if (text.length() > MAX_UPLOAD) throw new IllegalArgumentException("Testo troppo lungo");
        List<String> lines = new ArrayList<>();
        int parts = parti(text);
        lines.add("TK1\t" + operation + "\t" + id + "\t" + dati.stelle()
                + (MODIFICA.equals(operation) ? "\t" + versione : "") + "\t" + parts);
        aggiungiParti(lines, text);
        return lines;
    }

    /** Un framing malformato chiude la connessione; un dato applicativo invalido viene invece risposto dal servizio. */
    public static Scrittura leggiScrittura(String header, InputStream input) throws IOException {
        try {
            String[] p = header.split("\t", -1);
            if (p.length < 2 || !p[0].equals("TK1")) throw new IllegalArgumentException();
            boolean edit = MODIFICA.equals(p[1]);
            if ((!edit && !AGGIUNGI.equals(p[1])) || p.length != (edit ? 6 : 5)) throw new IllegalArgumentException();
            int id = Integer.parseInt(p[2]), stelle = Integer.parseInt(p[3]), count = Integer.parseInt(p[p.length - 1]);
            String text = decodifica(leggiParti(input, count, new int[] {MAX_UPLOAD}));
            return new Scrittura(p[1], id, edit ? p[4] : null, new DatiRecensione(stelle, text));
        } catch (IllegalArgumentException e) { throw new IOException("Richiesta recensione malformata"); }
    }

    public static String eliminazione(int id, String versione) { return "TK1\t" + ELIMINA + "\t" + id + "\t" + versione; }
    public static String[] datiEliminazione(String message) {
        String[] p = message.split("\t", -1);
        if (p.length != 4 || !p[0].equals("TK1") || !p[1].equals(ELIMINA)) throw new IllegalArgumentException();
        return p;
    }
    public static String creato(int id) { if (id <= 0) throw new IllegalArgumentException(); return "TK1\tOK\t" + AGGIUNGI + "\t" + id; }
    public static int idCreato(String message) {
        String[] p = message.split("\t", -1);
        if (p.length != 4 || !p[0].equals("TK1") || !p[1].equals("OK") || !p[2].equals(AGGIUNGI)) throw new IllegalArgumentException();
        int id = Integer.parseInt(p[3]); if (id <= 0) throw new IllegalArgumentException(); return id;
    }
    public static String conferma(String operation) {
        if (!MODIFICA.equals(operation) && !ELIMINA.equals(operation)) throw new IllegalArgumentException();
        return "TK1\tOK\t" + operation;
    }

    public static List<String> elenco(List<RecensionePersonale> rows) {
        if (rows.size() > ServizioRecensioni.MAX_RISULTATI) throw new IllegalArgumentException();
        List<String> lines = new ArrayList<>(); lines.add("TK1\tOK\t" + MIE + "\t" + rows.size());
        int size = 0;
        for (var r : rows) {
            String text = String.join("\t", Integer.toString(r.id()), Integer.toString(r.idRistorante()), codifica(r.ristorante()),
                    codifica(r.citta()), Integer.toString(r.stelle()), codifica(r.testo()), codifica(r.risposta()), r.versione());
            if ((long) size + text.length() > MAX_ELENCO) throw new IllegalArgumentException("Elenco troppo ampio");
            size += text.length();
            lines.add("TK1\tMY_REVIEW\t" + parti(text)); aggiungiParti(lines, text);
        }
        return lines;
    }
    public static List<RecensionePersonale> leggiElenco(String header, InputStream input) throws IOException {
        String[] h = header.split("\t", -1);
        if (h.length != 4 || !h[0].equals("TK1") || !h[1].equals("OK") || !h[2].equals(MIE)) throw new IllegalArgumentException();
        int count = Integer.parseInt(h[3]);
        if (count < 0 || count > ServizioRecensioni.MAX_RISULTATI) throw new IllegalArgumentException();
        int[] budget = {MAX_ELENCO}; List<RecensionePersonale> rows = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String line = ProtocolloCollegamento.leggi(input);
            if (line == null) throw new IllegalArgumentException();
            String[] p = line.split("\t", -1);
            if (p.length != 3 || !p[0].equals("TK1") || !p[1].equals("MY_REVIEW")) throw new IllegalArgumentException();
            String[] r = leggiParti(input, Integer.parseInt(p[2]), budget).split("\t", -1);
            if (r.length != 8) throw new IllegalArgumentException();
            int id = Integer.parseInt(r[0]), restaurant = Integer.parseInt(r[1]), stars = Integer.parseInt(r[4]);
            VersioneRecensione.valida(r[7]);
            if (id <= 0 || restaurant <= 0 || stars < 1 || stars > 5) throw new IllegalArgumentException();
            String text = decodifica(r[5]);
            if (!VersioneRecensione.calcola(stars, text).equals(r[7])) throw new IllegalArgumentException();
            rows.add(new RecensionePersonale(id, restaurant, decodifica(r[2]), decodifica(r[3]), stars, text, decodifica(r[6]), r[7]));
        }
        return List.copyOf(rows);
    }

    private static int parti(String text) { return Math.max(1, (text.length() + PART_SIZE - 1) / PART_SIZE); }
    private static void aggiungiParti(List<String> lines, String text) {
        for (int i = 0; i < parti(text); i++) lines.add(DATA + text.substring(i * PART_SIZE, Math.min((i + 1) * PART_SIZE, text.length())));
    }
    private static String leggiParti(InputStream input, int count, int[] budget) throws IOException {
        if (count < 1 || count > (budget[0] + PART_SIZE - 1) / PART_SIZE) throw new IllegalArgumentException();
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < count; i++) {
            String line = ProtocolloCollegamento.leggi(input);
            if (line == null || !line.startsWith(DATA)) throw new IllegalArgumentException();
            String part = line.substring(DATA.length());
            if (part.length() > PART_SIZE || !part.chars().allMatch(c -> c < 128)) throw new IllegalArgumentException();
            budget[0] -= part.length(); if (budget[0] < 0) throw new IllegalArgumentException(); text.append(part);
        }
        return text.toString();
    }
}
