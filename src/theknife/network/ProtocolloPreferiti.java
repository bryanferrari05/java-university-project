package theknife.network;

import java.util.List;
import theknife.common.dto.RistoranteSintesi;

/** Preferiti TK1: l'identita del cliente non fa parte delle richieste. */
public final class ProtocolloPreferiti {
    private ProtocolloPreferiti() { }
    public static final String ELENCO = "FAVORITES", AGGIUNGI = "FAVORITE_ADD", RIMUOVI = "FAVORITE_REMOVE";

    public static String richiesta(String operation, int id) {
        validaOperazione(operation);
        if (id <= 0) throw new IllegalArgumentException();
        return "TK1\t" + operation + "\t" + id;
    }
    public static int identificatore(String message, String operation) {
        validaOperazione(operation);
        String[] p = message.split("\t", -1);
        if (p.length != 3 || !p[0].equals("TK1") || !p[1].equals(operation)) throw new IllegalArgumentException();
        int id = Integer.parseInt(p[2]);
        if (id <= 0) throw new IllegalArgumentException();
        return id;
    }
    public static String risposta(String operation, boolean modificato) {
        validaOperazione(operation);
        return "TK1\tOK\t" + operation + "\t" + (modificato ? "1" : "0");
    }
    public static boolean modificato(String response, String operation) {
        validaOperazione(operation);
        String[] p = response.split("\t", -1);
        if (p.length != 4 || !p[0].equals("TK1") || !p[1].equals("OK") || !p[2].equals(operation)
                || (!p[3].equals("0") && !p[3].equals("1"))) throw new IllegalArgumentException();
        return p[3].equals("1");
    }
    public static List<String> elenco(List<RistoranteSintesi> results) { return ProtocolloRicerca.risposta(results, ELENCO); }
    private static void validaOperazione(String operation) {
        if (!AGGIUNGI.equals(operation) && !RIMUOVI.equals(operation)) throw new IllegalArgumentException();
    }
}
