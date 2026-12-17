package theknife.service.api;

import theknife.common.dto.DatiRegistrazione;

/** Creazione di un account senza autenticare o cambiare l'identita della connessione. */
public interface ServizioRegistrazione {
    /**
     * @param dati dati personali, ruolo applicativo e password non normalizzata
     * @return ID positivo assegnato dal database
     * @throws ErroreServizio per dati invalidi, username duplicato o indisponibilita
     */
    int registra(DatiRegistrazione dati) throws ErroreServizio;
}
