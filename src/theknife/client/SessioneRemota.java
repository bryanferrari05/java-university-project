package theknife.client;

import java.io.IOException;
import theknife.common.dto.ProfiloUtente;
import theknife.common.dto.DatiRegistrazione;
import theknife.common.dto.FiltriRicerca;
import theknife.common.dto.RistoranteSintesi;
import theknife.common.dto.RistoranteDettaglio;
import theknife.common.dto.DatiRecensione;
import theknife.common.dto.RecensionePersonale;
import java.util.List;
import theknife.service.api.ErroreServizio;

/** Connessione posseduta da una sola GUI, chiudibile anche durante un login in background. */
public final class SessioneRemota implements AutoCloseable {
    private final String host;
    private final int porta;
    private volatile ClientTK client;
    private volatile boolean chiusa;
    private volatile ProfiloUtente profilo;
    private volatile String luogoOspite = "";

    /** Crea la configurazione senza eseguire I/O. */
    public SessioneRemota(String host, int porta) {
        if (host == null || host.isBlank() || porta < 1 || porta > 65535) {
            throw new IllegalArgumentException("Indirizzo o porta del server non validi");
        }
        this.host = host.trim();
        this.porta = porta;
    }

    /** Connette e autentica. Chiamare fuori dal thread grafico.
     * @throws IOException per guasto o cancellazione
     * @throws ErroreServizio per esito negativo del login */
    public ProfiloUtente login(String username, String password) throws IOException, ErroreServizio {
        ClientTK connection = connetti();
        try {
            ProfiloUtente result = connection.login(username, password);
            synchronized (this) {
                if (chiusa) throw new IOException("Login annullato");
                profilo = result;
            }
            return result;
        } catch (IOException | ErroreServizio | RuntimeException e) {
            close();
            throw e;
        }
    }

    /** Tentativo di registrazione indipendente dal login; chiude sempre la propria connessione. */
    public int registra(DatiRegistrazione dati) throws IOException, ErroreServizio {
        try {
            int id = connetti().registra(dati);
            synchronized (this) {
                if (chiusa) throw new IOException("Registrazione interrotta");
            }
            return id;
        } finally { close(); }
    }

    /** Connette senza autenticazione: il luogo e usato per la ricerca iniziale della GUI. */
    public void ospite(String luogo) throws IOException {
        if (luogo == null || luogo.isBlank() || luogo.length() > 255) throw new IllegalArgumentException("Indica un luogo valido");
        connetti();
        luogoOspite = luogo.trim();
        try { ping(); } catch (IOException e) { close(); throw e; }
    }

    private ClientTK connetti() throws IOException {
        if (chiusa) throw new IOException("Sessione chiusa");
        ClientTK connection = new ClientTK(host, porta);
        synchronized (this) {
            if (chiusa || client != null) {
                connection.close();
                throw new IOException("Sessione non disponibile");
            }
            client = connection;
        }
        return connection;
    }

    public void ping() throws IOException {
        ClientTK connection = client;
        if (chiusa || connection == null || !connection.invia("PING").equals("PONG")) throw new IOException("Connessione non disponibile");
    }
    public String getLuogoIniziale() { return profilo == null ? luogoOspite : profilo.domicilio(); }
    public List<RistoranteSintesi> cerca(FiltriRicerca filtri) throws IOException, ErroreServizio {
        ClientTK connection = client;
        if (chiusa || connection == null) throw new IOException("Sessione chiusa");
        return connection.cerca(filtri);
    }

    /** Consultazione completa sulla connessione della GUI, fuori dal thread grafico. */
    public RistoranteDettaglio dettaglio(int id) throws IOException, ErroreServizio {
        ClientTK connection = client;
        if (chiusa || connection == null) throw new IOException("Sessione chiusa");
        return connection.dettaglio(id);
    }

    /** Preferiti del solo utente della connessione; nessun ID utente trasmesso. */
    public List<RistoranteSintesi> preferiti() throws IOException, ErroreServizio { return connessioneAttiva().preferiti(); }
    public boolean aggiungiPreferito(int id) throws IOException, ErroreServizio { return connessioneAttiva().aggiungiPreferito(id); }
    public boolean rimuoviPreferito(int id) throws IOException, ErroreServizio { return connessioneAttiva().rimuoviPreferito(id); }
    public List<RecensionePersonale> mieRecensioni() throws IOException, ErroreServizio { return connessioneAttiva().mieRecensioni(); }
    public int inserisciRecensione(int id, DatiRecensione dati) throws IOException, ErroreServizio { return connessioneAttiva().inserisciRecensione(id, dati); }
    public void modificaRecensione(int id, String versione, DatiRecensione dati) throws IOException, ErroreServizio { connessioneAttiva().modificaRecensione(id, versione, dati); }
    public void eliminaRecensione(int id, String versione) throws IOException, ErroreServizio { connessioneAttiva().eliminaRecensione(id, versione); }
    private ClientTK connessioneAttiva() throws IOException {
        ClientTK connection = client;
        if (chiusa || connection == null) throw new IOException("Sessione chiusa");
        return connection;
    }

    /** Verifica sul server che la sessione sia ancora autenticata. */
    public ProfiloUtente verifica() throws IOException, ErroreServizio {
        ClientTK connection = client;
        if (chiusa || connection == null) throw new IOException("Sessione chiusa");
        return connection.profilo();
    }

    /** Invalida sul server e chiude sempre il socket, anche se il server non risponde. */
    public void logout() throws IOException, ErroreServizio {
        try {
            ClientTK connection = client;
            if (!chiusa && connection != null) connection.logout();
        } finally { close(); }
    }

    public String getHost() { return host; }
    public int getPorta() { return porta; }
    public ProfiloUtente getProfilo() { return profilo; }
    public boolean isChiusa() { return chiusa; }

    /** Interrompe anche una lettura in corso; una connessione in apertura si chiude al suo ritorno. */
    @Override public void close() {
        ClientTK connection;
        synchronized (this) {
            chiusa = true;
            profilo = null;
            connection = client;
        }
        if (connection != null) {
            try { connection.close(); } catch (IOException ignored) { }
        }
    }
}
