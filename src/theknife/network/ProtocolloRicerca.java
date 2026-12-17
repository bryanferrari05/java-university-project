package theknife.network;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import theknife.common.dto.FiltriRicerca;
import theknife.common.dto.RistoranteSintesi;
import static theknife.network.ProtocolloAutenticazione.*;

/** SEARCH usa una riga di intestazione con conteggio, seguita dalle righe dei risultati. */
public final class ProtocolloRicerca {
    public static final int MAX_RESULTS = 100_000;
    private ProtocolloRicerca() { }
    private static String decimal(BigDecimal value) { return value == null ? "" : value.toPlainString(); }
    private static BigDecimal decimal(String value) { return value.isEmpty() ? null : new BigDecimal(value); }
    private static boolean flag(String value) {
        if (!value.equals("0") && !value.equals("1")) throw new IllegalArgumentException();
        return value.equals("1");
    }
    public static String richiesta(FiltriRicerca f) {
        return String.join("\t", "TK1", "SEARCH", codifica(f.luogo()), codifica(f.nome()), codifica(f.cucina()),
                decimal(f.prezzoMinimoEuro()), decimal(f.prezzoMassimoEuro()), f.richiedeDelivery() ? "1" : "0",
                f.richiedePrenotazione() ? "1" : "0", f.mediaMinima() == null ? "" : f.mediaMinima().toString());
    }
    public static FiltriRicerca filtri(String request) {
        String[] p = request.split("\t", -1);
        if (p.length != 10 || !p[0].equals("TK1") || !p[1].equals("SEARCH")) throw new IllegalArgumentException();
        return new FiltriRicerca(decodifica(p[2]), decodifica(p[3]), decodifica(p[4]), decimal(p[5]), decimal(p[6]),
                flag(p[7]), flag(p[8]), p[9].isEmpty() ? null : Double.valueOf(p[9]));
    }
    public static List<String> risposta(List<RistoranteSintesi> results) {
        return risposta(results, "SEARCH");
    }
    /** SEARCH e FAVORITES condividono il formato dei singoli ristoranti. */
    public static List<String> risposta(List<RistoranteSintesi> results, String operation) {
        validaOperazione(operation);
        if (results.size() > MAX_RESULTS) throw new IllegalArgumentException("Troppi risultati");
        List<String> lines = new ArrayList<>();
        lines.add("TK1\tOK\t" + operation + "\t" + results.size());
        for (RistoranteSintesi r : results) {
            String line = String.join("\t", "TK1", "RISTORANTE", Integer.toString(r.id()), codifica(r.nome()),
                    codifica(r.citta()), codifica(r.nazione()), codifica(r.indirizzo()), codifica(r.cucina()), decimal(r.prezzoMedioEuro()),
                    r.delivery() ? "1" : "0", r.prenotazione() ? "1" : "0", Double.toString(r.mediaRecensioni()), Integer.toString(r.numeroRecensioni()));
            if (line.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > ProtocolloCollegamento.MAX_BYTES) {
                throw new IllegalArgumentException("Risultato troppo lungo");
            }
            lines.add(line);
        }
        return lines;
    }
    public static int conteggio(String header) {
        return conteggio(header, "SEARCH");
    }
    public static int conteggio(String header, String operation) {
        validaOperazione(operation);
        String[] p = header.split("\t", -1);
        if (p.length != 4 || !p[0].equals("TK1") || !p[1].equals("OK") || !p[2].equals(operation)) throw new IllegalArgumentException();
        int count = Integer.parseInt(p[3]);
        if (count < 0 || count > MAX_RESULTS) throw new IllegalArgumentException();
        return count;
    }
    private static void validaOperazione(String operation) {
        if (!"SEARCH".equals(operation) && !ProtocolloPreferiti.ELENCO.equals(operation)) throw new IllegalArgumentException();
    }
    public static RistoranteSintesi ristorante(String line) {
        if (line == null) throw new IllegalArgumentException();
        String[] p = line.split("\t", -1);
        if (p.length != 13 || !p[0].equals("TK1") || !p[1].equals("RISTORANTE")) throw new IllegalArgumentException();
        return new RistoranteSintesi(Integer.parseInt(p[2]), decodifica(p[3]), decodifica(p[4]), decodifica(p[5]),
                decodifica(p[6]), decodifica(p[7]), decimal(p[8]), flag(p[9]), flag(p[10]), Double.parseDouble(p[11]), Integer.parseInt(p[12]));
    }
}
