package theknife;

import java.awt.Component;
import java.awt.Container;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HexFormat;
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
import theknife.service.RegistrazioneJdbc;
import theknife.service.api.ErroreServizio;
import static theknife.service.api.ErroreServizio.Codice.*;

/** Registrazione reale SQL/TCP/Swing, esclusivamente nel database temporaneo del runner. */
public final class RegistrationJdbcChecks {
    private static int checks;
    private static final String PASS = "  Password con accenti è!\t\n  ";

    public static void run(int port, ConfigurazioneDatabase config) throws Exception {
        var servizio = new RegistrazioneJdbc(config);
        var dati = new DatiRegistrazione(" Ada ", " D'Angelo ", " Como ", " utente_remoto ", PASS,
                LocalDate.of(2000, 2, 29), ProfiloUtente.Ruolo.CLIENTE);
        check(!dati.toString().contains(PASS), "DTO non espone password in toString");
        try (ClientTK client = new ClientTK("127.0.0.1", port)) {
            String wire = client.invia(ProtocolloRegistrazione.richiesta(dati));
            int id = ProtocolloRegistrazione.identificatore(wire);
            check(wire.split("\t", -1).length == 4 && id > 0 && !wire.contains(ProtocolloAutenticazione.codifica(PASS)), "Risposta contiene soltanto l'ID");
            expected(NON_AUTENTICATO, client::profilo);
            check(count(config, "utente_remoto") == 1, "Account creato una sola volta");
            try (var conn = config.apriConnessione(); var stmt = conn.prepareStatement("SELECT nome,cognome,residenza,data_nascita,password_hash FROM utenti WHERE id_utente=?")) {
                stmt.setInt(1, id);
                try (var rs = stmt.executeQuery()) {
                    check(rs.next() && rs.getString("nome").equals("Ada") && rs.getString("cognome").equals("D'Angelo") && rs.getString("residenza").equals("Como"), "Campi personali persistiti e ripuliti ai bordi");
                    check(rs.getObject("data_nascita", LocalDate.class).equals(dati.dataNascita()), "Data bisestile persistita");
                    check(rs.getString("password_hash").startsWith("pbkdf2-sha256$600000$") && !rs.getString("password_hash").contains(PASS), "PBKDF2 nel database senza password in chiaro");
                }
            }
            expected(CONFLITTO, () -> client.registra(d("UTENTE_REMOTO", ProfiloUtente.Ruolo.RISTORATORE)));
            expected(NON_AUTENTICATO, client::profilo);
            var profile = client.login("UTENTE_REMOTO", PASS);
            check(profile.id() == id && profile.nome().equals("Ada") && profile.ruolo() == ProfiloUtente.Ruolo.CLIENTE && profile.domicilio().equals("Como"), "Registrazione e login danno il profilo corretto");
            expected(ACCESSO_NEGATO, () -> client.registra(d("non_creare", ProfiloUtente.Ruolo.CLIENTE)));
            check(client.profilo().id() == id && count(config, "non_creare") == 0, "Registrazione autenticata respinta senza cambiare la sessione");
            expected(CREDENZIALI_NON_VALIDE, () -> client.login("utente_remoto", PASS.strip()));
            check(client.login("utente_remoto", PASS).id() == id, "Password con spazi, TAB e newline preservata");
            client.logout();
            int gestore = client.registra(d("gestore_remoto", ProfiloUtente.Ruolo.RISTORATORE));
            check(client.login("gestore_remoto", PASS).ruolo() == ProfiloUtente.Ruolo.RISTORATORE, "Ruolo gestore effettivo dopo login");
            check(date(config, gestore) == null, "Data di nascita omessa salvata NULL");
            check(!hash(config, "utente_remoto").equals(hash(config, "gestore_remoto")), "Salt diversi per la stessa password");
            var credentials = new UtenteRepository(config).caricaCredenziali("gestore_remoto");
            check(credentials.utente().getPassword() == null && !credentials.toString().contains(credentials.passwordHash()), "Hash interno non esposto dal modello o da toString");
            client.logout();
            invalidData(servizio, client, config);
            String boundary = "è".repeat(100);
            var max = new DatiRegistrazione(boundary, boundary, "è".repeat(150), "limite_" + "è".repeat(93),
                    "è".repeat(1024), null, ProfiloUtente.Ruolo.CLIENTE);
            check(ProtocolloRegistrazione.richiesta(max).getBytes(StandardCharsets.UTF_8).length <= ProtocolloCollegamento.MAX_BYTES, "Input Unicode ai limiti compatibile con framing");
            int maxId = client.registra(max);
            check(client.login(max.username(), max.password()).id() == maxId, "Password Unicode di 1024 caratteri non troncata");
        }
        legacy(port, config);
        concurrent(port, config);
        databaseFailure(port, config);
        gui(port, config);
        cancellation();
        malformedResponse();
        try (var server = new theknife.server.ServerTK("127.0.0.1", 0, 2, 5000)) {
            var loop = CompletableFuture.runAsync(() -> { try { server.esegui(); } catch (Exception e) { throw new RuntimeException(e); } });
            try (var client = new ClientTK("127.0.0.1", server.getPorta())) {
                expected(SERVIZIO_NON_DISPONIBILE, () -> client.registra(d("solo_rete", ProfiloUtente.Ruolo.CLIENTE)));
            } finally { server.close(); }
            loop.get(5, TimeUnit.SECONDS);
        }
        System.out.println("Registrazione TCP/JDBC/GUI: " + checks + " verifiche superate.");
    }

    private static void invalidData(RegistrazioneJdbc servizio, ClientTK client, ConfigurazioneDatabase config) throws Exception {
        int before = total(config);
        expected(DATI_NON_VALIDI, () -> servizio.registra(null));
        for (var data : List.of(
                new DatiRegistrazione("", "Rossi", "Como", "invalid", PASS, null, ProfiloUtente.Ruolo.CLIENTE),
                new DatiRegistrazione("A".repeat(101), "Rossi", "Como", "invalid", PASS, null, ProfiloUtente.Ruolo.CLIENTE),
                new DatiRegistrazione("Anna", "B".repeat(101), "Como", "invalid", PASS, null, ProfiloUtente.Ruolo.CLIENTE),
                new DatiRegistrazione("Anna", "Rossi", " ", "invalid", PASS, null, ProfiloUtente.Ruolo.CLIENTE),
                new DatiRegistrazione("Anna", "Rossi", "C".repeat(151), "invalid", PASS, null, ProfiloUtente.Ruolo.CLIENTE),
                new DatiRegistrazione("Anna", "Rossi", "Como", "X".repeat(101), PASS, null, ProfiloUtente.Ruolo.CLIENTE),
                new DatiRegistrazione("Anna", "Rossi", "Como", "invalid\tname", PASS, null, ProfiloUtente.Ruolo.CLIENTE),
                new DatiRegistrazione("Anna", "Rossi", "Como", "invalid", " ", null, ProfiloUtente.Ruolo.CLIENTE),
                new DatiRegistrazione("Anna", "Rossi", "Como", "invalid", "p".repeat(1025), null, ProfiloUtente.Ruolo.CLIENTE),
                new DatiRegistrazione("Anna", "Rossi", "Como", "invalid", PASS, LocalDate.now().plusDays(1), ProfiloUtente.Ruolo.CLIENTE),
                new DatiRegistrazione("Anna", "Rossi", "Como", "invalid", PASS, LocalDate.of(0, 1, 1), ProfiloUtente.Ruolo.CLIENTE),
                new DatiRegistrazione("Anna", "Rossi", "Como", "invalid", PASS, null, null))) {
            expected(DATI_NON_VALIDI, () -> servizio.registra(data));
            check(client.invia(ProtocolloRegistrazione.richiesta(data)).startsWith("TK1\tERROR\tDATI_NON_VALIDI\t"), "Validazione ripetuta dal server");
        }
        String valid = ProtocolloRegistrazione.richiesta(d("invalid", ProfiloUtente.Ruolo.CLIENTE));
        for (String request : new String[] {"TK1\tREGISTER", valid + "\textra", replace(valid, 2, "%%%"),
                replace(valid, 2, "/w=="), replace(valid, 7, "2000-02-30"), replace(valid, 8, "ADMIN")}) {
            check(client.invia(request).startsWith("TK1\tERROR\tDATI_NON_VALIDI\t"), "Protocollo registrazione malformato respinto");
        }
        check(total(config) == before && client.invia("PING").equals("PONG"), "Dati invalidi non scrivono e non desincronizzano");
        expected(NON_AUTENTICATO, client::profilo);
    }

    private static void legacy(int port, ConfigurazioneDatabase config) throws Exception {
        String sha = HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(PASS.getBytes(StandardCharsets.UTF_8)));
        new UtenteRepository(config).salvaUtenteConId("Legacy", "Utente", "legacy_sha", sha, "Como", "cliente");
        try (var client = new ClientTK("127.0.0.1", port)) {
            check(client.login("LEGACY_SHA", PASS).username().equals("legacy_sha"), "Login SHA-256 precedente ancora funzionante");
            expected(CREDENZIALI_NON_VALIDE, () -> client.login("legacy_sha", "errata"));
            check(hash(config, "legacy_sha").equals(sha), "Login non riscrive implicitamente gli hash storici");
        }
        for (String value : new String[] {"pbkdf2-sha256$999999999$AA==$AA==", "pbkdf2-sha256$600000$%%%$%%%", "formato-sconosciuto"}) {
            try (var conn = config.apriConnessione(); var stmt = conn.prepareStatement("UPDATE utenti SET password_hash=? WHERE username='legacy_sha'")) {
                stmt.setString(1, value); stmt.executeUpdate();
            }
            try (var client = new ClientTK("127.0.0.1", port)) { expected(CREDENZIALI_NON_VALIDE, () -> client.login("legacy_sha", PASS)); }
        }
    }

    private static void concurrent(int port, ConfigurazioneDatabase config) throws Exception {
        CountDownLatch gate = new CountDownLatch(1), ready = new CountDownLatch(2);
        var first = CompletableFuture.supplyAsync(() -> registerRace(port, "StessoUsername", ready, gate));
        var second = CompletableFuture.supplyAsync(() -> registerRace(port, "STESSOUSERNAME", ready, gate));
        check(ready.await(5, TimeUnit.SECONDS), "Due connessioni pronte alla registrazione simultanea"); gate.countDown();
        int a = first.get(10, TimeUnit.SECONDS), b = second.get(10, TimeUnit.SECONDS);
        check((a > 0 && b == -1) || (b > 0 && a == -1), "Una registrazione riesce e l'altra riceve CONFLITTO");
        check(count(config, "stessousername") == 1, "Nessun duplicato ignorando le maiuscole");
    }

    private static int registerRace(int port, String username, CountDownLatch ready, CountDownLatch gate) {
        try (var client = new ClientTK("127.0.0.1", port)) {
            ready.countDown(); if (!gate.await(5, TimeUnit.SECONDS)) throw new AssertionError("Timeout barriera");
            try { return client.registra(d(username, ProfiloUtente.Ruolo.CLIENTE)); }
            catch (ErroreServizio e) { if (e.getCodice() == CONFLITTO) return -1; throw e; }
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    private static void databaseFailure(int port, ConfigurazioneDatabase config) throws Exception {
        try (var client = new ClientTK("127.0.0.1", port); var conn = config.apriConnessione(); var stmt = conn.createStatement()) {
            stmt.execute("ALTER TABLE utenti RENAME TO utenti_indisponibili");
            try { expected(ERRORE_INTERNO, () -> client.registra(d("guasto_sql", ProfiloUtente.Ruolo.CLIENTE))); }
            finally { stmt.execute("ALTER TABLE utenti_indisponibili RENAME TO utenti"); }
            stmt.execute("UPDATE ruoli SET nome_ruolo='cliente_assente' WHERE nome_ruolo='cliente'");
            try { expected(SERVIZIO_NON_DISPONIBILE, () -> client.registra(d("ruolo_assente", ProfiloUtente.Ruolo.CLIENTE))); }
            finally { stmt.execute("UPDATE ruoli SET nome_ruolo='cliente' WHERE nome_ruolo='cliente_assente'"); }
            check(count(config, "ruolo_assente") == 0, "Ruolo mancante non lascia utenti incompleti");
            stmt.execute("CREATE FUNCTION guasto_registrazione_test() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.username='guasto_commit' THEN RAISE EXCEPTION 'errore SQL riservato di test'; END IF; RETURN NEW; END $$");
            stmt.execute("CREATE TRIGGER guasto_registrazione_test AFTER INSERT ON utenti FOR EACH ROW EXECUTE FUNCTION guasto_registrazione_test()");
            try {
                String response = client.invia(ProtocolloRegistrazione.richiesta(d("guasto_commit", ProfiloUtente.Ruolo.CLIENTE)));
                check(response.startsWith("TK1\tERROR\tERRORE_INTERNO\t") && !ProtocolloAutenticazione.decodifica(response.split("\t")[3]).contains("SQL"), "Guasto dopo INSERT nascosto al client");
                check(count(config, "guasto_commit") == 0, "Rollback atomico della scrittura fallita");
            } finally {
                stmt.execute("DROP TRIGGER guasto_registrazione_test ON utenti"); stmt.execute("DROP FUNCTION guasto_registrazione_test()");
            }
            check(client.registra(d("guasto_commit", ProfiloUtente.Ruolo.CLIENTE)) > 0, "Nuovo tentativo riuscito dopo ripristino");
        }
    }

    private static void gui(int port, ConfigurazioneDatabase config) throws Exception {
        Object legacy = SectionPanels.CURRENT_USER;
        for (int role = 0; role < 2; role++) {
            String user = "gui_reg_" + role;
            AtomicReference<LoginServerPanel> panel = new AtomicReference<>();
            AtomicReference<SessioneRemota> session = new AtomicReference<>();
            CountDownLatch registered = new CountDownLatch(1), logged = new CountDownLatch(1);
            int choice = role;
            try {
                SwingUtilities.invokeAndWait(() -> {
                    panel.set(new LoginServerPanel("127.0.0.1", port, value -> { session.set(value); logged.countDown(); }, () -> { }));
                    find(panel.get(), "register", JButton.class).doClick();
                    fill(panel.get(), user, choice);
                    if (choice == 0) {
                        find(panel.get(), "registerConfirm", JPasswordField.class).setText("diversa");
                        find(panel.get(), "registerSubmit", JButton.class).doClick();
                        check(find(panel.get(), "registerStatus", JTextArea.class).getText().contains("non coincidono"), "Conferma password controllata nella GUI");
                        fill(panel.get(), user, choice); find(panel.get(), "registerBirth", JTextField.class).setText("31/02/2000");
                        find(panel.get(), "registerSubmit", JButton.class).doClick();
                        check(find(panel.get(), "registerStatus", JTextArea.class).getText().contains("Data di nascita non valida"), "Data impossibile respinta dalla GUI");
                        fill(panel.get(), user, choice);
                    }
                    preview(panel.get(), "registration.png");
                    find(panel.get(), "status", JLabel.class).addPropertyChangeListener("text", e -> {
                        if ("Account creato. Inserisci la password per accedere.".equals(e.getNewValue())) registered.countDown();
                    });
                    find(panel.get(), "registerSubmit", JButton.class).doClick();
                    check(!find(panel.get(), "registerSubmit", JButton.class).isEnabled(), "Invio duplicato disabilitato");
                    check(find(panel.get(), "registerPassword", JPasswordField.class).getPassword().length == 0 && find(panel.get(), "registerConfirm", JPasswordField.class).getPassword().length == 0, "Entrambi i campi password svuotati");
                });
                CountDownLatch responsive = new CountDownLatch(1); SwingUtilities.invokeLater(responsive::countDown);
                check(responsive.await(1, TimeUnit.SECONDS), "EDT disponibile durante registrazione");
                check(registered.await(8, TimeUnit.SECONDS), "Registrazione GUI torna al login");
                check(session.get() == null, "Creazione account non apre automaticamente la home");
                SwingUtilities.invokeAndWait(() -> {
                    check(find(panel.get(), "username", JTextField.class).getText().equals(user), "Username precompilato al ritorno al login");
                    check(find(panel.get(), "password", JPasswordField.class).getPassword().length == 0, "Password non trasferita al login");
                    find(panel.get(), "password", JPasswordField.class).setText(" Password GUI è! ");
                    find(panel.get(), "login", JButton.class).doClick();
                });
                check(logged.await(8, TimeUnit.SECONDS), "Login dell'account creato dalla GUI");
                check(session.get().getProfilo().ruolo() == (role == 0 ? ProfiloUtente.Ruolo.CLIENTE : ProfiloUtente.Ruolo.RISTORATORE), "Ruolo GUI corretto");
                check(count(config, user) == 1 && date(config, session.get().getProfilo().id()).equals(LocalDate.of(2000, 2, 29)), "Registrazione GUI persistita con data");
                check(SectionPanels.CURRENT_USER == legacy, "Registrazione remota non modifica stato CSV");
            } finally {
                SwingUtilities.invokeAndWait(() -> { if (panel.get() != null) panel.get().close(); });
                if (session.get() != null) session.get().close();
            }
        }
        guiDuplicate(port);
    }

    private static void guiDuplicate(int port) throws Exception {
        AtomicReference<LoginServerPanel> panel = new AtomicReference<>(); CountDownLatch failed = new CountDownLatch(1);
        try {
            SwingUtilities.invokeAndWait(() -> {
                panel.set(new LoginServerPanel("127.0.0.1", port, SessioneRemota::close, () -> { }));
                find(panel.get(), "register", JButton.class).doClick(); fill(panel.get(), "CLIENTE_PROVA", 0);
                JTextArea message = find(panel.get(), "registerStatus", JTextArea.class);
                message.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
                    private void changed() { if ("Username gia utilizzato".equals(message.getText())) failed.countDown(); }
                    @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { changed(); }
                    @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { changed(); }
                    @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { changed(); }
                });
                find(panel.get(), "registerSubmit", JButton.class).doClick();
            });
            check(failed.await(8, TimeUnit.SECONDS), "Username duplicato segnalato nella GUI");
            SwingUtilities.invokeAndWait(() -> {
                check(find(panel.get(), "registerSubmit", JButton.class).isEnabled() && find(panel.get(), "registerUsername", JTextField.class).getText().equals("CLIENTE_PROVA"), "Modulo riutilizzabile e dati conservati dopo errore");
                find(panel.get(), "registerBack", JButton.class).doClick();
                check(find(panel.get(), "status", JLabel.class).getText().equals("Accedi oppure crea un account."), "Ritorno volontario al login");
            });
        } finally { SwingUtilities.invokeAndWait(() -> { if (panel.get() != null) panel.get().close(); }); }
    }

    private static void cancellation() throws Exception {
        try (ServerSocket stalled = new ServerSocket(0)) {
            stalled.setSoTimeout(5000); CountDownLatch received = new CountDownLatch(1);
            var closed = CompletableFuture.supplyAsync(() -> {
                try (Socket socket = stalled.accept()) {
                    socket.setSoTimeout(5000); ProtocolloCollegamento.leggi(socket.getInputStream()); received.countDown();
                    return socket.getInputStream().read() == -1;
                } catch (Exception e) { throw new RuntimeException(e); }
            });
            AtomicReference<RegisterServerPanel> panel = new AtomicReference<>(); AtomicReference<Boolean> back = new AtomicReference<>();
            SwingUtilities.invokeAndWait(() -> {
                panel.set(new RegisterServerPanel("127.0.0.1", stalled.getLocalPort(), value -> { throw new AssertionError("Registrazione inattesa"); }, back::set));
                fill(panel.get(), "annulla", 0); find(panel.get(), "registerSubmit", JButton.class).doClick();
            });
            try {
                check(received.await(3, TimeUnit.SECONDS), "Registrazione in attesa di risposta");
                SwingUtilities.invokeAndWait(() -> find(panel.get(), "registerBack", JButton.class).doClick());
                check(closed.get(3, TimeUnit.SECONDS) && Boolean.TRUE.equals(back.get()), "Annullamento chiude il socket e segnala esito da verificare");
            } finally { SwingUtilities.invokeAndWait(() -> panel.get().close()); }
        }
    }

    private static void malformedResponse() throws Exception {
        try (ServerSocket server = new ServerSocket(0)) {
            var task = CompletableFuture.runAsync(() -> {
                try (var socket = server.accept()) {
                    ProtocolloCollegamento.leggi(socket.getInputStream()); ProtocolloCollegamento.scrivi(socket.getOutputStream(), "TK1\tOK\tREGISTER\t0");
                } catch (Exception e) { throw new RuntimeException(e); }
            });
            try (var client = new ClientTK("127.0.0.1", server.getLocalPort())) {
                try { client.registra(d("bad_response", ProfiloUtente.Ruolo.CLIENTE)); throw new AssertionError("Risposta non valida accettata"); }
                catch (java.io.IOException e) { check(true, "Risposta registrazione malformata rifiutata"); }
                try { client.invia("PING"); throw new AssertionError("Connessione corrotta riusata"); }
                catch (java.io.IOException e) { check(true, "Connessione chiusa dopo risposta non valida"); }
            }
            task.get(5, TimeUnit.SECONDS);
        }
    }

    private static DatiRegistrazione d(String user, ProfiloUtente.Ruolo role) { return new DatiRegistrazione("Anna", "Rossi", "Como", user, PASS, null, role); }
    private static String replace(String wire, int field, String value) { String[] parts = wire.split("\t", -1); parts[field] = value; return String.join("\t", parts); }
    private static int count(ConfigurazioneDatabase config, String user) throws Exception {
        try (var conn = config.apriConnessione(); var stmt = conn.prepareStatement("SELECT COUNT(*) FROM utenti WHERE LOWER(username)=LOWER(?)")) {
            stmt.setString(1, user); try (var rs = stmt.executeQuery()) { rs.next(); return rs.getInt(1); }
        }
    }
    private static int total(ConfigurazioneDatabase config) throws Exception {
        try (var conn = config.apriConnessione(); var stmt = conn.createStatement(); var rs = stmt.executeQuery("SELECT COUNT(*) FROM utenti")) { rs.next(); return rs.getInt(1); }
    }
    private static String hash(ConfigurazioneDatabase config, String user) throws Exception {
        try (var conn = config.apriConnessione(); var stmt = conn.prepareStatement("SELECT password_hash FROM utenti WHERE username=?")) {
            stmt.setString(1, user); try (var rs = stmt.executeQuery()) { rs.next(); return rs.getString(1); }
        }
    }
    private static LocalDate date(ConfigurazioneDatabase config, int id) throws Exception {
        try (var conn = config.apriConnessione(); var stmt = conn.prepareStatement("SELECT data_nascita FROM utenti WHERE id_utente=?")) {
            stmt.setInt(1, id); try (var rs = stmt.executeQuery()) { rs.next(); return rs.getObject(1, LocalDate.class); }
        }
    }
    private static void fill(Component panel, String username, int role) {
        find(panel, "registerNome", JTextField.class).setText("Anna"); find(panel, "registerCognome", JTextField.class).setText("Rossi");
        find(panel, "registerDomicilio", JTextField.class).setText("Como"); find(panel, "registerUsername", JTextField.class).setText(username);
        find(panel, "registerBirth", JTextField.class).setText("29/02/2000"); find(panel, "registerRole", JComboBox.class).setSelectedIndex(role);
        find(panel, "registerPassword", JPasswordField.class).setText(" Password GUI è! "); find(panel, "registerConfirm", JPasswordField.class).setText(" Password GUI è! ");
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
    private static void preview(JPanel panel, String name) {
        panel.setSize(760, 560); layout(panel);
        check(find(panel, "registerSubmit", JButton.class).getHeight() > 0 && find(panel, "registerPassword", JPasswordField.class).getHeight() > 0, "Modulo disposto nella finestra");
        String path = System.getenv("THEKNIFE_GUI_PREVIEW"); if (path == null) return;
        try {
            var image = new java.awt.image.BufferedImage(760, 560, java.awt.image.BufferedImage.TYPE_INT_RGB);
            var graphics = image.createGraphics(); panel.printAll(graphics); graphics.dispose();
            javax.imageio.ImageIO.write(image, "png", new java.io.File(path, name));
        } catch (Exception e) { throw new RuntimeException(e); }
    }
    private static void layout(Container parent) { parent.doLayout(); for (Component child : parent.getComponents()) if (child instanceof Container container) layout(container); }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); checks++; }
}
