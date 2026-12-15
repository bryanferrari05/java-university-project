package theknife.service.api;

import java.util.List;
import theknife.common.dto.FiltriRicerca;
import theknife.common.dto.RistoranteSintesi;

/**
 * Contratto iniziale della ricerca, accessibile anche senza login.
 * Le implementazioni condivise devono supportare chiamate concorrenti.
 */
public interface ServizioRicerca {
    /**
     * Combina i filtri in AND. Gli estremi del prezzo sono inclusivi.
     * I locali senza prezzo noto sono esclusi quando si richiede un filtro prezzo;
     * quelli senza recensioni sono esclusi quando si richiede una media minima.
     * La media usata nel confronto non deve essere arrotondata per la visualizzazione.
     * @param filtri criteri non null; luogo obbligatorio, minimo non superiore al massimo,
     * prezzi non negativi e con al massimo due decimali, media finita fra 1 e 5
     * @return lista non null e non modificabile; vuota quando non ci sono risultati
     * @throws ErroreServizio DATI_NON_VALIDI per criteri errati,
     * SERVIZIO_NON_DISPONIBILE per archivio irraggiungibile
     */
    List<RistoranteSintesi> cerca(FiltriRicerca filtri) throws ErroreServizio;
}
