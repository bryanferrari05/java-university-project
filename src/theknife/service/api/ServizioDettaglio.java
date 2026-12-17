package theknife.service.api;

import theknife.common.dto.RistoranteDettaglio;

/** Consultazione di sola lettura per ospiti e utenti autenticati. */
public interface ServizioDettaglio {
    int MAX_RECENSIONI = 100_000;

    /** Il server ricava mostraAutori dalla propria sessione, mai dalla richiesta del client. */
    RistoranteDettaglio dettaglio(int id, boolean mostraAutori) throws ErroreServizio;
}
