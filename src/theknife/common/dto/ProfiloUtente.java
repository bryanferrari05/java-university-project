package theknife.common.dto;

/**
 * Profilo restituito dopo il login, senza password o hash.
 * L'ID identifica l'utente nell'archivio del servizio, non una sessione di rete.
 * @param id identificatore positivo
 * @param username username registrato
 * @param nome nome
 * @param cognome cognome
 * @param ruolo cliente oppure ristoratore
 * @param domicilio localita di domicilio
 */
public record ProfiloUtente(int id, String username, String nome, String cognome,
                            Ruolo ruolo, String domicilio) {
    /** Ruoli autenticati; un ospite non ha un profilo autenticato. */
    public enum Ruolo { CLIENTE, RISTORATORE }
}
