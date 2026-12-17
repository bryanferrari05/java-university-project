package theknife.client;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import theknife.network.ProtocolloCollegamento;
import theknife.network.ProtocolloAutenticazione;
import theknife.network.ProtocolloRicerca;
import theknife.network.ProtocolloDettaglio;
import theknife.network.ProtocolloRegistrazione;
import theknife.network.ProtocolloPreferiti;
import theknife.network.ProtocolloRecensioni;
import theknife.common.dto.DatiRecensione;
import theknife.common.dto.RecensionePersonale;
import theknife.common.dto.VersioneRecensione;
import theknife.common.dto.DatiRegistrazione;
import theknife.common.dto.RistoranteDettaglio;
import theknife.common.dto.FiltriRicerca;
import theknife.common.dto.RistoranteSintesi;
import java.util.List;
import java.util.ArrayList;
import theknife.common.dto.ProfiloUtente;
import theknife.service.api.ErroreServizio;
import theknife.utils.Terminale;

/** Client TCP da terminale, separato dalla GUI CSV esistente. */
public final class ClientTK implements AutoCloseable {
    private final Socket socket;
    private final java.io.InputStream input;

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
            socket.setTcpNoDelay(true);
            input = new java.io.BufferedInputStream(socket.getInputStream());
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
        if (comando != null && (ProtocolloRecensioni.eScrittura(comando) || comando.equals("TK1\tMY_REVIEWS") || comando.startsWith("TK1\tMY_REVIEWS\t"))) {
            throw new IllegalArgumentException("Usare le operazioni dedicate alle recensioni");
        }
        if (comando != null && (comando.equals("TK1\tSEARCH") || comando.startsWith("TK1\tSEARCH\t"))) {
            throw new IllegalArgumentException("Usare cerca() per leggere tutti i risultati");
        }
        if (comando != null && (comando.equals("TK1\tDETAIL") || comando.startsWith("TK1\tDETAIL\t"))) {
            throw new IllegalArgumentException("Usare dettaglio() per leggere la risposta completa");
        }
        if (comando != null && (comando.equals("TK1\tFAVORITES") || comando.startsWith("TK1\tFAVORITES\t"))) {
            throw new IllegalArgumentException("Usare preferiti() per leggere tutti i risultati");
        }
        return scambia(comando);
    }

    private synchronized String scambia(String comando) throws IOException {
        try {
            ProtocolloCollegamento.scrivi(socket.getOutputStream(), comando);
            String response = ProtocolloCollegamento.leggi(input);
            if (response == null) throw new IOException("Il server ha chiuso la connessione");
            if ("BYE".equals(response)) close();
            return response;
        } catch (IOException e) {
            close();
            throw e;
        }
    }

    /** @return profilo autenticato
     * @param username username applicativo
     * @param password password applicativa
     * @throws IOException per guasto di rete
     * @throws ErroreServizio per esito negativo del login */
    public ProfiloUtente login(String username, String password) throws IOException, ErroreServizio {
        return profiloRisposta(richiesta(ProtocolloAutenticazione.login(username, password)), "LOGIN");
    }

    /** Crea un account senza effettuare il login; ritorna soltanto l'ID assegnato. */
    public int registra(DatiRegistrazione dati) throws IOException, ErroreServizio {
        try {
            if (dati == null) throw new IllegalArgumentException("Dati di registrazione mancanti.");
            dati.valida();
        } catch (IllegalArgumentException e) { throw new ErroreServizio(ErroreServizio.Codice.DATI_NON_VALIDI, e.getMessage()); }
        String response = richiesta(ProtocolloRegistrazione.richiesta(dati));
        try { return ProtocolloRegistrazione.identificatore(response); }
        catch (IllegalArgumentException e) { close(); throw new IOException("Risposta registrazione non valida"); }
    }

    /** @return profilo della sessione corrente
     * @throws IOException per guasto di rete
     * @throws ErroreServizio se non autenticato */
    public ProfiloUtente profilo() throws IOException, ErroreServizio {
        return profiloRisposta(richiesta("TK1\tME"), "ME");
    }

    /** Invalida solo la propria sessione, lasciando la connessione aperta.
     * @throws IOException per guasto di rete
     * @throws ErroreServizio per errore applicativo */
    public void logout() throws IOException, ErroreServizio {
        if (!richiesta("TK1\tLOGOUT").equals("TK1\tOK\tLOGOUT")) {
            close();
            throw new IOException("Risposta logout non valida");
        }
    }

    private ProfiloUtente profiloRisposta(String response, String operation) throws IOException {
        try { return ProtocolloAutenticazione.leggiProfilo(response, operation); }
        catch (IllegalArgumentException e) { close(); throw new IOException("Risposta profilo non valida"); }
    }

    private String richiesta(String message) throws IOException, ErroreServizio {
        return controllaErrore(scambia(message));
    }
    private String controllaErrore(String response) throws IOException, ErroreServizio {
        if (response == null) { close(); throw new IOException("Il server ha chiuso la connessione"); }
        if (response.startsWith("TK1\tERROR\t")) {
            String[] parts = response.split("\t", -1);
            try {
                if (parts.length != 4) throw new IllegalArgumentException();
                throw new ErroreServizio(ErroreServizio.Codice.valueOf(parts[2]), ProtocolloAutenticazione.decodifica(parts[3]));
            } catch (IllegalArgumentException e) {
                close();
                throw new IOException("Risposta errore non valida");
            }
        }
        return response;
    }

    /** Lista personale letta per intero senza interleaving con heartbeat o scritture. */
    public synchronized List<RecensionePersonale> mieRecensioni() throws IOException, ErroreServizio {
        try { return ProtocolloRecensioni.leggiElenco(richiesta("TK1\tMY_REVIEWS"), input); }
        catch (IOException | IllegalArgumentException e) { close(); throw new IOException("Elenco recensioni interrotto o non valido"); }
    }
    public int inserisciRecensione(int idRistorante, DatiRecensione dati) throws IOException, ErroreServizio {
        String response = scriviRecensione(ProtocolloRecensioni.AGGIUNGI, idRistorante, null, dati);
        try { return ProtocolloRecensioni.idCreato(response); }
        catch (IllegalArgumentException e) { close(); throw new IOException("Risposta inserimento recensione non valida"); }
    }
    public void modificaRecensione(int id, String versione, DatiRecensione dati) throws IOException, ErroreServizio {
        confermaRecensione(scriviRecensione(ProtocolloRecensioni.MODIFICA, id, versione, dati), ProtocolloRecensioni.MODIFICA);
    }
    public void eliminaRecensione(int id, String versione) throws IOException, ErroreServizio {
        validaRecensione(id, versione, null, false);
        confermaRecensione(richiesta(ProtocolloRecensioni.eliminazione(id, versione)), ProtocolloRecensioni.ELIMINA);
    }
    private synchronized String scriviRecensione(String operation, int id, String versione, DatiRecensione dati) throws IOException, ErroreServizio {
        if (ProtocolloRecensioni.MODIFICA.equals(operation) && versione == null) throw new ErroreServizio(ErroreServizio.Codice.DATI_NON_VALIDI, "Versione della recensione mancante");
        validaRecensione(id, versione, dati, true);
        var lines = ProtocolloRecensioni.scrittura(operation, id, versione, dati);
        try {
            for (String line : lines) ProtocolloCollegamento.scrivi(socket.getOutputStream(), line);
            return controllaErrore(ProtocolloCollegamento.leggi(input));
        } catch (IOException | IllegalArgumentException e) {
            close(); throw new IOException("Scrittura recensione non confermata. Aggiorna le tue recensioni prima di riprovare.");
        }
    }
    private static void validaRecensione(int id, String versione, DatiRecensione dati, boolean scrittura) throws ErroreServizio {
        try {
            if (id <= 0) throw new IllegalArgumentException("Identificatore non valido");
            if (!scrittura || versione != null) VersioneRecensione.valida(versione);
            if (scrittura) {
                if (dati == null) throw new IllegalArgumentException("Dati della recensione mancanti");
                dati.valida();
            }
        } catch (IllegalArgumentException e) { throw new ErroreServizio(ErroreServizio.Codice.DATI_NON_VALIDI, e.getMessage()); }
    }
    private void confermaRecensione(String response, String operation) throws IOException {
        if (!ProtocolloRecensioni.conferma(operation).equals(response)) { close(); throw new IOException("Risposta recensione non valida"); }
    }

    /** Legge atomicamente intestazione e tutte le righe, senza interleaving con ME/heartbeat. */
    public synchronized List<RistoranteSintesi> cerca(FiltriRicerca filtri) throws IOException, ErroreServizio {
        return elenco(ProtocolloRicerca.richiesta(filtri), "SEARCH");
    }

    /** Elenco personale letto atomicamente rispetto a tutte le altre richieste. */
    public synchronized List<RistoranteSintesi> preferiti() throws IOException, ErroreServizio {
        return elenco("TK1\tFAVORITES", ProtocolloPreferiti.ELENCO);
    }

    private List<RistoranteSintesi> elenco(String message, String operation) throws IOException, ErroreServizio {
        try {
            int count = ProtocolloRicerca.conteggio(richiesta(message), operation);
            List<RistoranteSintesi> results = new ArrayList<>();
            for (int i = 0; i < count; i++) results.add(ProtocolloRicerca.ristorante(ProtocolloCollegamento.leggi(input)));
            return List.copyOf(results);
        } catch (IOException | IllegalArgumentException e) {
            close();
            throw new IOException("Risposta elenco ristoranti interrotta o non valida");
        }
    }

    /** @return true se il ristorante e stato aggiunto, false se gia salvato */
    public boolean aggiungiPreferito(int id) throws IOException, ErroreServizio { return modificaPreferito(ProtocolloPreferiti.AGGIUNGI, id); }
    /** @return true se rimosso, false se gia assente */
    public boolean rimuoviPreferito(int id) throws IOException, ErroreServizio { return modificaPreferito(ProtocolloPreferiti.RIMUOVI, id); }

    private boolean modificaPreferito(String operation, int id) throws IOException, ErroreServizio {
        if (id <= 0) throw new ErroreServizio(ErroreServizio.Codice.DATI_NON_VALIDI, "Identificatore ristorante non valido");
        String response = richiesta(ProtocolloPreferiti.richiesta(operation, id));
        try { return ProtocolloPreferiti.modificato(response, operation); }
        catch (IllegalArgumentException e) { close(); throw new IOException("Risposta preferiti non valida"); }
    }

    /** Legge l'intero dettaglio atomicamente rispetto a ricerca, login e heartbeat. */
    public synchronized RistoranteDettaglio dettaglio(int id) throws IOException, ErroreServizio {
        if (id <= 0) throw new ErroreServizio(ErroreServizio.Codice.DATI_NON_VALIDI, "Identificatore ristorante non valido");
        try {
            var result = ProtocolloDettaglio.leggi(richiesta(ProtocolloDettaglio.richiesta(id)), input);
            if (result.sintesi().id() != id) throw new IllegalArgumentException();
            return result;
        } catch (IOException | IllegalArgumentException e) {
            close();
            throw new IOException("Risposta dettaglio interrotta o non valida");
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
                System.out.println("Comandi: PING, LOGIN, ME, LOGOUT, QUIT (maiuscoli).");
                BufferedReader console = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
                String command;
                while ((command = System.console() == null ? console.readLine() : System.console().readLine("> ")) != null) {
                    try {
                        switch (command) {
                            case "LOGIN" -> mostra(client.login(Terminale.chiedi("Username applicativo", ""),
                                    Terminale.password("Password applicativa")));
                            case "ME" -> mostra(client.profilo());
                            case "LOGOUT" -> { client.logout(); System.out.println("Logout effettuato"); }
                            default -> {
                                String response = client.invia(command);
                                System.out.println(response);
                                if ("BYE".equals(response)) return;
                            }
                        }
                    } catch (ErroreServizio e) {
                        System.out.println(e.getCodice() + ": " + e.getMessage());
                    }
                }
            }
        } catch (IOException | IllegalArgumentException e) {
            System.err.println("Collegamento client non riuscito: " + e.getMessage());
            System.exit(1);
        }
    }

    private static void mostra(ProfiloUtente user) {
        System.out.println("Utente: " + user.username() + " | ID: " + user.id() + " | Ruolo: " + user.ruolo());
    }
}
