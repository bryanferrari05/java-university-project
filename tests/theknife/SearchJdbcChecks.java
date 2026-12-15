package theknife;

import java.awt.Component;
import java.awt.Container;
import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.*;
import theknife.client.ClientTK;
import theknife.client.SessioneRemota;
import theknife.common.dto.FiltriRicerca;
import theknife.common.dto.RistoranteSintesi;
import theknife.database.ConfigurazioneDatabase;
import theknife.gui.HomeServerPanel;
import theknife.gui.LoginServerPanel;
import theknife.service.RicercaJdbc;
import theknife.service.api.ErroreServizio;

/** Prove di ricerca reali SQL/TCP/Swing, su dati creati solo nel database di test. */
public final class SearchJdbcChecks {
    private static int checks;
    public static void prepara(ConfigurazioneDatabase config) throws Exception {
        try (var conn = config.apriConnessione(); var stmt = conn.createStatement()) {
            stmt.execute("""
                INSERT INTO ristoranti(nome,citta,nazione,indirizzo,tipo_cucina,prezzo_medio,delivery,prenotazione,riconoscimento) VALUES
                ('Pranzo','Como','Italia','Via Uno','Italiana',42.50,true,true,NULL),
                ('Senza prezzo','Como','Italia','Via Due','Italiana',NULL,false,false,'3 Stars'),
                ('Asporto','Como','Italia','Via Tre','Sushi',25,true,false,NULL),
                ('Altrove','Milano','Italia','Via Quattro','Italiana',40,false,true,NULL),
                ('100% buono','Como','Italia','Via Cinque','Italiana',55,true,true,NULL);
                INSERT INTO recensioni(id_utente,id_ristorante,stelle,testo) VALUES
                (1,1,4,'Bene'),(2,1,5,'Ottimo'),(1,3,3,'Discreto');
                INSERT INTO recensioni(id_utente,id_ristorante,stelle,testo)
                SELECT 1,5,CASE WHEN n=1 THEN 3 ELSE 4 END,'Test precisione' FROM generate_series(1,25) n;
                INSERT INTO ristoranti(nome,citta,nazione,indirizzo,tipo_cucina,prezzo_medio)
                SELECT 'Volume ' || n,'Bulkville','Italia',repeat('indirizzo ',100),'Cucina',10 FROM generate_series(1,700) n;
                """);
        }
    }

    public static void run(int port, ConfigurazioneDatabase config, String password) throws Exception {
        RicercaJdbc servizio = new RicercaJdbc(config);
        try (ClientTK client = new ClientTK("127.0.0.1", port)) {
            List<RistoranteSintesi> all = client.cerca(f("Como", "", "", null, null, false, false, null));
            check(all.size() == 4, "Ricerca senza login e localita obbligatoria");
            RistoranteSintesi rated = all.stream().filter(r -> r.id() == 1).findFirst().orElseThrow();
            check(rated.mediaRecensioni() == 4.5 && rated.numeroRecensioni() == 2, "Media e conteggio corretti");
            check(client.cerca(f("Como", "", "", null, null, false, false, 4.0)).stream().map(RistoranteSintesi::id).toList().equals(List.of(1)),
                    "Michelin e media 3.96 non sostituiscono media minima 4");
            check(client.cerca(f("Como", "", "", "25", "42.50", false, false, null)).size() == 2, "Prezzi inclusivi e NULL esclusi");
            check(client.cerca(f("Como", "Pranzo", "italiana", "42.50", "42.50", true, true, 4.5)).size() == 1, "Tutti i filtri combinati");
            check(client.cerca(f("Como", "", "Sushi", null, null, true, true, null)).isEmpty(), "Prenotazione richiesta e assente");
            check(client.cerca(f("Italia", "%", "", null, null, false, false, null)).size() == 1, "Percentuale trattata come testo, non wildcard");
            check(client.cerca(f("Como' OR 1=1 --", "", "", null, null, false, false, null)).isEmpty(), "Input SQL trattato come dato");
            invalid(() -> client.cerca(f("", "", "", null, null, false, false, null)));
            invalid(() -> client.cerca(f("Como", "", "", "50", "20", false, false, null)));
            invalid(() -> client.cerca(f("Como", "", "", "-1", null, false, false, null)));
            invalid(() -> client.cerca(f("Como", "", "", "1.001", null, false, false, null)));
            invalid(() -> client.cerca(f("Como", "", "", null, null, false, false, Double.NaN)));
            invalid(() -> servizio.cerca(null));
            check(client.invia("PING").equals("PONG"), "Filtri invalidi non desincronizzano il protocollo");
            List<RistoranteSintesi> volume = client.cerca(f("Bulkville", "", "", null, null, false, false, null));
            check(volume.size() == 700, "Risposta oltre 8192 byte non troncata");
            check(volume.stream().map(RistoranteSintesi::id).distinct().count() == 700, "ID dei risultati distinti");
            check(client.invia("PING").equals("PONG"), "Protocollo allineato dopo elenco lungo");
            int id = client.login("cliente_prova", password).id();
            var search = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                try { return client.cerca(f("Bulkville", "", "", null, null, false, false, null)); }
                catch (Exception ex) { throw new RuntimeException(ex); }
            });
            var profile = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                try { return client.profilo(); } catch (Exception ex) { throw new RuntimeException(ex); }
            });
            check(search.get(5, TimeUnit.SECONDS).size() == 700 && profile.get(5, TimeUnit.SECONDS).id() == id,
                    "Ricerca e verifica sessione condividono la connessione senza mescolare messaggi");
        }
        guiGuest(port);
        try (ClientTK client = new ClientTK("127.0.0.1", port); var conn = config.apriConnessione(); var stmt = conn.createStatement()) {
            stmt.execute("ALTER TABLE recensioni RENAME TO recensioni_indisponibili");
            try {
                try { client.cerca(f("Como", "", "", null, null, false, false, null)); throw new AssertionError("Atteso errore SQL"); }
                catch (ErroreServizio ex) { check(ex.getCodice() == ErroreServizio.Codice.ERRORE_INTERNO, "Guasto SQL non appare come lista vuota"); }
            } finally { stmt.execute("ALTER TABLE recensioni_indisponibili RENAME TO recensioni"); }
            check(client.cerca(f("Como", "", "", null, null, false, false, null)).size() == 4, "Ricerca ripristinata dopo guasto");
        }
        System.out.println("Ricerca TCP/JDBC/GUI: " + checks + " verifiche superate.");
    }

    private static void guiGuest(int port) throws Exception {
        AtomicReference<SessioneRemota> session = new AtomicReference<>();
        AtomicReference<LoginServerPanel> login = new AtomicReference<>();
        CountDownLatch connected = new CountDownLatch(1);
        SwingUtilities.invokeAndWait(() -> {
            login.set(new LoginServerPanel("127.0.0.1", port, value -> { session.set(value); connected.countDown(); }, () -> { }));
            find(login.get(), "guestLuogo", JTextField.class).setText("Como");
            find(login.get(), "guest", JButton.class).doClick();
        });
        check(connected.await(5, TimeUnit.SECONDS), "Ingresso GUI ospite senza username/password");
        AtomicReference<HomeServerPanel> home = new AtomicReference<>();
        CountDownLatch loaded = new CountDownLatch(1);
        try {
            check(session.get().getProfilo() == null, "Ospite non autenticato");
            SwingUtilities.invokeAndWait(() -> {
                login.get().close();
                home.set(new HomeServerPanel(session.get(), () -> { }));
                check(find(home.get(), "profileRuolo", JTextField.class).getText().equals("Ospite"), "Home ospite");
                find(home.get(), "searchStatus", JLabel.class).addPropertyChangeListener("text", e -> {
                    if ("Ristoranti trovati: 4".equals(e.getNewValue())) loaded.countDown();
                });
            });
            check(loaded.await(5, TimeUnit.SECONDS), "Ricerca iniziale automatica per luogo ospite");
            CountDownLatch empty = new CountDownLatch(1);
            SwingUtilities.invokeAndWait(() -> {
                check(find(home.get(), "searchResults", JTable.class).getRowCount() == 4, "Risultati mostrati nella tabella Swing");
                find(home.get(), "searchNome", JTextField.class).setText("inesistente");
                find(home.get(), "searchStatus", JLabel.class).addPropertyChangeListener("text", e -> {
                    if ("Nessun ristorante trovato.".equals(e.getNewValue())) empty.countDown();
                });
                preview(home.get());
                find(home.get(), "search", JButton.class).doClick();
            });
            check(empty.await(5, TimeUnit.SECONDS), "Nessun risultato segnalato nella GUI");
        } finally {
            SwingUtilities.invokeAndWait(() -> { login.get().close(); if (home.get() != null) home.get().close(); });
            session.get().close();
        }
    }

    private static FiltriRicerca f(String place, String name, String kitchen, String min, String max, boolean delivery, boolean booking, Double rating) {
        return new FiltriRicerca(place, name, kitchen, min == null ? null : new BigDecimal(min), max == null ? null : new BigDecimal(max), delivery, booking, rating);
    }
    @FunctionalInterface interface Operation { void run() throws Exception; }
    private static void invalid(Operation op) throws Exception {
        try { op.run(); } catch (ErroreServizio ex) { check(ex.getCodice() == ErroreServizio.Codice.DATI_NON_VALIDI, "Validazione filtri"); return; }
        throw new AssertionError("Attesa validazione negativa");
    }
    private static <T extends Component> T find(Component root, String name, Class<T> type) {
        if (name.equals(root.getName()) && type.isInstance(root)) return type.cast(root);
        if (root instanceof Container parent) for (Component child : parent.getComponents()) {
            try { return find(child, name, type); } catch (IllegalArgumentException ignored) { }
        }
        throw new IllegalArgumentException("Componente assente: " + name);
    }
    private static void preview(JPanel panel) {
        String path = System.getenv("THEKNIFE_GUI_PREVIEW");
        if (path == null) return;
        try {
            panel.setSize(1050, 670); layout(panel);
            var image = new java.awt.image.BufferedImage(1050, 670, java.awt.image.BufferedImage.TYPE_INT_RGB);
            var graphics = image.createGraphics(); panel.printAll(graphics); graphics.dispose();
            javax.imageio.ImageIO.write(image, "png", new java.io.File(path, "search-guest.png"));
        } catch (Exception ex) { throw new RuntimeException(ex); }
    }
    private static void layout(Container parent) {
        parent.doLayout(); for (Component child : parent.getComponents()) if (child instanceof Container container) layout(container);
    }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); checks++; }
}
