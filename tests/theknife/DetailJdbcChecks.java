package theknife;

import java.awt.Component;
import java.awt.Container;
import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.net.Socket;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.*;
import theknife.client.*;
import theknife.database.ConfigurazioneDatabase;
import theknife.gui.HomeServerPanel;
import theknife.network.*;
import theknife.service.DettaglioJdbc;
import theknife.service.api.ErroreServizio;
import static theknife.service.api.ErroreServizio.Codice.*;

/** Prove reali del dettaglio SQL/TCP/Swing, solo sul cluster temporaneo del runner. */
public final class DetailJdbcChecks {
    private static int checks;
    private static final String LONG_TEXT = "Piatti buoni, citta di Como: è!\t\n".repeat(900);
    private static final String REPLY = "Grazie per la visita!\nA presto.\tè";

    public static void run(int port, ConfigurazioneDatabase config, String password) throws Exception {
        try (var conn = config.apriConnessione(); var stmt = conn.prepareStatement("""
                UPDATE ristoranti SET latitudine=45.81,longitudine=9.08,fascia_prezzo='€€',telefono='+39 031',
                url='https://example.test/locale',sito_web='https://example.test',riconoscimento='1 Star',
                green_star='Green Star',servizi='Terrazza; accessibile',descrizione=? WHERE id_ristorante=1
                """)) {
            stmt.setString(1, LONG_TEXT); stmt.executeUpdate();
            try (var reviews = conn.prepareStatement("UPDATE recensioni SET testo=?,risposta_ristoratore=? WHERE id_recensione=1")) {
                reviews.setString(1, LONG_TEXT); reviews.setString(2, REPLY); reviews.executeUpdate();
            }
        }
        var servizio = new DettaglioJdbc(config);
        try (ClientTK client = new ClientTK("127.0.0.1", port)) {
            var guest = client.dettaglio(1);
            check(guest.sintesi().id() == 1 && guest.sintesi().nome().equals("Pranzo"), "Dettaglio del ristorante richiesto");
            check(guest.latitudine() == 45.81 && guest.longitudine() == 9.08, "Coordinate complete");
            check(guest.fasciaPrezzo().equals("€€") && guest.sintesi().prezzoMedioEuro().toPlainString().equals("42.50"), "Fascia e prezzo distinti");
            check(guest.telefono().equals("+39 031") && guest.url().endsWith("/locale") && guest.sitoWeb().equals("https://example.test"), "Contatti e URL");
            check(guest.riconoscimento().equals("1 Star") && guest.greenStar().equals("Green Star") && guest.servizi().contains("Terrazza"), "Riconoscimenti e servizi");
            check(guest.descrizione().equals(LONG_TEXT), "Descrizione lunga, Unicode e TAB non troncati");
            check(guest.recensioni().size() == 2 && guest.sintesi().mediaRecensioni() == 4.5, "Media e conteggio coerenti con le recensioni");
            check(guest.recensioni().get(0).testo().equals(LONG_TEXT) && guest.recensioni().get(0).risposta().equals(REPLY), "Testi e risposte completi");
            check(guest.recensioni().stream().allMatch(r -> r.autore() == null), "Nessuna identita autore nel DTO ospite");
            check(client.invia("PING").equals("PONG"), "Framing allineato dopo testi lunghi");
            expected(NON_AUTENTICATO, client::profilo);
            var empty = client.dettaglio(2);
            check(empty.recensioni().isEmpty() && empty.sintesi().numeroRecensioni() == 0 && empty.sintesi().mediaRecensioni() == 0, "Locale senza recensioni");
            check(empty.latitudine() == null && empty.longitudine() == null && empty.sintesi().prezzoMedioEuro() == null, "NULL numerici preservati");
            expected(NON_TROVATO, () -> client.dettaglio(Integer.MAX_VALUE));
            expected(DATI_NON_VALIDI, () -> client.dettaglio(0));
            expected(DATI_NON_VALIDI, () -> servizio.dettaglio(-1, false));
            try { client.invia(ProtocolloDettaglio.richiesta(1)); throw new AssertionError("Invio generico non ammesso"); }
            catch (IllegalArgumentException ex) { check(true, "Risposte multiple richiedono API dedicata"); }
            client.login("cliente_prova", password);
            check(client.dettaglio(1).recensioni().get(0).autore().equals("cliente_prova"), "Username visibile al cliente autenticato");
            var detail = CompletableFuture.supplyAsync(() -> {
                try { return client.dettaglio(1); } catch (Exception e) { throw new RuntimeException(e); }
            });
            var me = CompletableFuture.supplyAsync(() -> {
                try { return client.profilo(); } catch (Exception e) { throw new RuntimeException(e); }
            });
            check(detail.get(5, TimeUnit.SECONDS).descrizione().equals(LONG_TEXT) && me.get(5, TimeUnit.SECONDS).username().equals("cliente_prova"), "Dettaglio e ME atomici sulla stessa connessione");
            client.logout();
            check(client.dettaglio(1).recensioni().stream().allMatch(r -> r.autore() == null), "Logout ripristina anonimato");
            client.login("gestore_prova", password);
            check(client.dettaglio(1).recensioni().get(1).autore().equals("gestore_prova"), "Lettura per gestore autenticato");
            expected(CREDENZIALI_NON_VALIDE, () -> client.login("gestore_prova", "errata"));
            check(client.dettaglio(1).recensioni().stream().allMatch(r -> r.autore() == null), "Login fallito ripristina anonimato");
        }
        privacyWire(port);
        try (ClientTK client = new ClientTK("127.0.0.1", port); var conn = config.apriConnessione(); var stmt = conn.createStatement()) {
            stmt.execute("ALTER TABLE recensioni RENAME TO recensioni_indisponibili");
            try { expected(ERRORE_INTERNO, () -> client.dettaglio(1)); }
            finally { stmt.execute("ALTER TABLE recensioni_indisponibili RENAME TO recensioni"); }
            check(client.dettaglio(1).sintesi().numeroRecensioni() == 2, "Ripristino dopo guasto SQL senza perdere il protocollo");
        }
        gui(port);
        invalidResponse();
        System.out.println("Dettaglio TCP/JDBC/GUI: " + checks + " verifiche superate.");
    }

    private static void privacyWire(int port) throws Exception {
        try (Socket socket = new Socket("127.0.0.1", port)) {
            socket.setSoTimeout(5000);
            var captured = new ByteArrayOutputStream();
            var input = new FilterInputStream(socket.getInputStream()) {
                @Override public int read() throws java.io.IOException { int value = super.read(); if (value >= 0) captured.write(value); return value; }
            };
            ProtocolloCollegamento.scrivi(socket.getOutputStream(), ProtocolloDettaglio.richiesta(1));
            ProtocolloDettaglio.leggi(ProtocolloCollegamento.leggi(input), input);
            String wire = captured.toString(java.nio.charset.StandardCharsets.UTF_8);
            check(!wire.contains(ProtocolloAutenticazione.codifica("cliente_prova")) && !wire.contains(ProtocolloAutenticazione.codifica("gestore_prova")), "Username assenti anche dal traffico ospite");
            for (String request : new String[] {"TK1\tDETAIL\t1\ttrue", "TK1\tDETAIL\t1 OR 1=1", "TK1\tDETAIL\t0", "TK1\tDETAIL"}) {
                ProtocolloCollegamento.scrivi(socket.getOutputStream(), request);
                check(ProtocolloCollegamento.leggi(input).startsWith("TK1\tERROR\tDATI_NON_VALIDI\t"), "Richieste malformate respinte dal server");
            }
            ProtocolloCollegamento.scrivi(socket.getOutputStream(), "PING");
            check(ProtocolloCollegamento.leggi(input).equals("PONG"), "Errori non desincronizzano la connessione");
        }
    }

    private static void gui(int port) throws Exception {
        SessioneRemota session = new SessioneRemota("127.0.0.1", port);
        session.ospite("Como");
        AtomicReference<HomeServerPanel> home = new AtomicReference<>();
        CountDownLatch loaded = new CountDownLatch(1), detailed = new CountDownLatch(1);
        try {
            SwingUtilities.invokeAndWait(() -> {
                home.set(new HomeServerPanel(session, () -> { }));
                find(home.get(), "searchStatus", JLabel.class).addPropertyChangeListener("text", e -> {
                    if ("Ristoranti trovati: 4".equals(e.getNewValue())) loaded.countDown();
                });
            });
            check(loaded.await(5, TimeUnit.SECONDS), "Ricerca iniziale GUI pronta");
            SwingUtilities.invokeAndWait(() -> {
                var table = find(home.get(), "searchResults", JTable.class);
                table.getRowSorter().toggleSortOrder(0); table.getRowSorter().toggleSortOrder(0);
                int row = 0;
                while (!table.getValueAt(row, 10).equals(1)) row++;
                check(table.convertRowIndexToModel(row) != row, "Selezione su tabella ordinata");
                table.setRowSelectionInterval(row, row);
                find(home.get(), "searchDetail", JButton.class).doClick();
                find(home.get(), "detailStatus", JLabel.class).addPropertyChangeListener("text", e -> {
                    if ("Dettaglio caricato.".equals(e.getNewValue())) detailed.countDown();
                });
            });
            check(detailed.await(5, TimeUnit.SECONDS), "Caricamento dettaglio in background");
            SwingUtilities.invokeAndWait(() -> {
                check(find(home.get(), "detailTitle", JTextField.class).getText().equals("Pranzo"), "ID corretto dopo ordinamento");
                check(find(home.get(), "detailInfo", JTextArea.class).getText().contains(LONG_TEXT), "Informazioni complete in Swing");
                String text = find(home.get(), "detailReviews", JTextArea.class).getText();
                check(text.contains("Autore anonimo") && text.contains(REPLY) && !text.contains("cliente_prova"), "Recensioni anonime e risposte nella GUI");
                preview(home.get(), "detail-info.png");
                check(find(home.get(), "detailTitle", JTextField.class).getHeight() < 110, "Titolo lascia spazio alle informazioni");
                check(find(home.get(), "detailInfo", JTextArea.class).getParent().getHeight() >= 180, "Area dettaglio leggibile alla dimensione della home");
                var reviews = find(home.get(), "detailReviews", JTextArea.class);
                Component tab = reviews;
                while (!(tab.getParent() instanceof JTabbedPane)) tab = tab.getParent();
                ((JTabbedPane) tab.getParent()).setSelectedComponent(tab);
                preview(home.get(), "detail-reviews.png");
                find(home.get(), "detailBack", JButton.class).doClick();
                var table = find(home.get(), "searchResults", JTable.class);
                check(table.isVisible() && table.getRowCount() == 4 && table.getValueAt(table.getSelectedRow(), 10).equals(1), "Ritorno preserva risultati, ordinamento e selezione");
            });
        } finally {
            SwingUtilities.invokeAndWait(() -> { if (home.get() != null) home.get().close(); });
            session.close();
        }
    }

    private static void invalidResponse() throws Exception {
        for (String reply : new String[] {"TK1\tOK\tDETAIL\t-1\n", "TK1\tOK\tDETAIL\t0\nTK1\tDETAIL_INFO\t1\nTK1\tDATA\ttroncato\n"}) {
            try (var server = new java.net.ServerSocket(0)) {
                var task = CompletableFuture.runAsync(() -> {
                    try (var socket = server.accept()) {
                        ProtocolloCollegamento.leggi(socket.getInputStream());
                        socket.getOutputStream().write(reply.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    } catch (Exception e) { throw new RuntimeException(e); }
                });
                try (var client = new ClientTK("127.0.0.1", server.getLocalPort())) {
                    try { client.dettaglio(1); throw new AssertionError("Risposta non valida accettata"); }
                    catch (java.io.IOException e) { check(true, "Risposta malformata rifiutata"); }
                    try { client.invia("PING"); throw new AssertionError("Connessione corrotta riusata"); }
                    catch (java.io.IOException e) { check(true, "Connessione chiusa dopo risposta non valida"); }
                }
                task.get(5, TimeUnit.SECONDS);
            }
        }
    }

    @FunctionalInterface interface Operation { void run() throws Exception; }
    private static void expected(ErroreServizio.Codice code, Operation op) throws Exception {
        try { op.run(); } catch (ErroreServizio e) { check(e.getCodice() == code, "Codice errore " + code); return; }
        throw new AssertionError("Atteso errore " + code);
    }
    private static <T extends Component> T find(Component root, String name, Class<T> type) {
        if (name.equals(root.getName()) && type.isInstance(root)) return type.cast(root);
        if (root instanceof Container parent) for (Component child : parent.getComponents()) {
            try { return find(child, name, type); } catch (IllegalArgumentException ignored) { }
        }
        throw new IllegalArgumentException("Componente assente: " + name);
    }
    private static void preview(JPanel panel, String file) {
        panel.setSize(1050, 670); layout(panel);
        String path = System.getenv("THEKNIFE_GUI_PREVIEW");
        if (path == null) return;
        try {
            var image = new java.awt.image.BufferedImage(1050, 670, java.awt.image.BufferedImage.TYPE_INT_RGB);
            var graphics = image.createGraphics(); panel.printAll(graphics); graphics.dispose();
            javax.imageio.ImageIO.write(image, "png", new java.io.File(path, file));
        } catch (Exception e) { throw new RuntimeException(e); }
    }
    private static void layout(Container parent) {
        parent.doLayout(); for (Component child : parent.getComponents()) if (child instanceof Container container) layout(container);
    }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); checks++; }
}
