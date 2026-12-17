package theknife.network;

import java.time.LocalDate;
import theknife.common.dto.DatiRegistrazione;
import theknife.common.dto.ProfiloUtente;
import static theknife.network.ProtocolloAutenticazione.*;

/** REGISTER e una richiesta e risposta singola TK1; testi Base64 UTF-8. */
public final class ProtocolloRegistrazione {
    private ProtocolloRegistrazione() { }

    public static String richiesta(DatiRegistrazione d) {
        return String.join("\t", "TK1", "REGISTER", codifica(d.nome()), codifica(d.cognome()),
                codifica(d.domicilio()), codifica(d.username()), codifica(d.password()),
                d.dataNascita() == null ? "" : d.dataNascita().toString(), d.ruolo() == null ? "" : d.ruolo().name());
    }

    public static DatiRegistrazione dati(String request) {
        String[] p = request.split("\t", -1);
        if (p.length != 9 || !p[0].equals("TK1") || !p[1].equals("REGISTER")) throw new IllegalArgumentException();
        try {
            return new DatiRegistrazione(decodifica(p[2]), decodifica(p[3]), decodifica(p[4]), decodifica(p[5]),
                    decodifica(p[6]), p[7].isEmpty() ? null : LocalDate.parse(p[7]), ProfiloUtente.Ruolo.valueOf(p[8]));
        } catch (java.time.DateTimeException e) { throw new IllegalArgumentException("Data non valida"); }
    }

    public static String risposta(int id) {
        if (id <= 0) throw new IllegalArgumentException();
        return "TK1\tOK\tREGISTER\t" + id;
    }

    public static int identificatore(String response) {
        String[] p = response.split("\t", -1);
        if (p.length != 4 || !p[0].equals("TK1") || !p[1].equals("OK") || !p[2].equals("REGISTER")) throw new IllegalArgumentException();
        int id = Integer.parseInt(p[3]);
        if (id <= 0) throw new IllegalArgumentException();
        return id;
    }
}
