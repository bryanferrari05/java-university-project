
package theknife.database;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

/**
 * Gestisce la connessione al database PostgreSQL di TheKnife.
 */
public class DatabaseConnection {

    private static final String DB_NAME = "dbTK";
    private static final String DEFAULT_HOST = "localhost";
    private static final int PORT = 5432;

    /**
     * Apre una nuova connessione al database PostgreSQL.
     *
     * @param host indirizzo del server PostgreSQL
     * @param username username PostgreSQL
     * @param password password PostgreSQL
     * @return connessione JDBC
     * @throws SQLException se la connessione fallisce
     */
    public static Connection getConnection(
            String host,
            String username,
            String password) throws SQLException {

        String dbHost = (host == null || host.isBlank())
                ? DEFAULT_HOST
                : host;

        String url = "jdbc:postgresql://"
                + dbHost + ":" + PORT + "/" + DB_NAME;

        return DriverManager.getConnection(
                url, username, password);
    }
}
