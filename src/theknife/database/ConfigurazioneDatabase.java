package theknife.database;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

/** Configurazione del solo server; la password non compare nella rappresentazione testuale. */
public record ConfigurazioneDatabase(String host, int porta, String nome, String username, String password) {
    public ConfigurazioneDatabase {
        if (host == null || !host.matches("[A-Za-z0-9._-]+") || porta < 1 || porta > 65535
                || nome == null || !nome.matches("[A-Za-z_][A-Za-z0-9_]{0,62}")
                || username == null || username.isBlank() || password == null) {
            throw new IllegalArgumentException("Configurazione PostgreSQL non valida");
        }
    }

    /** @return una connessione indipendente con timeout di rete finiti
     * @throws SQLException se PostgreSQL non e raggiungibile o le credenziali sono errate */
    public Connection apriConnessione() throws SQLException {
        Properties properties = new Properties();
        properties.setProperty("user", username);
        properties.setProperty("password", password);
        properties.setProperty("connectTimeout", "5");
        properties.setProperty("socketTimeout", "10");
        return DriverManager.getConnection("jdbc:postgresql://" + host + ":" + porta + "/" + nome, properties);
    }

    @Override public String toString() { return "PostgreSQL " + host + ":" + porta + "/" + nome; }
}
