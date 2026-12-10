package theknife.gui.components.search;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.math.BigDecimal;
import theknife.controller.GestioneRecensioni;
import theknife.data.RistoranteCsv;
import theknife.model.Ristorante;

/**
 * Accesso ai ristoranti CSV per i pannelli di consultazione.
 * @author Bryan Ferrari
 * @author Jacopo Fabbri
 */
public class RistoranteRepository {
    /** Crea il repository. */
    public RistoranteRepository() { }

    /** @return ristoranti con identificatori CSV originali */
    public static List<Ristorante> getRistoranti() { return RistoranteCsv.leggi(); }

    /**
     * Cerca con filtri combinabili, usando prezzi in euro e voti delle recensioni.
     * I locali senza prezzo noto non soddisfano un filtro numerico sul prezzo.
     * @param citta località obbligatoria
     * @param nome nome facoltativo
     * @param cucina cucina facoltativa
     * @param minimo prezzo minimo incluso, oppure null
     * @param massimo prezzo massimo incluso, oppure null
     * @param delivery richiede delivery
     * @param prenotazione richiede prenotazione
     * @param stelleMinime media minima delle recensioni, oppure null
     * @return ristoranti corrispondenti
     */
    public static List<Ristorante> cerca(String citta, String nome, String cucina,
            BigDecimal minimo, BigDecimal massimo, boolean delivery, boolean prenotazione,
            Integer stelleMinime) {
        if (citta == null || citta.isBlank()) throw new IllegalArgumentException("Inserisci la città");
        if ((minimo != null && minimo.signum() < 0) || (massimo != null && massimo.signum() < 0)
                || (minimo != null && massimo != null && minimo.compareTo(massimo) > 0)) {
            throw new IllegalArgumentException("Intervallo di prezzo non valido");
        }
        String city = normalizeCity(citta);
        if (city.isBlank()) throw new IllegalArgumentException("Inserisci una città valida");
        List<Ristorante> result = new ArrayList<>();
        for (Ristorante r : getRistoranti()) {
            if (!normalizeCity(r.getCitta()).contains(city)) continue;
            if (nome != null && !nome.isBlank()
                    && !r.getNome().toLowerCase(Locale.ROOT).contains(nome.trim().toLowerCase(Locale.ROOT))) continue;
            if (cucina != null && !cucina.isBlank()
                    && !r.getTipoCucina().toLowerCase(Locale.ROOT).contains(cucina.trim().toLowerCase(Locale.ROOT))) continue;
            if (delivery && !r.isDelivery() || prenotazione && !r.isPrenotazione()) continue;
            BigDecimal price = r.getPrezzoMedioEuro();
            if ((minimo != null || massimo != null) && price == null) continue;
            if (minimo != null && price.compareTo(minimo) < 0) continue;
            if (massimo != null && price.compareTo(massimo) > 0) continue;
            if (stelleMinime != null && (GestioneRecensioni.getConteggioRistorante(r.getId()) == 0
                    || GestioneRecensioni.getMediaRistorante(r.getId()) < stelleMinime)) continue;
            result.add(r);
        }
        return result;
    }

    /**
     * Restituisce i ristoranti della localit? richiesta.
     * @param residenza localit?
     * @param limit numero massimo di risultati
     * @return ristoranti trovati
     */
    public static List<Ristorante> getRistorantiByCityLimit(String residenza, int limit) {
        List<Ristorante> result = new ArrayList<>();
        if (residenza == null || residenza.isBlank() || limit <= 0) return result;
        String city = normalizeCity(residenza);
        if (city.isBlank()) return result;
        for (Ristorante r : getRistoranti()) {
            if (normalizeCity(r.getCitta()).contains(city)) {
                result.add(r);
                if (result.size() >= limit) break;
            }
        }
        return result;
    }

    /**
     * Usa l'ID del record: nomi/localit? duplicati non devono confondere le recensioni.
     * @param target ristorante letto dal CSV
     * @return ID originale, oppure -1 se non salvato
     */
    public static int getIdByRistorante(Ristorante target) {
        return target == null || target.getId() <= 0 ? -1 : target.getId();
    }

    private static String normalizeCity(String text) {
        return text == null ? "" : text.trim().toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]", " ").replaceAll("\\s+", " ").trim();
    }
}
