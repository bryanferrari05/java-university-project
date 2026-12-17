package theknife.service.api;

import java.util.List;
import theknife.common.dto.*;

/** Scritture personali del cliente identificato dalla sessione del server. */
public interface ServizioRecensioni {
    int MAX_RISULTATI = 100_000;
    List<RecensionePersonale> mie(ProfiloUtente cliente) throws ErroreServizio;
    int inserisci(ProfiloUtente cliente, int idRistorante, DatiRecensione dati) throws ErroreServizio;
    void modifica(ProfiloUtente cliente, int idRecensione, String versione, DatiRecensione dati) throws ErroreServizio;
    void elimina(ProfiloUtente cliente, int idRecensione, String versione) throws ErroreServizio;
}
