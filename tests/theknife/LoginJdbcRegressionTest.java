package theknife;

import java.sql.Connection;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import theknife.client.ClientTK;
import theknife.database.ConfigurazioneDatabase;
import theknife.database.UtenteRepository;
import theknife.server.ServerTK;
import theknife.service.AutenticazioneJdbc;
import theknife.service.ServizioUtenti;
import theknife.service.api.ErroreServizio;
import theknife.service.api.ErroreServizio.Codice;
import theknife.common.dto.ProfiloUtente;
import theknife.network.ProtocolloAutenticazione;

/** Esegue il percorso TCP-JDBC su un DB dedicato creato dal runner, mai sul DB di sviluppo. */
public final class LoginJdbcRegressionTest {
    private static int checks;
    private static final String PASS = "Test login con spazi e accenti è!";
    public static void main(String[] args) throws Exception {
        ConfigurazioneDatabase config = new ConfigurazioneDatabase("127.0.0.1", Integer.parseInt(args[0]), "dbTK_test", "postgres", "");
        ServizioUtenti servizio = new ServizioUtenti(new UtenteRepository(config));
        int clienteId = servizio.registraUtente("Anna\tMaria", "Bianchi", "Como", "cliente_prova", PASS, "cliente");
        int gestoreId = servizio.registraUtente("Mario", "Rossi", "Varese", "gestore_prova", PASS, "ristoratore");
        AutenticazioneJdbc auth = new AutenticazioneJdbc(config);
        SearchJdbcChecks.prepara(config);
        try (ServerTK server = new ServerTK("127.0.0.1", 0, 8, 10_000, auth, new theknife.service.RicercaJdbc(config), new theknife.service.DettaglioJdbc(config), new theknife.service.RegistrazioneJdbc(config), new theknife.service.PreferitiJdbc(config), new theknife.service.RecensioniJdbc(config))) {
            CompletableFuture<Void> loop = CompletableFuture.runAsync(() -> {
                try { server.esegui(); } catch (Exception e) { throw new RuntimeException(e); }
            });
            GuiLoginChecks.run(server.getPorta(), PASS);
            SearchJdbcChecks.run(server.getPorta(), config, PASS);
            DetailJdbcChecks.run(server.getPorta(), config, PASS);
            RegistrationJdbcChecks.run(server.getPorta(), config);
            FavoritesJdbcChecks.run(server.getPorta(), config, PASS);
            ReviewsJdbcChecks.run(server.getPorta(), config, PASS);
            try (ClientTK a = new ClientTK("127.0.0.1", server.getPorta());
                 ClientTK b = new ClientTK("127.0.0.1", server.getPorta())) {
                expected(Codice.NON_AUTENTICATO, a::profilo);
                CompletableFuture<ProfiloUtente> first = CompletableFuture.supplyAsync(() -> login(a, "CLIENTE_PROVA"));
                CompletableFuture<ProfiloUtente> second = CompletableFuture.supplyAsync(() -> login(b, "gestore_prova"));
                check(first.get(5, TimeUnit.SECONDS).id() == clienteId, "ID cliente e login senza distinzione di maiuscole");
                check(second.get(5, TimeUnit.SECONDS).id() == gestoreId, "ID gestore");
                check(a.profilo().ruolo() == ProfiloUtente.Ruolo.CLIENTE, "Ruolo cliente distinto");
                check(b.profilo().ruolo() == ProfiloUtente.Ruolo.RISTORATORE, "Ruolo gestore distinto");
                check(a.profilo().nome().equals("Anna\tMaria"), "Campi strutturati con TAB");
                String raw = a.invia("TK1\tME");
                check(!raw.contains(PASS) && raw.split("\t", -1).length == 9, "Risposta contiene solo il profilo");
                a.logout();
                expected(Codice.NON_AUTENTICATO, a::profilo);
                check(b.profilo().id() == gestoreId, "Logout non influenza l'altro client");
                login(a, "cliente_prova");
                expected(Codice.CREDENZIALI_NON_VALIDE, () -> a.login("cliente_prova", "errata"));
                expected(Codice.NON_AUTENTICATO, a::profilo);
                expected(Codice.CREDENZIALI_NON_VALIDE, () -> a.login("assente", PASS));
                expected(Codice.DATI_NON_VALIDI, () -> a.login("", PASS));
                check(a.invia("TK1\tLOGIN\t%%%\t!!!").contains("DATI_NON_VALIDI"), "Payload Base64 malformato");
                check(a.invia("TK1\tME\textra").contains("DATI_NON_VALIDI"), "Campi aggiuntivi respinti");
                check(a.invia("PING").equals("PONG"), "Errori applicativi non chiudono la connessione");
                login(a, "cliente_prova");
                a.close();
                try (ClientTK fresh = new ClientTK("127.0.0.1", server.getPorta())) {
                    expected(Codice.NON_AUTENTICATO, fresh::profilo);
                }
                // Guasto reale del servizio dati, senza simulazioni dell'autenticazione.
                try (Connection conn = config.apriConnessione(); var stmt = conn.createStatement()) {
                    stmt.execute("ALTER TABLE utenti RENAME TO utenti_indisponibili");
                    try {
                        expected(Codice.ERRORE_INTERNO, () -> b.login("gestore_prova", PASS));
                        expected(Codice.NON_AUTENTICATO, b::profilo);
                    } finally { stmt.execute("ALTER TABLE utenti_indisponibili RENAME TO utenti"); }
                }
                check(b.invia("PING").equals("PONG"), "Server operativo dopo guasto SQL");
                check(ProtocolloAutenticazione.leggiProfilo(b.invia(ProtocolloAutenticazione.login("gestore_prova", PASS)), "LOGIN").id() == gestoreId,
                        "Ripristino del database");
            } finally { server.close(); }
            loop.get(5, TimeUnit.SECONDS);
        }
        ConfigurazioneDatabase secret = new ConfigurazioneDatabase("localhost", 5432, "dbTK", "postgres", PASS);
        check(!secret.toString().contains(PASS), "Configurazione non stampa password");
        System.out.println("Login TCP/JDBC: " + checks + " verifiche superate.");
    }
    private static ProfiloUtente login(ClientTK client, String username) {
        try { return client.login(username, PASS); } catch (Exception e) { throw new RuntimeException(e); }
    }
    @FunctionalInterface interface Operation { void run() throws Exception; }
    private static void expected(Codice code, Operation op) throws Exception {
        try { op.run(); } catch (ErroreServizio e) { check(e.getCodice() == code, "Codice errore " + code); return; }
        throw new AssertionError("Atteso errore " + code);
    }
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
        checks++;
    }
}
