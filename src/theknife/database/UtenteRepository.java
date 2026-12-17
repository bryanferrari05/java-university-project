
package theknife.database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import theknife.model.User;

/**
 * Gestisce l'accesso ai dati degli utenti
 * nel database PostgreSQL di TheKnife.
 */
public class UtenteRepository {

    private final ConfigurazioneDatabase config;

    public UtenteRepository(
            String host,
            String usernameDB,
            String passwordDB) {

        this(new ConfigurazioneDatabase(host == null || host.isBlank() ? "localhost" : host, 5432, "dbTK", usernameDB, passwordDB));
    }

    /** @param config configurazione PostgreSQL indipendente per ogni operazione */
    public UtenteRepository(ConfigurazioneDatabase config) { this.config = java.util.Objects.requireNonNull(config); }

    /**
     * Verifica se uno username è già registrato.
     *
     * @param username username da cercare
     * @return true se esiste, false altrimenti
     * @throws SQLException in caso di errore SQL
     */
    public boolean usernameEsistente(String username) throws SQLException {

        
        String sql = "SELECT 1 FROM utenti WHERE LOWER(username) = LOWER(?)";


        try (Connection conn = config.apriConnessione();
             PreparedStatement stmt =
                 conn.prepareStatement(sql)) {

            stmt.setString(1, username);

            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next();
            }
        }
    }


    /**
     * Registra un nuovo utente nel database PostgreSQL.
     *
     * @param nome nome dell'utente
     * @param cognome cognome dell'utente
     * @param username username scelto
     * @param passwordHash password già trasformata in hash
     * @param residenza città di residenza
     * @param ruolo cliente oppure ristoratore
     * @return true se la registrazione è riuscita
     * @throws SQLException in caso di errore SQL
     */
    public boolean salvaUtente(
            String nome,
            String cognome,
            String username,
            String passwordHash,
            String residenza,
            String ruolo) throws SQLException {

            String sql = """
                INSERT INTO utenti (
                    nome,
                    cognome,
                    username,
                    password_hash,
                    residenza,
                    id_ruolo
                )
            SELECT ?, ?, ?, ?, ?, id_ruolo
            FROM ruoli
            WHERE nome_ruolo = ?
            """;

            try (Connection conn = config.apriConnessione();
                PreparedStatement stmt =
                    conn.prepareStatement(sql)) {

                stmt.setString(1, nome);
                stmt.setString(2, cognome);
                stmt.setString(3, username);
                stmt.setString(4, passwordHash);
                stmt.setString(5, residenza);
                stmt.setString(6, ruolo);

                return stmt.executeUpdate() == 1;
            }
    }


    /**
     * Registra un utente e restituisce il suo ID PostgreSQL.
     *
     * @param nome nome dell'utente
     * @param cognome cognome dell'utente
     * @param username username scelto
     * @param passwordHash hash della password
     * @param residenza residenza dell'utente
     * @param ruolo cliente oppure ristoratore
     * @return ID assegnato oppure 0 se il ruolo non esiste
     * @throws SQLException in caso di errore SQL
     */
    public int salvaUtenteConId(
            String nome,
            String cognome,
            String username,
            String passwordHash,
            String residenza,
            String ruolo) throws SQLException {
        return salvaUtenteConId(nome, cognome, username, passwordHash, residenza, ruolo, null);
    }

    /** Inserimento atomico con data di nascita opzionale; il vincolo UNIQUE protegge gli accessi concorrenti. */
    public int salvaUtenteConId(String nome, String cognome, String username, String passwordHash,
            String residenza, String ruolo, LocalDate dataNascita) throws SQLException {

        String sql = """
            INSERT INTO utenti (
                nome,
                cognome,
                username,
                password_hash,
                residenza,
                data_nascita,
                id_ruolo
            )
            SELECT ?, ?, ?, ?, ?, ?, id_ruolo
            FROM ruoli
            WHERE nome_ruolo = ?
            RETURNING id_utente
            """;

        try (Connection conn =
                config.apriConnessione();
            PreparedStatement stmt =
                conn.prepareStatement(sql)) {

            stmt.setString(1, nome);
            stmt.setString(2, cognome);
            stmt.setString(3, username);
            stmt.setString(4, passwordHash);
            stmt.setString(5, residenza);
            stmt.setObject(6, dataNascita, java.sql.Types.DATE);
            stmt.setString(7, ruolo);
            stmt.setQueryTimeout(4);

            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt("id_utente");
                }
            }
        }

        return 0;
    }

    /** Dati interni al solo server: il modello restituito non contiene password o hash. */
    public record CredenzialiUtente(User utente, String passwordHash) {
        @Override public String toString() { return "CredenzialiUtente[passwordHash=<omesso>]"; }
    }

    /** Carica il formato hash per la verifica applicativa, fuori dalla connessione JDBC. */
    public CredenzialiUtente caricaCredenziali(String username) throws SQLException {
        String sql = """
                SELECT u.id_utente,u.username,u.nome,u.cognome,u.residenza,u.password_hash,r.nome_ruolo
                FROM utenti u JOIN ruoli r ON u.id_ruolo=r.id_ruolo
                WHERE LOWER(u.username)=LOWER(?)
                """;
        try (var conn = config.apriConnessione(); var stmt = conn.prepareStatement(sql)) {
            stmt.setQueryTimeout(4);
            stmt.setString(1, username);
            try (var rs = stmt.executeQuery()) {
                if (!rs.next()) return null;
                return new CredenzialiUtente(new User(rs.getInt("id_utente"), rs.getString("username"), null,
                        rs.getString("nome"), rs.getString("cognome"), rs.getString("nome_ruolo"), rs.getString("residenza")),
                        rs.getString("password_hash"));
            }
        }
    }



    /**
     * Verifica le credenziali di accesso di un utente.
     *
     * @param username username inserito
     * @param passwordHash hash della password inserita
     * @return true se le credenziali sono corrette
     * @throws SQLException in caso di errore SQL
     */
    public boolean verificaCredenziali(String username, String passwordHash) throws SQLException {

        String sql = """
            SELECT 1
            FROM utenti
            WHERE LOWER(username) = LOWER(?)
            AND password_hash = ?
            """;

        try (Connection conn = config.apriConnessione();
            PreparedStatement stmt =
                conn.prepareStatement(sql)) {

            stmt.setString(1, username);
            stmt.setString(2, passwordHash);

            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next();
            }
        }
    }


    /**
     * Autentica un utente e restituisce i suoi dati.
     *
     * @param username username dell'utente
     * @param passwordHash hash della password
     * @return utente autenticato oppure null
     * @throws SQLException in caso di errore SQL
     */
    public User autenticaUtente(String username, String passwordHash) throws SQLException {

        String sql = """
            SELECT
                u.id_utente,
                u.username,
                u.nome,
                u.cognome,
                u.residenza,
                r.nome_ruolo
            FROM utenti u
            JOIN ruoli r ON u.id_ruolo = r.id_ruolo
            WHERE LOWER(u.username) = LOWER(?)
            AND u.password_hash = ?
            """;

        try (Connection conn = config.apriConnessione();
            PreparedStatement stmt =
                conn.prepareStatement(sql)) {

            stmt.setString(1, username);
            stmt.setString(2, passwordHash);

            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return new User(
                        rs.getInt("id_utente"),
                        rs.getString("username"),
                        null,
                        rs.getString("nome"),
                        rs.getString("cognome"),
                        rs.getString("nome_ruolo"),
                        rs.getString("residenza")
                    );
                }
            }
        }

        return null;
    }
}
