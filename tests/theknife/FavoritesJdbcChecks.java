package theknife;

import java.awt.Component;
import java.awt.Container;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.*;
import theknife.client.*;
import theknife.common.dto.*;
import theknife.database.*;
import theknife.gui.*;
import theknife.gui.components.SectionPanels;
import theknife.network.*;
import theknife.server.ServerTK;
import theknife.service.*;
import theknife.service.api.ErroreServizio;
import static theknife.service.api.ErroreServizio.Codice.*;

/** Prove reali dei preferiti TCP/JDBC/Swing sul solo cluster temporaneo del runner. */
public final class FavoritesJdbcChecks {
    private static int checks;
    private static final String USER_A = "preferiti_a", USER_B = "preferiti_b";

    public static void run(int port, ConfigurazioneDatabase config, String password) throws Exception {
        var users = new ServizioUtenti(new UtenteRepository(config));
        int idA = users.registraUtente("Anna", "Preferiti", "Como", USER_A, password, "cliente");
        int idB = users.registraUtente("Bruno", "Preferiti", "Como", USER_B, password, "cliente");
        var servizio = new PreferitiJdbc(config);
        expected(NON_AUTENTICATO, () -> servizio.elenca(null));
        try (ClientTK a = new ClientTK("127.0.0.1", port); ClientTK b = new ClientTK("127.0.0.1", port)) {
            expected(NON_AUTENTICATO, a::preferiti);
            expected(NON_AUTENTICATO, () -> a.aggiungiPreferito(1));
            expected(NON_AUTENTICATO, () -> a.rimuoviPreferito(1));
            var profileA = a.login(USER_A, password);
            b.login(USER_B, password);
            check(a.preferiti().isEmpty() && b.preferiti().isEmpty(), "Elenco iniziale vuoto per entrambi i clienti");
            check(a.aggiungiPreferito(1) && !a.aggiungiPreferito(1), "Aggiunta idempotente");
            var primo = a.preferiti().get(0);
            check(primo.id() == 1 && primo.mediaRecensioni() == 4.5 && primo.numeroRecensioni() == 2, "Sintesi completa e statistiche aggiornate");
            check(a.aggiungiPreferito(2) && a.aggiungiPreferito(4), "Salvati anche locali senza recensioni e in altre citta");
            check(ids(a.preferiti()).equals(List.of(4, 1, 2)), "Elenco ordinato senza filtro obbligatorio per luogo");
            var unknown = a.preferiti().stream().filter(r -> r.id() == 2).findFirst().orElseThrow();
            check(unknown.prezzoMedioEuro() == null && unknown.numeroRecensioni() == 0, "NULL prezzo e assenza recensioni preservati");
            check(b.preferiti().isEmpty(), "Preferiti del primo invisibili al secondo cliente");
            check(b.aggiungiPreferito(2), "Due clienti possono salvare lo stesso ristorante");
            check(a.rimuoviPreferito(2) && ids(b.preferiti()).equals(List.of(2)), "Rimozione limitata al proprietario");
            check(a.rimuoviPreferito(1) && !a.rimuoviPreferito(1), "Rimozione idempotente");
            check(!a.rimuoviPreferito(Integer.MAX_VALUE), "Rimozione di un elemento assente senza effetti");
            expected(NON_TROVATO, () -> a.aggiungiPreferito(Integer.MAX_VALUE));
            expected(DATI_NON_VALIDI, () -> a.aggiungiPreferito(0));
            expected(DATI_NON_VALIDI, () -> servizio.rimuovi(profileA, -1));
            for (String request : new String[] {"TK1\tFAVORITE_ADD\t1\t" + idB, "TK1\tFAVORITE_REMOVE\t2\t" + idB,
                    "TK1\tFAVORITE_ADD\t0", "TK1\tFAVORITE_REMOVE\t-1", "TK1\tFAVORITE_ADD\t1 OR 1=1", "TK1\tFAVORITE_ADD"}) {
                check(a.invia(request).startsWith("TK1\tERROR\tDATI_NON_VALIDI\t"), "Campi forgiati o ID non validi respinti dal server");
            }
            check(ids(a.preferiti()).equals(List.of(4)) && ids(b.preferiti()).equals(List.of(2)), "Richieste forgiate non alterano nessun elenco");
            try { a.invia("TK1\tFAVORITES"); throw new AssertionError("Invio generico non ammesso"); }
            catch (IllegalArgumentException e) { check(true, "Elenco richiede lettura dedicata"); }
            check(a.invia("PING").equals("PONG"), "Framing allineato dopo errori applicativi");
            a.logout(); expected(NON_AUTENTICATO, a::preferiti); expected(NON_AUTENTICATO, () -> a.aggiungiPreferito(1));
            check(a.login(USER_A, password).id() == idA && ids(a.preferiti()).equals(List.of(4)), "Preferiti persistono dopo logout/login");
            expected(CREDENZIALI_NON_VALIDE, () -> a.login(USER_A, "errata"));
            expected(NON_AUTENTICATO, a::preferiti);
            var gestore = a.login("gestore_prova", password);
            expected(ACCESSO_NEGATO, a::preferiti); expected(ACCESSO_NEGATO, () -> a.aggiungiPreferito(1));
            expected(ACCESSO_NEGATO, () -> a.rimuoviPreferito(1));
            expected(ACCESSO_NEGATO, () -> servizio.elenca(gestore));
            check(a.profilo().id() == gestore.id(), "Errori autorizzazione non cambiano la sessione");
        }
        wireIdentity(port, password);
        persistence(config, password);
        concurrent(port, config, password, idA);
        volume(port, config, password, idA);
        databaseFailure(port, config, password, idA);
        clear(config, idA);
        gui(port, config, password, idA, idB);
        restrictedGui(port, password);
        malformedResponses();
        unavailable(config, password);
        System.out.println("Preferiti TCP/JDBC/GUI: " + checks + " verifiche superate.");
    }

    private static void wireIdentity(int port, String password) throws Exception {
        try (Socket socket = new Socket("127.0.0.1", port)) {
            socket.setSoTimeout(5000);
            var input = new java.io.BufferedInputStream(socket.getInputStream());
            ProtocolloCollegamento.scrivi(socket.getOutputStream(), ProtocolloAutenticazione.login(USER_A, password));
            ProtocolloAutenticazione.leggiProfilo(ProtocolloCollegamento.leggi(input), "LOGIN");
            ProtocolloCollegamento.scrivi(socket.getOutputStream(), "TK1\tFAVORITES\t2");
            check(ProtocolloCollegamento.leggi(input).startsWith("TK1\tERROR\tDATI_NON_VALIDI\t"), "Impossibile scegliere l'utente nell'elenco via socket");
            ProtocolloCollegamento.scrivi(socket.getOutputStream(), "TK1\tFAVORITES");
            int count = ProtocolloRicerca.conteggio(ProtocolloCollegamento.leggi(input), "FAVORITES");
            check(count == 1 && ProtocolloRicerca.ristorante(ProtocolloCollegamento.leggi(input)).id() == 4, "Risposta contiene soltanto i locali della sessione");
            ProtocolloCollegamento.scrivi(socket.getOutputStream(), "PING");
            check(ProtocolloCollegamento.leggi(input).equals("PONG"), "Protocollo allineato dopo elenco");
        }
    }

    private static void persistence(ConfigurazioneDatabase config, String password) throws Exception {
        try (ServerTK server = new ServerTK("127.0.0.1", 0, 2, 10_000, new AutenticazioneJdbc(config), null, null, null, new PreferitiJdbc(config))) {
            var loop = CompletableFuture.runAsync(() -> { try { server.esegui(); } catch (Exception e) { throw new RuntimeException(e); } });
            try (var client = new ClientTK("127.0.0.1", server.getPorta())) {
                client.login(USER_A, password);
                check(ids(client.preferiti()).equals(List.of(4)), "Preferiti disponibili anche da una nuova istanza del server");
            } finally { server.close(); }
            loop.get(5, TimeUnit.SECONDS);
        }
    }

    private static void concurrent(int port, ConfigurazioneDatabase config, String password, int idA) throws Exception {
        for (boolean add : new boolean[] {true, false}) {
            CountDownLatch ready = new CountDownLatch(2), gate = new CountDownLatch(1);
            var first = CompletableFuture.supplyAsync(() -> race(port, password, add, ready, gate));
            var second = CompletableFuture.supplyAsync(() -> race(port, password, add, ready, gate));
            check(ready.await(8, TimeUnit.SECONDS), "Due sessioni dello stesso cliente pronte"); gate.countDown();
            boolean a = first.get(8, TimeUnit.SECONDS), b = second.get(8, TimeUnit.SECONDS);
            check(a != b, add ? "Una sola aggiunta simultanea modifica il DB" : "Una sola rimozione simultanea modifica il DB");
            check(count(config, idA, 3) == (add ? 1 : 0), "Concorrenza coerente con la chiave primaria");
        }
    }
    private static boolean race(int port, String password, boolean add, CountDownLatch ready, CountDownLatch gate) {
        try (var client = new ClientTK("127.0.0.1", port)) {
            client.login(USER_A, password); ready.countDown(); if (!gate.await(8, TimeUnit.SECONDS)) throw new AssertionError("Timeout barriera");
            return add ? client.aggiungiPreferito(3) : client.rimuoviPreferito(3);
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    private static void volume(int port, ConfigurazioneDatabase config, String password, int idA) throws Exception {
        try (var conn = config.apriConnessione(); var stmt = conn.prepareStatement("INSERT INTO preferiti SELECT ?,id_ristorante FROM ristoranti WHERE citta='Bulkville' ON CONFLICT DO NOTHING")) {
            stmt.setInt(1, idA); stmt.executeUpdate();
        }
        try (var client = new ClientTK("127.0.0.1", port)) {
            client.login(USER_A, password);
            var favorites = CompletableFuture.supplyAsync(() -> { try { return client.preferiti(); } catch (Exception e) { throw new RuntimeException(e); } });
            var profile = CompletableFuture.supplyAsync(() -> { try { return client.profilo(); } catch (Exception e) { throw new RuntimeException(e); } });
            var search = CompletableFuture.supplyAsync(() -> { try { return client.cerca(new FiltriRicerca("Como", "", "", null, null, false, false, null)); } catch (Exception e) { throw new RuntimeException(e); } });
            var list = favorites.get(8, TimeUnit.SECONDS);
            check(list.size() == 701 && ids(list).stream().distinct().count() == 701, "Elenco oltre 8192 byte completo senza duplicati");
            check(profile.get(8, TimeUnit.SECONDS).id() == idA && search.get(8, TimeUnit.SECONDS).size() == 4, "Preferiti, ME e ricerca atomici sulla stessa connessione");
            check(client.invia("PING").equals("PONG"), "Framing allineato dopo elenco lungo");
        }
        try (var conn = config.apriConnessione(); var stmt = conn.prepareStatement("DELETE FROM preferiti WHERE id_utente=? AND id_ristorante IN (SELECT id_ristorante FROM ristoranti WHERE citta='Bulkville')")) {
            stmt.setInt(1, idA); stmt.executeUpdate();
        }
    }

    private static void databaseFailure(int port, ConfigurazioneDatabase config, String password, int idA) throws Exception {
        try (var client = new ClientTK("127.0.0.1", port); var conn = config.apriConnessione(); var stmt = conn.createStatement()) {
            client.login(USER_A, password);
            stmt.execute("ALTER TABLE preferiti RENAME TO preferiti_indisponibili");
            try {
                expected(ERRORE_INTERNO, client::preferiti);
                expected(ERRORE_INTERNO, () -> client.aggiungiPreferito(1));
                expected(ERRORE_INTERNO, () -> client.rimuoviPreferito(4));
            } finally { stmt.execute("ALTER TABLE preferiti_indisponibili RENAME TO preferiti"); }
            check(ids(client.preferiti()).equals(List.of(4)) && client.profilo().id() == idA, "Ripristino SQL senza perdere dati o sessione");
            stmt.execute("CREATE FUNCTION guasto_preferiti_test() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'dettaglio SQL riservato'; END $$");
            stmt.execute("CREATE TRIGGER guasto_preferiti_test AFTER INSERT OR DELETE ON preferiti FOR EACH ROW EXECUTE FUNCTION guasto_preferiti_test()");
            try {
                expected(ERRORE_INTERNO, () -> client.aggiungiPreferito(1));
                expected(ERRORE_INTERNO, () -> client.rimuoviPreferito(4));
                check(count(config, idA, 1) == 0 && count(config, idA, 4) == 1, "Rollback atomico di aggiunta e rimozione fallite");
            } finally { stmt.execute("DROP TRIGGER guasto_preferiti_test ON preferiti"); stmt.execute("DROP FUNCTION guasto_preferiti_test()"); }
            check(client.aggiungiPreferito(1) && client.rimuoviPreferito(1), "Scritture ripristinate dopo il guasto");
        }
    }

    private static void gui(int port, ConfigurazioneDatabase config, String password, int idA, int idB) throws Exception {
        SessioneRemota session = new SessioneRemota("127.0.0.1", port); session.login(USER_A, password);
        AtomicReference<HomeServerPanel> home = new AtomicReference<>();
        Object legacy = SectionPanels.CURRENT_USER;
        CountDownLatch searched = new CountDownLatch(1);
        try {
            SwingUtilities.invokeAndWait(() -> {
                home.set(new HomeServerPanel(session, () -> { }));
                watch(home.get(), "searchStatus", "Ristoranti trovati: 4", searched);
            });
            check(searched.await(8, TimeUnit.SECONDS), "Ricerca GUI pronta per salvare un preferito");
            CountDownLatch added = new CountDownLatch(1);
            SwingUtilities.invokeAndWait(() -> {
                var table = find(home.get(), "searchResults", JTable.class);
                table.getRowSorter().toggleSortOrder(0); table.getRowSorter().toggleSortOrder(0); select(table, 1);
                check(table.convertRowIndexToModel(table.getSelectedRow()) != table.getSelectedRow(), "Selezione ricerca dopo ordinamento");
                watch(home.get(), "searchStatus", "Ristorante aggiunto ai preferiti.", added);
                find(home.get(), "searchFavoriteAdd", JButton.class).doClick();
                check(!find(home.get(), "searchFavoriteAdd", JButton.class).isEnabled(), "Doppio invio GUI disabilitato");
            });
            CountDownLatch responsive = new CountDownLatch(1); SwingUtilities.invokeLater(responsive::countDown);
            check(responsive.await(1, TimeUnit.SECONDS) && added.await(8, TimeUnit.SECONDS), "Aggiunta GUI in background senza bloccare EDT");
            check(count(config, idA, 1) == 1, "GUI salva l'ID selezionato corretto");
            SwingUtilities.invokeAndWait(() -> preview(home.get(), "search-client-favorites.png"));
            CountDownLatch detailed = new CountDownLatch(1), detailAdded = new CountDownLatch(1);
            SwingUtilities.invokeAndWait(() -> {
                select(find(home.get(), "searchResults", JTable.class), 2);
                find(home.get(), "searchDetail", JButton.class).doClick();
                watch(find(home.get(), "searchPanel", RicercaServerPanel.class), "detailStatus", "Dettaglio caricato.", detailed);
            });
            check(detailed.await(8, TimeUnit.SECONDS), "Dettaglio pronto per aggiunta ai preferiti");
            SwingUtilities.invokeAndWait(() -> {
                var search = find(home.get(), "searchPanel", RicercaServerPanel.class);
                watch(search, "detailStatus", "Ristorante aggiunto ai preferiti.", detailAdded);
                find(search, "detailFavoriteAdd", JButton.class).doClick();
            });
            check(detailAdded.await(8, TimeUnit.SECONDS) && count(config, idA, 2) == 1, "Aggiunta anche dal dettaglio");
            SwingUtilities.invokeAndWait(() -> preview(home.get(), "detail-client-favorites.png"));
            CountDownLatch loaded = new CountDownLatch(1);
            SwingUtilities.invokeAndWait(() -> {
                find(find(home.get(), "searchPanel", RicercaServerPanel.class), "detailBack", JButton.class).doClick();
                watch(home.get(), "favoriteStatus", "Preferiti: 2", loaded);
                JTabbedPane tabs = find(home.get(), "homeTabs", JTabbedPane.class); tabs.setSelectedIndex(tabs.indexOfTab("Preferiti"));
            });
            check(loaded.await(8, TimeUnit.SECONDS), "Scheda Preferiti carica automaticamente all'ingresso");
            CountDownLatch favoriteDetail = new CountDownLatch(1);
            SwingUtilities.invokeAndWait(() -> {
                var panel = find(home.get(), "favoritesPanel", PreferitiServerPanel.class);
                var table = find(panel, "favoriteResults", JTable.class);
                check(table.getRowCount() == 2, "Preferiti mostrati nella tabella Swing");
                table.getRowSorter().toggleSortOrder(0); table.getRowSorter().toggleSortOrder(0); select(table, 1);
                preview(home.get(), "favorites.png");
                check(table.getTableHeader().getHeight() > 0, "Intestazioni dei preferiti visibili e ordinabili");
                find(panel, "favoriteDetail", JButton.class).doClick();
                watch(panel, "detailStatus", "Dettaglio caricato.", favoriteDetail);
            });
            check(favoriteDetail.await(8, TimeUnit.SECONDS), "Dettaglio aperto dalla tabella dei preferiti");
            CountDownLatch reloaded = new CountDownLatch(1);
            SwingUtilities.invokeAndWait(() -> {
                var panel = find(home.get(), "favoritesPanel", PreferitiServerPanel.class);
                check(find(panel, "detailTitle", JTextField.class).getText().equals("Pranzo"), "Dettaglio del preferito corretto dopo ordinamento");
                check(find(panel, "detailBack", JButton.class).getText().equals("Torna ai preferiti"), "Ritorno contestuale ai preferiti");
                watch(panel, "favoriteStatus", "Preferiti: 2", reloaded); find(panel, "detailBack", JButton.class).doClick();
            });
            check(reloaded.await(8, TimeUnit.SECONDS), "Ritorno dal dettaglio rilegge l'elenco");
            CountDownLatch removed = new CountDownLatch(1);
            SwingUtilities.invokeAndWait(() -> {
                var table = find(home.get(), "favoriteResults", JTable.class); select(table, 1);
                watch(home.get(), "favoriteStatus", "Preferiti: 1", removed); find(home.get(), "favoriteRemove", JButton.class).doClick();
            });
            check(removed.await(8, TimeUnit.SECONDS) && count(config, idA, 1) == 0 && count(config, idB, 2) == 1, "Rimozione GUI isolata dal secondo utente");
            CountDownLatch empty = new CountDownLatch(1);
            SwingUtilities.invokeAndWait(() -> {
                select(find(home.get(), "favoriteResults", JTable.class), 2);
                watch(home.get(), "favoriteStatus", "Nessun preferito salvato.", empty); find(home.get(), "favoriteRemove", JButton.class).doClick();
            });
            check(empty.await(8, TimeUnit.SECONDS), "Elenco vuoto segnalato dopo ultima rimozione");
            SwingUtilities.invokeAndWait(() -> {
                check(find(home.get(), "favoriteResults", JTable.class).getRowCount() == 0 && !find(home.get(), "favoriteRemove", JButton.class).isEnabled(), "Nessuna rimozione abilitata senza selezione");
                check(SectionPanels.CURRENT_USER == legacy, "Preferiti remoti non toccano lo stato CSV");
            });
            try (var another = new ClientTK("127.0.0.1", port)) { another.login(USER_A, password); another.aggiungiPreferito(4); }
            CountDownLatch refreshed = new CountDownLatch(1);
            SwingUtilities.invokeAndWait(() -> { watch(home.get(), "favoriteStatus", "Preferiti: 1", refreshed); find(home.get(), "favoriteRefresh", JButton.class).doClick(); });
            check(refreshed.await(8, TimeUnit.SECONDS), "Aggiorna recepisce modifiche da altra sessione");
        } finally { SwingUtilities.invokeAndWait(() -> { if (home.get() != null) home.get().close(); }); session.close(); }
    }

    private static void restrictedGui(int port, String password) throws Exception {
        for (boolean guest : new boolean[] {true, false}) {
            SessioneRemota session = new SessioneRemota("127.0.0.1", port);
            if (guest) session.ospite("Como"); else session.login("gestore_prova", password);
            AtomicReference<HomeServerPanel> home = new AtomicReference<>();
            try {
                SwingUtilities.invokeAndWait(() -> {
                    home.set(new HomeServerPanel(session, () -> { }));
                    check(find(home.get(), "homeTabs", JTabbedPane.class).indexOfTab("Preferiti") < 0 && !contains(home.get(), "searchFavoriteAdd"), "Preferiti non proposti a ospiti e gestori");
                });
            } finally { SwingUtilities.invokeAndWait(() -> { if (home.get() != null) home.get().close(); }); session.close(); }
        }
    }

    private static void malformedResponses() throws Exception {
        for (String response : new String[] {"TK1\tOK\tFAVORITES\t-1\n", "TK1\tOK\tFAVORITES\t100001\n", "TK1\tOK\tSEARCH\t0\n", "TK1\tOK\tFAVORITES\t1\n", "TK1\tOK\tFAVORITE_ADD\t2\n"}) {
            try (ServerSocket server = new ServerSocket(0)) {
                var task = CompletableFuture.runAsync(() -> {
                    try (var socket = server.accept()) {
                        ProtocolloCollegamento.leggi(socket.getInputStream()); socket.getOutputStream().write(response.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    } catch (Exception e) { throw new RuntimeException(e); }
                });
                try (var client = new ClientTK("127.0.0.1", server.getLocalPort())) {
                    try { if (response.contains("FAVORITE_ADD")) client.aggiungiPreferito(1); else client.preferiti(); throw new AssertionError("Risposta non valida accettata"); }
                    catch (java.io.IOException e) { check(true, "Risposta preferiti malformata rifiutata"); }
                    try { client.invia("PING"); throw new AssertionError("Connessione corrotta riusata"); }
                    catch (java.io.IOException e) { check(true, "Connessione chiusa dopo risposta non valida"); }
                }
                task.get(5, TimeUnit.SECONDS);
            }
        }
    }

    private static void unavailable(ConfigurazioneDatabase config, String password) throws Exception {
        try (ServerTK server = new ServerTK("127.0.0.1", 0, 2, 10_000, new AutenticazioneJdbc(config))) {
            var loop = CompletableFuture.runAsync(() -> { try { server.esegui(); } catch (Exception e) { throw new RuntimeException(e); } });
            try (var client = new ClientTK("127.0.0.1", server.getPorta())) {
                client.login(USER_A, password);
                expected(SERVIZIO_NON_DISPONIBILE, client::preferiti);
                expected(SERVIZIO_NON_DISPONIBILE, () -> client.aggiungiPreferito(1));
            } finally { server.close(); }
            loop.get(5, TimeUnit.SECONDS);
        }
    }

    private static List<Integer> ids(List<RistoranteSintesi> rows) { return rows.stream().map(RistoranteSintesi::id).toList(); }
    private static int count(ConfigurazioneDatabase config, int user, int restaurant) throws Exception {
        try (var conn = config.apriConnessione(); var stmt = conn.prepareStatement("SELECT COUNT(*) FROM preferiti WHERE id_utente=? AND id_ristorante=?")) {
            stmt.setInt(1, user); stmt.setInt(2, restaurant); try (var rs = stmt.executeQuery()) { rs.next(); return rs.getInt(1); }
        }
    }
    private static void clear(ConfigurazioneDatabase config, int user) throws Exception {
        try (var conn = config.apriConnessione(); var stmt = conn.prepareStatement("DELETE FROM preferiti WHERE id_utente=?")) { stmt.setInt(1, user); stmt.executeUpdate(); }
    }
    private static void select(JTable table, int id) {
        for (int row = 0; row < table.getRowCount(); row++) if (table.getValueAt(row, 10).equals(id)) { table.setRowSelectionInterval(row, row); return; }
        throw new AssertionError("ID assente: " + id);
    }
    private static void watch(Component root, String name, String expected, CountDownLatch latch) {
        find(root, name, JLabel.class).addPropertyChangeListener("text", e -> { if (expected.equals(e.getNewValue())) latch.countDown(); });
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
    private static boolean contains(Component root, String name) {
        if (name.equals(root.getName())) return true;
        if (root instanceof Container parent) for (Component child : parent.getComponents()) if (contains(child, name)) return true;
        return false;
    }
    private static void preview(JPanel panel, String file) {
        panel.setSize(1050, 670); layout(panel);
        String path = System.getenv("THEKNIFE_GUI_PREVIEW"); if (path == null) return;
        try {
            var image = new java.awt.image.BufferedImage(1050, 670, java.awt.image.BufferedImage.TYPE_INT_RGB);
            var graphics = image.createGraphics(); panel.printAll(graphics); graphics.dispose();
            javax.imageio.ImageIO.write(image, "png", new java.io.File(path, file));
        } catch (Exception e) { throw new RuntimeException(e); }
    }
    private static void layout(Container parent) { parent.doLayout(); for (Component child : parent.getComponents()) if (child instanceof Container container) layout(container); }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); checks++; }
}
