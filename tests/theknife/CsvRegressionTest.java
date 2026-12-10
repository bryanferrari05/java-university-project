package theknife;

import java.awt.Component;
import java.awt.Container;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import theknife.controller.GestioneRecensioni;
import theknife.controller.GestioneRistoranti;
import theknife.gui.components.SectionPanels;
import theknife.gui.components.restaurants.MyRestaurantsPanelFactory;
import theknife.gui.components.reviews.ReviewComponents;
import theknife.gui.components.search.RistoranteRepository;
import theknife.model.Recensione;
import theknife.model.Ristorante;
import theknife.utils.CsvUtils;

/** Prove ripetibili su CSV temporanei, senza modificare i dati di sviluppo. */
public final class CsvRegressionTest {
    private static int checks;
    private static final String HEADER = "Name,Address,Location,Price,Cuisine,Longitude,Latitude,"
            + "PhoneNumber,Url,WebsiteUrl,Award,GreenStar,FacilitiesAndServices,Description";

    public static void main(String[] args) throws Exception {
        switch (args[0]) {
            case "exercise" -> exercise();
            case "reload" -> reload();
            case "dataset" -> dataset(Integer.parseInt(args[1]), Integer.parseInt(args[2]));
            default -> throw new IllegalArgumentException("Modalità sconosciuta");
        }
        System.out.println(args[0] + ": " + checks + " verifiche superate");
    }

    private static void exercise() throws Exception {
        Files.createDirectories(Path.of("data"));
        Files.writeString(Path.of("data/utenti.csv"),
                "nome,cognome,username,password,ruolo,residenza,preferiti\n"
                + "Mario,Rossi,gestore,hash,ristoratore,Como,1-2\n"
                + "Anna,Verdi,cliente,hash,cliente,Como,2\n", StandardCharsets.UTF_8);
        Files.writeString(Path.of("data/ristoranti.csv"), HEADER + "\n"
                + "Identico,Via Uno,\"Como, Italia\",€€,Italiana,9,45,,,,3 Stars,,\"Delivery, Reservation\",Descrizione,1\n"
                + "Identico,Via Due,\"Como, Italia\",35 EUR,Italiana,9.1,45.1,,,,,,\"Delivery, Reservation\",Descrizione,1\n"
                + "Senza voti,Via Tre,\"Como, Italia\",$$,Italiana,9,45,,,,3 Stars,,,Descrizione\n"
                + "Altro,Via Quattro,Milano,50 EUR,Italiana,9,45,,,,,,,Descrizione\n"
                + "riga,incompleta\n"
                + "Café,Via Sei,Como,52.50 EUR,Italiana,9,45,,,,,,,Descrizione\n", StandardCharsets.UTF_8);
        Files.writeString(Path.of("data/recensioni.csv"),
                "ristoranteId,ristoranteNome,ristoranteCitta,username,stelle,testo,rispostaRistoratore\n"
                + "1,Identico,Como,cliente,1,Uno,\n1,Identico,Como,altro,3,Tre,\n"
                + "2,Identico,Como,cliente,4,Quattro,\n2,Identico,Como,cliente,5,Cinque,\n",
                StandardCharsets.UTF_8);

        List<Ristorante> original = RistoranteRepository.getRistoranti();
        check(original.size() == 5, "Salta record incompleto");
        check(original.get(4).getId() == 6, "Non rinumera gli ID dopo un record incompleto");
        check(RistoranteRepository.getIdByRistorante(original.get(1)) == 2, "Distingue nomi e città duplicati");
        check(original.get(0).getNazione().equals("Italia"), "Deriva la nazione legacy");
        check(original.get(0).getPrezzoMedioEuro() == null, "Non inventa prezzi per €€");
        check(original.get(2).getPrezzoMedioEuro() == null, "Non converte dollari in euro");
        check(original.get(1).getPrezzoMedioEuro().compareTo(new BigDecimal("35")) == 0, "Legge importo EUR");
        check(original.get(0).getPrezzoDescrizione().contains("non disponibile"), "Distingue fascia e importo");
        check(GestioneRecensioni.getMediaRistorante(1) == 2.0, "Media dei voti utenti");
        check(ids(search(null, null, 4)).equals(List.of(2)), "Filtra sulle recensioni, non sulle stelle Michelin");
        check(!ids(search(null, null, 1)).contains(3), "Esclude locali senza voti da filtro media");
        check(ids(search(new BigDecimal("20"), new BigDecimal("50"), null)).equals(List.of(2)), "Intervallo in euro");
        check(ids(search(new BigDecimal("35"), new BigDecimal("35"), null)).equals(List.of(2)), "Estremi inclusi");
        check(RistoranteRepository.cerca("Como", "Identico", "Italiana", new BigDecimal("30"),
                new BigDecimal("40"), true, true, 4).size() == 1, "Filtri combinati");
        expectInvalid(() -> RistoranteRepository.cerca("", "", "", null, null, false, false, null));
        expectInvalid(() -> search(new BigDecimal("50"), new BigDecimal("20"), null));

        List<String[]> oldRows = CsvUtils.readAll(Path.of("data/ristoranti.csv"));
        Ristorante nuovo = new Ristorante("Caffè, \"Nuovo\"", "Como", "Italia", "Via Nuova, 10", "Italiana",
                new BigDecimal("42.50"), 45.81, 9.08, true, false, "gestore");
        GestioneRistoranti.aggiungiRistorante(nuovo);
        check(nuovo.getId() == 7, "Nuovo ID conserva tutte le righe precedenti");
        List<String[]> savedRows = CsvUtils.readAll(Path.of("data/ristoranti.csv"));
        for (int i = 1; i < oldRows.size(); i++) {
            check(java.util.Arrays.equals(oldRows.get(i), savedRows.get(i)), "Record legacy preservato " + i);
        }
        check(savedRows.get(0).length == 17, "Intestazione estesa");
        Ristorante saved = RistoranteRepository.getRistoranti().get(5);
        check(saved.getNome().equals(nuovo.getNome()), "Virgole, accenti e virgolette nel nome");
        check(saved.getNazione().equals("Italia"), "Nazione persistente");
        check(saved.getLatitude() == 45.81 && saved.getLongitude() == 9.08, "Coordinate persistenti");
        check(saved.getPrezzoMedioEuro().compareTo(new BigDecimal("42.50")) == 0, "Prezzo persistente");
        check(saved.isDelivery() && !saved.isPrenotazione(), "Servizi persistenti");
        check(GestioneRistoranti.getRistorantiIdsProprietario("gestore").equals(List.of(1, 2, 7)), "Proprietà e ricerca coerenti");
        Ristorante notOwner = new Ristorante("A", "Como", "Italia", "Via", "Italiana",
                BigDecimal.ONE, 45, 9, false, false, "cliente");
        expectInvalid(() -> GestioneRistoranti.aggiungiRistorante(notOwner));
        check(notOwner.getId() == 0, "Non assegna un ID a un inserimento non autorizzato");
        check(CsvUtils.readAll(Path.of("data/utenti.csv")).get(1)[6].equals("1-2"), "Preferiti precedenti preservati");
        expectInvalid(() -> new Ristorante("A", "Como", "Italia", "Via", "Italiana",
                BigDecimal.ZERO, 45, 9, false, false, "gestore"));
        expectInvalid(() -> new Ristorante("A", "Como", "Italia", "Via", "Italiana",
                BigDecimal.ONE, Double.NaN, 9, false, false, "gestore"));
        expectInvalid(() -> new Ristorante("A", "Como", "Italia", "Via", "Italiana",
                BigDecimal.ONE, 91, 9, false, false, "gestore"));
        expectInvalid(() -> new Ristorante("A", "Como", "Italia", "Via", "Italiana",
                new BigDecimal("1.001"), 45, 9, false, false, "gestore"));

        List<Recensione> sameAuthor = GestioneRecensioni.getRecensioniRistorante(2);
        Recensione first = sameAuthor.get(0), second = sameAuthor.get(1);
        check(!GestioneRecensioni.rispondiRistoratore(second, "cliente", "Non autorizzata"), "Risposta solo del proprietario");
        check(GestioneRecensioni.rispondiRistoratore(second, "gestore", "Grazie, \"Anna\"!\nA presto"), "Risponde alla seconda recensione");
        check(first.getRispostaRistoratore() == null, "Non altera la prima recensione dello stesso autore");
        check(!GestioneRecensioni.rispondiRistoratore(second, "gestore", "Seconda risposta"), "Massimo una risposta");
        check(!GestioneRecensioni.aggiornaRecensione(second, "altro", 2, "No"), "Modifica solo dell'autore");
        check(GestioneRecensioni.aggiornaRecensione(second, "cliente", 3, "Modificata, \"bene\"\nSeconda riga"), "Modifica dopo risposta");
        check(GestioneRecensioni.getMediaRistorante(2) == 3.5, "Media aggiornata dopo modifica");

        SwingUtilities.invokeAndWait(() -> {
            SectionPanels.CURRENT_USERNAME = "cliente";
            Component card = ReviewComponents.cardRecensione(second, false, true, true);
            check(hasButton(card, "Modifica") && hasButton(card, "Elimina"), "Azioni visibili anche con risposta");
            check(!hasButton(ReviewComponents.cardRecensione(second, true, false, false), "Rispondi"), "Non offre una seconda risposta");
            SectionPanels.CURRENT_USERNAME = "gestore";
            check(hasLabel(MyRestaurantsPanelFactory.creaMieiRistoranti(), "Media:"), "Riepilogo gestore mostra media");
            check(hasLabel(MyRestaurantsPanelFactory.creaMieiRistoranti(), "Recensioni: 2"), "Riepilogo gestore mostra conteggio");
        });

        for (int i = 0; i < 25; i++) GestioneRecensioni.aggiungiRecensione(3, "Senza voti", "Como", "cliente", i == 0 ? 3 : 4, "Voto");
        check(Math.abs(GestioneRecensioni.getMediaRistorante(3) - 3.96) < 0.00001, "Media precisa");
        check(!ids(search(null, null, 4)).contains(3), "3.96 non supera la soglia 4 per arrotondamento");
        expectInvalid(() -> GestioneRecensioni.aggiungiRecensione(2, "R", "Como", "cliente", 6, "No"));

        // Simula un file non scrivibile: le operazioni fallite non devono cambiare la memoria.
        Path reviews = Path.of("data/recensioni.csv"), backup = Path.of("data/recensioni.backup");
        Files.move(reviews, backup);
        Files.createDirectory(reviews);
        try {
            expectIo(() -> GestioneRecensioni.aggiornaRecensione(second, "cliente", 1, "Non salvata"));
            expectIo(() -> GestioneRecensioni.rimuoviRecensione(second, "cliente"));
            expectIo(() -> GestioneRecensioni.aggiungiRecensione(2, "R", "Como", "cliente", 2, "Non salvata"));
            expectIo(() -> GestioneRecensioni.rispondiRistoratore(first, "gestore", "Non salvata"));
            check(second.getStelle() == 3 && GestioneRecensioni.getConteggioRistorante(2) == 2, "Rollback memoria dopo errore IO");
            check(first.getRispostaRistoratore() == null, "Risposta non confermata dopo errore IO");
        } finally {
            Files.delete(reviews);
            Files.move(backup, reviews);
        }
        check(GestioneRecensioni.rimuoviRecensione(second, "cliente"), "Elimina recensione già risposta");
        check(GestioneRecensioni.getConteggioRistorante(2) == 1, "Conteggio dopo eliminazione");
        check(GestioneRecensioni.getMediaRistorante(2) == 4, "Media dopo eliminazione");
        GestioneRecensioni.aggiungiRecensione(7, nuovo.getNome(), "Como", "cliente", 5, "Ottimo, \"davvero\"\nTornerò");
        Recensione multiline = GestioneRecensioni.getRecensioniRistorante(7).get(0);
        check(GestioneRecensioni.rispondiRistoratore(multiline, "gestore", "Grazie, cliente!\nA presto"), "Risposta multilinea persistente");
    }

    private static void reload() {
        Ristorante saved = RistoranteRepository.getRistoranti().stream().filter(r -> r.getId() == 7).findFirst().orElseThrow();
        check(saved.getNome().equals("Caffè, \"Nuovo\""), "Nome dopo riavvio");
        check(saved.getPrezzoMedioEuro().compareTo(new BigDecimal("42.50")) == 0, "Prezzo dopo riavvio");
        Recensione r = GestioneRecensioni.getRecensioniRistorante(7).get(0);
        check(r.getTesto().equals("Ottimo, \"davvero\"\nTornerò"), "Recensione multilinea dopo riavvio");
        check(r.getRispostaRistoratore().equals("Grazie, cliente!\nA presto"), "Risposta multilinea dopo riavvio");
        check(GestioneRecensioni.getConteggioRistorante(2) == 1, "Eliminazione persistente");
        check(GestioneRistoranti.getRistorantiIdsProprietario("gestore").equals(List.of(1, 2, 7)), "Proprietà dopo riavvio");
    }

    private static void dataset(int expectedRestaurants, int expectedReviews) {
        List<Ristorante> list = RistoranteRepository.getRistoranti();
        check(list.size() == expectedRestaurants, "Legge tutti i ristoranti reali");
        for (int i = 0; i < list.size(); i++) check(list.get(i).getId() == i + 1, "ID legacy " + i);
        check(GestioneRecensioni.getRecensioniRistoranti(list.stream().map(Ristorante::getId).toList()).size()
                == expectedReviews, "Legge tutte le recensioni reali");
    }

    private static List<Ristorante> search(BigDecimal min, BigDecimal max, Integer stars) {
        return RistoranteRepository.cerca("Como", "", "", min, max, false, false, stars);
    }

    private static List<Integer> ids(List<Ristorante> list) { return list.stream().map(Ristorante::getId).toList(); }

    private static boolean hasButton(Component c, String text) {
        return c instanceof JButton b && b.getText().equals(text)
                || c instanceof Container p && java.util.Arrays.stream(p.getComponents()).anyMatch(x -> hasButton(x, text));
    }

    private static boolean hasLabel(Component c, String text) {
        return c instanceof JLabel l && l.getText().contains(text)
                || c instanceof Container p && java.util.Arrays.stream(p.getComponents()).anyMatch(x -> hasLabel(x, text));
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        checks++;
    }

    private static void expectInvalid(Runnable task) {
        try { task.run(); } catch (IllegalArgumentException e) { checks++; return; }
        throw new AssertionError("Attesa validazione negativa");
    }

    private static void expectIo(Runnable task) {
        try { task.run(); } catch (UncheckedIOException e) { checks++; return; }
        throw new AssertionError("Atteso errore di salvataggio");
    }
}
