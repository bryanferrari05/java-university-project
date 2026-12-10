package theknife.controller;

import theknife.model.Recensione;
import theknife.utils.CsvUtils;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Gestisce recensioni e risposte nell'archivio CSV, aggiornando la memoria solo dopo il salvataggio.
 * @author Bryan Ferrari
 * @author Jacopo Fabbri
 */
public class GestioneRecensioni {
    private static final Path CSV_PATH = Path.of("data/recensioni.csv");
    private static final List<Recensione> RECENSIONI = carica();

    /** Crea il controller. */
    public GestioneRecensioni() { }

    /**
     * Non ? previsto un limite di recensioni per ristorante.
     * @param ristoranteId identificatore del locale
     * @return false
     */
    public static boolean ristoranteHaRaggiuntoLimite(int ristoranteId) { return false; }

    /**
     * Aggiunge una recensione con voto 1..5 e testo non vuoto.
     * @param ristoranteId ID CSV del locale
     * @param ristoranteNome nome del locale
     * @param ristoranteCitta localit?
     * @param username autore
     * @param stelle voto
     * @param testo recensione
     * @throws IllegalArgumentException se i dati non sono validi
     * @throws UncheckedIOException se il salvataggio fallisce
     */
    public static synchronized void aggiungiRecensione(int ristoranteId, String ristoranteNome,
            String ristoranteCitta, String username, int stelle, String testo) {
        if (ristoranteId <= 0 || username == null || username.isBlank()
                || stelle < 1 || stelle > 5 || testo == null || testo.isBlank()) {
            throw new IllegalArgumentException("Recensione non valida: occorrono autore, ristorante, testo e voto da 1 a 5");
        }
        Recensione r = new Recensione(ristoranteId, ristoranteNome, ristoranteCitta, username, stelle, testo.trim());
        List<Recensione> next = new ArrayList<>(RECENSIONI);
        next.add(r);
        salva(next);
        RECENSIONI.add(r);
    }

    /**
     * @param ristoranteId ID del locale
     * @return sue recensioni
     */
    public static synchronized List<Recensione> getRecensioniRistorante(int ristoranteId) {
        return RECENSIONI.stream().filter(r -> r.getRistoranteId() == ristoranteId).toList();
    }

    /**
     * @param username autore
     * @return sue recensioni
     */
    public static synchronized List<Recensione> getRecensioniUtente(String username) {
        return RECENSIONI.stream().filter(r -> r.getAutoreUsername().equalsIgnoreCase(username)).toList();
    }

    /**
     * @param ristorantiIds ID dei locali
     * @return recensioni dei locali indicati
     */
    public static synchronized List<Recensione> getRecensioniRistoranti(List<Integer> ristorantiIds) {
        if (ristorantiIds == null) return List.of();
        return RECENSIONI.stream().filter(r -> ristorantiIds.contains(r.getRistoranteId())).toList();
    }

    /**
     * Risponde alla precisa recensione selezionata, senza confondere autore e locale duplicati.
     * @param recensione recensione corrente
     * @param gestore username del proprietario del locale
     * @param risposta testo della risposta
     * @return true se salvata; false se assente, gi? risposta o non autorizzata
     * @throws UncheckedIOException se il salvataggio fallisce
     */
    public static synchronized boolean rispondiRistoratore(Recensione recensione, String gestore, String risposta) {
        if (!RECENSIONI.contains(recensione) || risposta == null || risposta.isBlank()
                || (recensione.getRispostaRistoratore() != null && !recensione.getRispostaRistoratore().isBlank())) return false;
        boolean owner = GestioneRistoranti.getRistorantiIdsProprietario(gestore).contains(recensione.getRistoranteId());
        if (!owner) return false;
        Recensione updated = copia(recensione, recensione.getStelle(), recensione.getTesto());
        updated.setRispostaRistoratore(risposta.trim());
        salvaSostituzione(recensione, updated);
        recensione.setRispostaRistoratore(risposta.trim());
        return true;
    }

    /**
     * @param recensione recensione da eliminare
     * @param username autore autenticato
     * @return true se eliminata
     * @throws UncheckedIOException se il salvataggio fallisce
     */
    public static synchronized boolean rimuoviRecensione(Recensione recensione, String username) {
        if (recensione == null || username == null || !RECENSIONI.contains(recensione)
                || !recensione.getAutoreUsername().equalsIgnoreCase(username)) return false;
        List<Recensione> next = new ArrayList<>(RECENSIONI);
        next.remove(recensione);
        salva(next);
        RECENSIONI.remove(recensione);
        return true;
    }

    /**
     * Modifica la recensione dell'autore anche dopo una risposta del gestore.
     * @param recensione recensione da aggiornare
     * @param username autore autenticato
     * @param stelle nuovo voto 1..5
     * @param testo nuovo testo
     * @return true se aggiornata
     * @throws UncheckedIOException se il salvataggio fallisce
     */
    public static synchronized boolean aggiornaRecensione(Recensione recensione, String username, int stelle, String testo) {
        if (recensione == null || username == null || !RECENSIONI.contains(recensione)
                || !recensione.getAutoreUsername().equalsIgnoreCase(username)
                || stelle < 1 || stelle > 5 || testo == null || testo.isBlank()) return false;
        salvaSostituzione(recensione, copia(recensione, stelle, testo.trim()));
        recensione.setStelle(stelle);
        recensione.setTesto(testo.trim());
        return true;
    }

    /**
     * @param ristoranteId ID del locale
     * @return media non arrotondata per confronti corretti nei filtri, 0 se non recensito
     */
    public static synchronized double getMediaRistorante(int ristoranteId) {
        return RECENSIONI.stream().filter(r -> r.getRistoranteId() == ristoranteId)
                .mapToInt(Recensione::getStelle).average().orElse(0.0);
    }

    /**
     * @param ristoranteId ID del locale
     * @return numero di recensioni
     */
    public static synchronized int getConteggioRistorante(int ristoranteId) {
        return (int) RECENSIONI.stream().filter(r -> r.getRistoranteId() == ristoranteId).count();
    }

    private static Recensione copia(Recensione r, int stelle, String testo) {
        Recensione copy = new Recensione(r.getRistoranteId(), r.getRistoranteNome(), r.getRistoranteCitta(),
                r.getAutoreUsername(), stelle, testo);
        copy.setRispostaRistoratore(r.getRispostaRistoratore());
        return copy;
    }

    private static void salvaSostituzione(Recensione original, Recensione updated) {
        List<Recensione> next = new ArrayList<>(RECENSIONI);
        next.set(next.indexOf(original), updated);
        salva(next);
    }

    private static List<Recensione> carica() {
        try {
            List<Recensione> result = new ArrayList<>();
            List<String[]> rows = CsvUtils.readAll(CSV_PATH);
            for (int i = 1; i < rows.size(); i++) {
                String[] c = rows.get(i);
                if (c.length < 6) continue;
                Recensione r = new Recensione(Integer.parseInt(c[0].trim()), c[1], c[2], c[3],
                        Integer.parseInt(c[4].trim()), c[5]);
                if (c.length > 6 && !c[6].isBlank()) r.setRispostaRistoratore(c[6]);
                result.add(r);
            }
            return result;
        } catch (IOException e) {
            throw new UncheckedIOException("Impossibile leggere le recensioni", e);
        }
    }

    private static void salva(List<Recensione> reviews) {
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[] {"ristoranteId", "ristoranteNome", "ristoranteCitta", "username",
                "stelle", "testo", "rispostaRistoratore"});
        for (Recensione r : reviews) {
            rows.add(new String[] {Integer.toString(r.getRistoranteId()), r.getRistoranteNome(),
                r.getRistoranteCitta(), r.getAutoreUsername(), Integer.toString(r.getStelle()),
                r.getTesto(), r.getRispostaRistoratore()});
        }
        try {
            CsvUtils.writeAll(CSV_PATH, rows);
        } catch (IOException e) {
            throw new UncheckedIOException("Impossibile salvare le recensioni", e);
        }
    }
}
