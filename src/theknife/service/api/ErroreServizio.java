package theknife.service.api;

/**
 * Errore applicativo del servizio, indipendente da SQL e dal trasporto di rete.
 * Il messaggio destinato al client non deve contenere query, password o dettagli interni.
 */
public class ErroreServizio extends Exception {
    private static final long serialVersionUID = 1L;
    private final Codice codice;

    /** Esiti negativi condivisi fra servizi reali, servizi fittizi e futuro server. */
    public enum Codice {
        DATI_NON_VALIDI, CREDENZIALI_NON_VALIDE, NON_AUTENTICATO,
        ACCESSO_NEGATO, NON_TROVATO, CONFLITTO, SERVIZIO_NON_DISPONIBILE, ERRORE_INTERNO
    }

    /**
     * @param codice categoria dell'errore
     * @param messaggio descrizione applicativa comprensibile
     */
    public ErroreServizio(Codice codice, String messaggio) {
        super(messaggio);
        this.codice = java.util.Objects.requireNonNull(codice);
    }

    /** @return categoria dell'errore, senza dipendenze dal database */
    public Codice getCodice() { return codice; }
}
