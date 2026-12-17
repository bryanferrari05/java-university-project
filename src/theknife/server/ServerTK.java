package theknife.server;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import theknife.network.ProtocolloCollegamento;
import theknife.database.ConfigurazioneDatabase;
import theknife.service.AutenticazioneJdbc;
import theknife.service.api.ServizioAutenticazione;
import theknife.service.api.ServizioRicerca;
import theknife.service.RicercaJdbc;
import theknife.service.DettaglioJdbc;
import theknife.service.api.ServizioDettaglio;
import theknife.service.api.ServizioRegistrazione;
import theknife.service.RegistrazioneJdbc;
import theknife.service.PreferitiJdbc;
import theknife.service.api.ServizioPreferiti;
import theknife.service.RecensioniJdbc;
import theknife.service.api.ServizioRecensioni;
import theknife.utils.Terminale;

/** Server TCP con login JDBC e una sessione privata per ogni connessione. */
public final class ServerTK implements AutoCloseable {
    private final ServerSocket listener;
    private final ThreadPoolExecutor workers;
    private final Set<Socket> clients = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean closed = new AtomicBoolean();
    private final int idleTimeout;
    private final ServizioAutenticazione autenticazione;
    private final ServizioRicerca ricerca;
    private final ServizioDettaglio dettaglio;
    private final ServizioRegistrazione registrazione;
    private final ServizioPreferiti preferiti;
    private final ServizioRecensioni recensioni;

    /**
     * Prepara il server. Ogni connessione occupa al massimo un worker.
     * @param host interfaccia di ascolto, 127.0.0.1 per solo locale
     * @param port porta, 0 per assegnazione automatica nei test
     * @param maxClients massimo numero di client contemporanei
     * @param idleTimeout timeout di lettura in millisecondi, positivo
     * @throws IOException se non e possibile aprire la porta
     */
    public ServerTK(String host, int port, int maxClients, int idleTimeout) throws IOException {
        this(host, port, maxClients, idleTimeout, null);
    }

    /**
     * @param host interfaccia di ascolto
     * @param port porta
     * @param maxClients massimo client
     * @param idleTimeout timeout inattivita
     * @param autenticazione servizio JDBC; null solo per la modalita diagnostica solo rete
     * @throws IOException se l'ascolto non puo essere aperto
     */
    public ServerTK(String host, int port, int maxClients, int idleTimeout, ServizioAutenticazione autenticazione) throws IOException {
        this(host, port, maxClients, idleTimeout, autenticazione, null);
    }

    /** Crea il server con servizi autentici indipendenti dal trasporto. */
    public ServerTK(String host, int port, int maxClients, int idleTimeout,
            ServizioAutenticazione autenticazione, ServizioRicerca ricerca) throws IOException {
        this(host, port, maxClients, idleTimeout, autenticazione, ricerca, null);
    }

    /** Crea il server con consultazione completa dei ristoranti. */
    public ServerTK(String host, int port, int maxClients, int idleTimeout,
            ServizioAutenticazione autenticazione, ServizioRicerca ricerca, ServizioDettaglio dettaglio) throws IOException {
        this(host, port, maxClients, idleTimeout, autenticazione, ricerca, dettaglio, null);
    }

    /** Crea il server con registrazione e consultazione JDBC. */
    public ServerTK(String host, int port, int maxClients, int idleTimeout,
            ServizioAutenticazione autenticazione, ServizioRicerca ricerca, ServizioDettaglio dettaglio,
            ServizioRegistrazione registrazione) throws IOException {
        this(host, port, maxClients, idleTimeout, autenticazione, ricerca, dettaglio, registrazione, null);
    }

    /** Crea il server con operazioni sui preferiti personali dei clienti. */
    public ServerTK(String host, int port, int maxClients, int idleTimeout,
            ServizioAutenticazione autenticazione, ServizioRicerca ricerca, ServizioDettaglio dettaglio,
            ServizioRegistrazione registrazione, ServizioPreferiti preferiti) throws IOException {
        this(host, port, maxClients, idleTimeout, autenticazione, ricerca, dettaglio, registrazione, preferiti, null);
    }

    /** Crea il server con servizi di lettura e scrittura delle recensioni personali. */
    public ServerTK(String host, int port, int maxClients, int idleTimeout,
            ServizioAutenticazione autenticazione, ServizioRicerca ricerca, ServizioDettaglio dettaglio,
            ServizioRegistrazione registrazione, ServizioPreferiti preferiti, ServizioRecensioni recensioni) throws IOException {
        if (maxClients <= 0 || idleTimeout <= 0) throw new IllegalArgumentException("Limiti non validi");
        this.idleTimeout = idleTimeout;
        this.autenticazione = autenticazione;
        this.ricerca = ricerca;
        this.dettaglio = dettaglio;
        this.registrazione = registrazione;
        this.preferiti = preferiti;
        this.recensioni = recensioni;
        listener = new ServerSocket();
        try {
            listener.bind(new InetSocketAddress(host, port));
        } catch (IOException | RuntimeException e) {
            listener.close();
            throw e;
        }
        workers = new ThreadPoolExecutor(maxClients, maxClients, 0, TimeUnit.MILLISECONDS,
                new SynchronousQueue<>(), new ThreadPoolExecutor.AbortPolicy());
    }

    /** @return porta effettiva di ascolto */
    public int getPorta() { return listener.getLocalPort(); }

    /**
     * Accetta connessioni fino alla chiusura del server.
     * @throws IOException per errori dell'ascolto
     */
    public void esegui() throws IOException {
        try {
            while (!closed.get()) {
                Socket socket;
                try {
                    socket = listener.accept();
                } catch (SocketException e) {
                    if (closed.get()) break;
                    throw e;
                }
                clients.add(socket);
                if (closed.get()) {
                    chiudiClient(socket);
                    break;
                }
                try {
                    workers.execute(() -> gestisci(socket));
                } catch (RejectedExecutionException e) {
                    try {
                        ProtocolloCollegamento.scrivi(socket.getOutputStream(), "ERROR SERVER_OCCUPATO");
                    } catch (IOException ignored) {
                        // Il peer potrebbe essersi gia disconnesso.
                    } finally {
                        chiudiClient(socket);
                    }
                }
            }
        } finally {
            close();
        }
    }

    private void gestisci(Socket socket) {
        SessioneClient sessione = new SessioneClient(autenticazione, ricerca, dettaglio, registrazione, preferiti, recensioni);
        try {
            socket.setSoTimeout(idleTimeout);
            socket.setTcpNoDelay(true);
            var input = new java.io.BufferedInputStream(socket.getInputStream());
            String request;
            while (!closed.get() && (request = ProtocolloCollegamento.leggi(input)) != null) {
                if (request.startsWith("TK1\t")) {
                    for (String response : sessione.risposte(request, input)) ProtocolloCollegamento.scrivi(socket.getOutputStream(), response);
                    continue;
                }
                switch (request) {
                    case "PING" -> ProtocolloCollegamento.scrivi(socket.getOutputStream(), "PONG");
                    case "QUIT" -> {
                        ProtocolloCollegamento.scrivi(socket.getOutputStream(), "BYE");
                        return;
                    }
                    default -> ProtocolloCollegamento.scrivi(socket.getOutputStream(), "ERROR COMANDO_NON_SUPPORTATO");
                }
            }
        } catch (SocketTimeoutException e) {
            inviaErrore(socket, "ERROR TIMEOUT");
        } catch (IOException e) {
            inviaErrore(socket, "ERROR COLLEGAMENTO");
        } finally {
            sessione.invalida();
            chiudiClient(socket);
        }
    }

    private void inviaErrore(Socket socket, String message) {
        if (closed.get()) return;
        try {
            ProtocolloCollegamento.scrivi(socket.getOutputStream(), message);
        } catch (IOException ignored) { }
    }

    private void chiudiClient(Socket socket) {
        try { socket.close(); } catch (IOException ignored) { }
        clients.remove(socket);
    }

    /** Chiude l'ascolto e i socket attivi, sbloccando anche i worker in lettura. */
    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) return;
        try { listener.close(); } catch (IOException ignored) { }
        clients.forEach(this::chiudiClient);
        workers.shutdownNow();
    }

    /**
     * Avvio da terminale. Arresto tramite Ctrl+C.
     * @param args porta e indirizzo facoltativi; --solo-rete esclude il database
     */
    public static void main(String[] args) {
        try {
            boolean soloRete = java.util.Arrays.asList(args).contains("--solo-rete");
            String[] positional = java.util.Arrays.stream(args).filter(a -> !a.equals("--solo-rete")).toArray(String[]::new);
            if (positional.length > 2) throw new IllegalArgumentException("Uso: ServerTK [porta] [indirizzo] [--solo-rete]");
            int port = positional.length > 0 ? Integer.parseInt(positional[0]) : ProtocolloCollegamento.PORTA;
            String host = positional.length > 1 ? positional[1] : "127.0.0.1";
            ServizioAutenticazione auth = null;
            ServizioRicerca search = null;
            ServizioDettaglio detail = null;
            ServizioRegistrazione registration = null;
            ServizioPreferiti favorites = null;
            ServizioRecensioni reviews = null;
            if (!soloRete) {
                ConfigurazioneDatabase config = Terminale.database();
                try (var connection = config.apriConnessione();
                     var statement = connection.prepareStatement("SELECT id_utente FROM utenti LIMIT 1")) {
                    statement.executeQuery().close();
                }
                auth = new AutenticazioneJdbc(config);
                search = new RicercaJdbc(config);
                detail = new DettaglioJdbc(config);
                registration = new RegistrazioneJdbc(config);
                favorites = new PreferitiJdbc(config);
                reviews = new RecensioniJdbc(config);
                System.out.println("Collegamento PostgreSQL verificato.");
            }
            try (ServerTK server = new ServerTK(host, port, 16, 60_000, auth, search, detail, registration, favorites, reviews)) {
                Runtime.getRuntime().addShutdownHook(new Thread(server::close, "server-shutdown"));
                System.out.println("ServerTK in ascolto su " + host + ":" + server.getPorta());
                System.out.println((soloRete ? "Modalita solo rete." : "Login JDBC attivo.") + " Ctrl+C per terminare.");
                server.esegui();
            }
        } catch (java.sql.SQLException e) {
            System.err.println("Avvio server non riuscito: verificare database, schema, driver JDBC e credenziali.");
            System.exit(1);
        } catch (IOException | IllegalArgumentException e) {
            System.err.println("Avvio server non riuscito: " + e.getMessage());
            System.exit(1);
        }
    }
}
