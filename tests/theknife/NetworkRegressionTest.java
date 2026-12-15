package theknife;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.Socket;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import theknife.client.ClientTK;
import theknife.server.ServerTK;
import theknife.network.ProtocolloCollegamento;

/** Prove reali TCP su localhost e porte assegnate automaticamente, senza DB. */
public final class NetworkRegressionTest {
    private static int checks;

    public static void main(String[] args) throws Exception {
        try (Running running = new Running(8, 5_000);
             ClientTK first = new ClientTK("127.0.0.1", running.port());
             ClientTK second = new ClientTK("127.0.0.1", running.port())) {
            check(first.invia("PING").equals("PONG"), "Prima connessione");
            check(second.invia("PING").equals("PONG"), "Seconda connessione mentre la prima resta aperta");
            check(first.invia("SCONOSCIUTO").equals("ERROR COMANDO_NON_SUPPORTATO"), "Comando ignoto");
            check(first.invia("PING").equals("PONG"), "Connessione riutilizzabile dopo errore applicativo");
            CompletableFuture<String> a = CompletableFuture.supplyAsync(() -> pingMany(first));
            CompletableFuture<String> b = CompletableFuture.supplyAsync(() -> pingMany(second));
            check(a.get(5, TimeUnit.SECONDS).equals("OK") && b.get(5, TimeUnit.SECONDS).equals("OK"), "Richieste concorrenti ripetute");
            check(first.invia("QUIT").equals("BYE"), "Chiusura concordata");
            check(second.invia("PING").equals("PONG"), "Un client esce e l'altro continua");

            try (Socket malformed = raw(running.port())) {
                malformed.getOutputStream().write(("X".repeat(ProtocolloCollegamento.MAX_BYTES + 1) + "\n").getBytes(StandardCharsets.UTF_8));
                check(ProtocolloCollegamento.leggi(malformed.getInputStream()).equals("ERROR COLLEGAMENTO"), "Limite messaggi");
            }
            try (Socket fragmented = raw(running.port())) {
                fragmented.getOutputStream().write("PI".getBytes(StandardCharsets.UTF_8));
                fragmented.getOutputStream().write("NG\r\nPING\n".getBytes(StandardCharsets.UTF_8));
                check(ProtocolloCollegamento.leggi(fragmented.getInputStream()).equals("PONG"), "Frammentazione e CRLF");
                check(ProtocolloCollegamento.leggi(fragmented.getInputStream()).equals("PONG"), "Due messaggi nello stesso invio");
            }
            try (Socket abruptlyClosed = raw(running.port())) {
                abruptlyClosed.getOutputStream().write('P');
            }
            check(second.invia("PING").equals("PONG"), "Disconnessione incompleta non arresta il server");
        }

        try (Running running = new Running(1, 5_000);
             ClientTK busy = new ClientTK("127.0.0.1", running.port())) {
            check(busy.invia("PING").equals("PONG"), "Worker occupato");
            try (Socket rejected = raw(running.port())) {
                check(ProtocolloCollegamento.leggi(rejected.getInputStream()).equals("ERROR SERVER_OCCUPATO"), "Saturazione gestita");
            }
            running.server.close();
            try {
                busy.invia("PING");
                throw new AssertionError("Attesa chiusura del socket");
            } catch (IOException expected) { checks++; }
        }
        try (Running running = new Running(1, 200); Socket idle = raw(running.port())) {
            check(ProtocolloCollegamento.leggi(idle.getInputStream()).equals("ERROR TIMEOUT"), "Timeout del client inattivo");
            check(ProtocolloCollegamento.leggi(idle.getInputStream()) == null, "Timeout chiude la connessione");
        }
        try {
            ProtocolloCollegamento.leggi(new ByteArrayInputStream("PING".getBytes(StandardCharsets.UTF_8)));
            throw new AssertionError("Atteso errore EOF incompleto");
        } catch (IOException expected) { checks++; }
        int unused;
        try (ServerSocket free = new ServerSocket(0)) { unused = free.getLocalPort(); }
        try {
            new ClientTK("127.0.0.1", unused).close();
            throw new AssertionError("Atteso errore di connessione");
        } catch (IOException expected) { checks++; }
        System.out.println("Rete: " + checks + " verifiche superate, inclusi 100 PING concorrenti.");
    }

    private static String pingMany(ClientTK client) {
        try {
            for (int i = 0; i < 50; i++) if (!client.invia("PING").equals("PONG")) return "ERRORE";
            return "OK";
        } catch (IOException e) { throw new RuntimeException(e); }
    }

    private static Socket raw(int port) throws IOException {
        Socket socket = new Socket("127.0.0.1", port);
        socket.setSoTimeout(3_000);
        return socket;
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        checks++;
    }

    private static final class Running implements AutoCloseable {
        final ServerTK server;
        final Thread thread;
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        Running(int max, int timeout) throws IOException {
            server = new ServerTK("127.0.0.1", 0, max, timeout);
            thread = new Thread(() -> {
                try { server.esegui(); } catch (Throwable e) { failure.set(e); }
            }, "test-accept-loop");
            thread.start();
        }
        int port() { return server.getPorta(); }
        public void close() throws Exception {
            server.close();
            thread.join(3_000);
            check(!thread.isAlive(), "Arresto dell'ascolto");
            if (failure.get() != null) throw new AssertionError("Errore del server", failure.get());
        }
    }
}
