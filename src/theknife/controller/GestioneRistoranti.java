package theknife.controller;

import java.util.List;
import theknife.data.RistoranteCsv;
import theknife.model.Ristorante;

/**
 * Gestisce i ristoranti tramite lo stesso archivio CSV usato dalla ricerca.
 * @author Bryan Ferrari
 * @author Jacopo Fabbri
 */
public class GestioneRistoranti {
    /** Crea il controller. */
    public GestioneRistoranti() { }

    /**
     * Salva un ristorante, propagando gli errori senza confermare dati non scritti.
     * @param r ristorante da salvare
     */
    public static synchronized void aggiungiRistorante(Ristorante r) {
        RistoranteCsv.aggiungi(r);
    }

    /**
     * @param username gestore
     * @return suoi ristoranti con ID CSV originali
     */
    public static List<Ristorante> getRistorantiProprietario(String username) {
        return RistoranteCsv.leggi().stream()
                .filter(r -> r.getProprietario().equalsIgnoreCase(username)).toList();
    }

    /**
     * @param username gestore
     * @return ID CSV dei suoi ristoranti
     */
    public static List<Integer> getRistorantiIdsProprietario(String username) {
        return getRistorantiProprietario(username).stream().map(Ristorante::getId).toList();
    }
}
