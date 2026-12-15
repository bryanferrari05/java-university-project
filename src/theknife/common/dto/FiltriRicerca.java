package theknife.common.dto;

import java.math.BigDecimal;

/**
 * Criteri condivisi fra chiamante e servizio di ricerca.
 * Il servizio valida i dati anche quando arrivano da un client di rete.
 * @param luogo localita obbligatoria e non vuota
 * @param nome parte del nome; null o vuoto per qualsiasi nome
 * @param cucina parte della cucina; null o vuoto per qualsiasi cucina
 * @param prezzoMinimoEuro minimo incluso, non negativo; null per nessun minimo
 * @param prezzoMassimoEuro massimo incluso, non negativo; null per nessun massimo
 * @param richiedeDelivery true per richiederlo, false per non filtrare il servizio
 * @param richiedePrenotazione true per richiederla, false per non filtrare il servizio
 * @param mediaMinima voto medio minimo fra 1 e 5, anche decimale; null per nessun filtro
 */
public record FiltriRicerca(String luogo, String nome, String cucina,
        BigDecimal prezzoMinimoEuro, BigDecimal prezzoMassimoEuro,
        boolean richiedeDelivery, boolean richiedePrenotazione, Double mediaMinima) { }
