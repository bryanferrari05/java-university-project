package theknife.service.api;

import theknife.common.dto.ProfiloUtente;

/**
 * Contratto iniziale del login, implementabile con dati di prova o JDBC.
 * Non conserva l'utente corrente: le sessioni appartengono al server.
 * Le implementazioni condivise devono supportare chiamate concorrenti.
 */
public interface ServizioAutenticazione {
    /**
     * Verifica le credenziali senza modificare o normalizzare la password.
     * @param username username non vuoto
     * @param password password non vuota
     * @return profilo autenticato non null, senza password/hash
     * @throws ErroreServizio DATI_NON_VALIDI per input mancanti,
     * CREDENZIALI_NON_VALIDE per username sconosciuto o password errata,
     * SERVIZIO_NON_DISPONIBILE per archivio irraggiungibile
     */
    ProfiloUtente login(String username, String password) throws ErroreServizio;
}
