package theknife.client;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import theknife.network.ProtocolloCollegamento;

/** Client TCP da terminale, separato dalla GUI CSV esistente. */
public final class ClientTK implements AutoCloseable {
    private final Socket socket;

    /**
     * Connette al server con timeout di connessione e risposta di cinque secondi.
     * @param host indirizzo del server Java
     * @param port porta del server Java
     * @throws IOException se il server non e raggiungibile
     */
    public ClientTK(String host, int port) throws IOException {
        socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(host, port), 5_000);
            socket.setSoTimeout(5_000);
        } catch (IOException | RuntimeException e) {
            socket.close();
            throw e;
        }
    }

    /**
     * Esegue una richiesta alla volta sulla singola connessione.
     * @param comando PING oppure QUIT; altri comandi ricevono un errore applicativo
     * @return risposta del server
     * @throws IOException per timeout, chiusura o errore di rete; il socket viene chiuso
     */
    public synchronized String invia(String comando) throws IOException {
        try {
            ProtocolloCollegamento.scrivi(socket.getOutputStream(), comando);
            String response = ProtocolloCollegamento.leggi(socket.getInputStream());
            if (response == null) throw new IOException("Il server ha chiuso la connessione");
            if ("BYE".equals(response)) close();
            return response;
        } catch (IOException e) {
            close();
            throw e;
        }
    }

    /** Chiude la connessione; puo sbloccare una richiesta in corso. */
    @Override
    public void close() throws IOException { socket.close(); }

    /** @param args host facoltativo e porta facoltativa */
    public static void main(String[] args) {
        try {
            if (args.length > 2) throw new IllegalArgumentException("Uso: ClientTK [host] [porta]");
            String host = args.length > 0 ? args[0] : "127.0.0.1";
            int port = args.length > 1 ? Integer.parseInt(args[1]) : ProtocolloCollegamento.PORTA;
            try (ClientTK client = new ClientTK(host, port)) {
                System.out.println("Collegato a " + host + ":" + port);
                System.out.println("PING -> " + client.invia("PING"));
                System.out.println("Scrivi PING per riprovare, QUIT per uscire (comandi maiuscoli).");
                BufferedReader console = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
                String command;
                while ((command = console.readLine()) != null) {
                    String response = client.invia(command);
                    System.out.println(response);
                    if ("BYE".equals(response)) break;
                }
            }
        } catch (IOException | IllegalArgumentException e) {
            System.err.println("Collegamento client non riuscito: " + e.getMessage());
            System.exit(1);
        }
    }
}
