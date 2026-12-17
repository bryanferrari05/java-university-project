package theknife.common.dto;

import java.math.BigDecimal;

/**
 * Dati di un risultato della ricerca, indipendenti da Swing, CSV e JDBC.
 * Il dettaglio completo e le recensioni sono disponibili in RistoranteDettaglio.
 * @param id identificatore positivo del ristorante, non indice nella lista dei risultati
 * @param nome nome del locale
 * @param citta citta
 * @param nazione nazione, stringa vuota se non disponibile
 * @param indirizzo indirizzo
 * @param cucina cucina
 * @param prezzoMedioEuro importo medio noto, oppure null; nessuna conversione da fasce simboliche
 * @param delivery disponibilita delivery
 * @param prenotazione disponibilita prenotazione
 * @param mediaRecensioni media non arrotondata, 0 quando il conteggio e zero
 * @param numeroRecensioni conteggio non negativo
 */
public record RistoranteSintesi(int id, String nome, String citta, String nazione,
        String indirizzo, String cucina, BigDecimal prezzoMedioEuro,
        boolean delivery, boolean prenotazione, double mediaRecensioni, int numeroRecensioni) { }
