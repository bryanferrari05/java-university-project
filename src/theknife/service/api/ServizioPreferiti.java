package theknife.service.api;

import java.util.List;
import theknife.common.dto.ProfiloUtente;
import theknife.common.dto.RistoranteSintesi;

/** Preferiti personali: il profilo e fornito dalla sessione del server, mai dal client. */
public interface ServizioPreferiti {
    int MAX_RISULTATI = 100_000;
    /** @return locali salvati dal cliente autenticato, ordinati per nome e ID */
    List<RistoranteSintesi> elenca(ProfiloUtente cliente) throws ErroreServizio;
    /** @return true se inserito, false se gia presente; operazione idempotente */
    boolean aggiungi(ProfiloUtente cliente, int idRistorante) throws ErroreServizio;
    /** @return true se rimosso, false se gia assente; operazione idempotente */
    boolean rimuovi(ProfiloUtente cliente, int idRistorante) throws ErroreServizio;
}
