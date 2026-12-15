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

/** Primo server TCP: collegamento concorrente, senza autenticazione o accesso ai dati. */
public final class ServerTK implements AutoCloseable {
    private final ServerSocket listener;
    private final ThreadPoolExecutor workers;
    private final Set<Socket> clients = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean closed = new AtomicBoolean();
    private final int idleTimeout;

    /**
     * Prepara il server. Ogni connessione occupa al massimo un worker.
     * @param host interfaccia di ascolto, 127.0.0.1 per solo locale
     * @param port porta, 0 per assegnazione automatica nei test
     * @param maxClients massimo numero di client contemporanei
     * @param idleTimeout timeout di lettura in millisecondi, positivo
     * @throws IOException se non e possibile aprire la porta
     */
    public ServerTK(String host, int port, int maxClients, int idleTimeout) throws IOException {
        if (maxClients <= 0 || idleTimeout <= 0) throw new IllegalArgumentException("Limiti non validi");
        this.idleTimeout = idleTimeout;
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
        try {
            socket.setSoTimeout(idleTimeout);
            String request;
            while (!closed.get() && (request = ProtocolloCollegamento.leggi(socket.getInputStream())) != null) {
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
     * @param args porta facoltativa e indirizzo di ascolto facoltativo
     */
    public static void main(String[] args) {
        try {
            if (args.length > 2) throw new IllegalArgumentException("Uso: ServerTK [porta] [indirizzo]");
            int port = args.length > 0 ? Integer.parseInt(args[0]) : ProtocolloCollegamento.PORTA;
            String host = args.length > 1 ? args[1] : "127.0.0.1";
            try (ServerTK server = new ServerTK(host, port, 16, 60_000)) {
                Runtime.getRuntime().addShutdownHook(new Thread(server::close, "server-shutdown"));
                System.out.println("ServerTK in ascolto su " + host + ":" + server.getPorta());
                System.out.println("Solo collegamento PING/QUIT. Nessun accesso al database. Ctrl+C per terminare.");
                server.esegui();
            }
        } catch (IOException | IllegalArgumentException e) {
            System.err.println("Avvio server non riuscito: " + e.getMessage());
            System.exit(1);
        }
    }
}
