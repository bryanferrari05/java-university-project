package theknife.network;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import theknife.common.dto.*;
import theknife.service.api.ServizioDettaglio;
import static theknife.network.ProtocolloAutenticazione.*;

/** DETAIL: intestazione, record INFO e record REVIEW. Testi Base64 UTF-8.
 * Ogni record e suddiviso in parti ASCII per rispettare il framing anche con testi lunghi.
 */
public final class ProtocolloDettaglio {
    private static final int PART_SIZE = 6000;
    public static final int MAX_PAYLOAD = 16 * 1024 * 1024;
    private ProtocolloDettaglio() { }

    public static String richiesta(int id) { return "TK1\tDETAIL\t" + id; }
    public static int identificatore(String message) {
        String[] p = message.split("\t", -1);
        if (p.length != 3 || !p[0].equals("TK1") || !p[1].equals("DETAIL")) throw new IllegalArgumentException();
        int id = Integer.parseInt(p[2]);
        if (id <= 0) throw new IllegalArgumentException();
        return id;
    }

    /** Prepara e valida l'intera risposta prima di inviarne l'intestazione. */
    public static List<String> risposta(RistoranteDettaglio d) {
        if (d.recensioni().size() > ServizioDettaglio.MAX_RECENSIONI) throw new IllegalArgumentException();
        List<String> lines = new ArrayList<>();
        lines.add("TK1\tOK\tDETAIL\t" + d.recensioni().size());
        RistoranteSintesi s = d.sintesi();
        String info = String.join("\t", Integer.toString(s.id()), codifica(s.nome()), codifica(s.citta()), codifica(s.nazione()),
                codifica(s.indirizzo()), codifica(s.cucina()), numero(s.prezzoMedioEuro()), s.delivery() ? "1" : "0",
                s.prenotazione() ? "1" : "0", Double.toString(s.mediaRecensioni()), Integer.toString(s.numeroRecensioni()),
                numero(d.latitudine()), numero(d.longitudine()), codifica(d.fasciaPrezzo()), codifica(d.telefono()),
                codifica(d.url()), codifica(d.sitoWeb()), codifica(d.riconoscimento()), codifica(d.greenStar()),
                codifica(d.servizi()), codifica(d.descrizione()));
        int size = aggiungi(lines, "DETAIL_INFO", info);
        for (RecensioneDettaglio r : d.recensioni()) {
            String review = String.join("\t", Integer.toString(r.id()), Integer.toString(r.stelle()),
                    r.autore() == null ? "0" : "1", codifica(r.autore()), codifica(r.testo()), codifica(r.risposta()));
            if ((long) size + review.length() > MAX_PAYLOAD) throw new IllegalArgumentException("Dettaglio troppo ampio");
            size += aggiungi(lines, "REVIEW", review);
        }
        return lines;
    }

    private static int aggiungi(List<String> lines, String type, String payload) {
        if (payload.length() > MAX_PAYLOAD) throw new IllegalArgumentException("Dettaglio troppo ampio");
        int parts = (payload.length() + PART_SIZE - 1) / PART_SIZE;
        lines.add("TK1\t" + type + "\t" + parts);
        for (int i = 0; i < payload.length(); i += PART_SIZE) {
            lines.add("TK1\tDATA\t" + payload.substring(i, Math.min(i + PART_SIZE, payload.length())));
        }
        return payload.length();
    }

    public static RistoranteDettaglio leggi(String header, InputStream input) throws IOException {
        String[] h = header.split("\t", -1);
        if (h.length != 4 || !h[0].equals("TK1") || !h[1].equals("OK") || !h[2].equals("DETAIL")) throw new IllegalArgumentException();
        int count = Integer.parseInt(h[3]);
        if (count < 0 || count > ServizioDettaglio.MAX_RECENSIONI) throw new IllegalArgumentException();
        int[] budget = {MAX_PAYLOAD};
        String[] p = record(input, "DETAIL_INFO", budget).split("\t", -1);
        if (p.length != 21) throw new IllegalArgumentException();
        int id = Integer.parseInt(p[0]);
        int numero = Integer.parseInt(p[10]);
        double media = Double.parseDouble(p[9]);
        if (id <= 0 || numero != count || !Double.isFinite(media) || (count == 0 ? media != 0 : media < 1 || media > 5)) throw new IllegalArgumentException();
        RistoranteSintesi s = new RistoranteSintesi(id, decodifica(p[1]), decodifica(p[2]), decodifica(p[3]),
                decodifica(p[4]), decodifica(p[5]), p[6].isEmpty() ? null : new BigDecimal(p[6]), flag(p[7]), flag(p[8]), media, numero);
        List<RecensioneDettaglio> reviews = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String[] r = record(input, "REVIEW", budget).split("\t", -1);
            if (r.length != 6) throw new IllegalArgumentException();
            int reviewId = Integer.parseInt(r[0]), stars = Integer.parseInt(r[1]);
            boolean author = flag(r[2]);
            if (reviewId <= 0 || stars < 1 || stars > 5 || (!author && !r[3].isEmpty())) throw new IllegalArgumentException();
            reviews.add(new RecensioneDettaglio(reviewId, stars, author ? decodifica(r[3]) : null, decodifica(r[4]), decodifica(r[5])));
        }
        return new RistoranteDettaglio(s, coordinata(p[11], 90), coordinata(p[12], 180), decodifica(p[13]), decodifica(p[14]),
                decodifica(p[15]), decodifica(p[16]), decodifica(p[17]), decodifica(p[18]), decodifica(p[19]), decodifica(p[20]), reviews);
    }

    private static String record(InputStream input, String type, int[] budget) throws IOException {
        String line = ProtocolloCollegamento.leggi(input);
        if (line == null) throw new IllegalArgumentException();
        String[] p = line.split("\t", -1);
        if (p.length != 3 || !p[0].equals("TK1") || !p[1].equals(type)) throw new IllegalArgumentException();
        int count = Integer.parseInt(p[2]);
        if (count < 1 || count > (MAX_PAYLOAD + PART_SIZE - 1) / PART_SIZE) throw new IllegalArgumentException();
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < count; i++) {
            line = ProtocolloCollegamento.leggi(input);
            if (line == null || !line.startsWith("TK1\tDATA\t")) throw new IllegalArgumentException();
            String part = line.substring(9);
            if (part.isEmpty() || part.length() > PART_SIZE || !part.chars().allMatch(c -> c < 128)) throw new IllegalArgumentException();
            budget[0] -= part.length();
            if (budget[0] < 0) throw new IllegalArgumentException();
            text.append(part);
        }
        return text.toString();
    }
    private static String numero(Object n) { return n == null ? "" : n.toString(); }
    private static boolean flag(String s) {
        if (!s.equals("0") && !s.equals("1")) throw new IllegalArgumentException();
        return s.equals("1");
    }
    private static Double coordinata(String s, int limite) {
        if (s.isEmpty()) return null;
        double value = Double.parseDouble(s);
        if (!Double.isFinite(value) || Math.abs(value) > limite) throw new IllegalArgumentException();
        return value;
    }
}
