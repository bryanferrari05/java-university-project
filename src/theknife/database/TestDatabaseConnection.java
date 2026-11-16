
package theknife.database;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.sql.SQLException;
import java.util.Scanner;

/**
 * Test temporaneo della connessione JDBC a PostgreSQL.
 */
public class TestDatabaseConnection {

    public static void main(String[] args) {

        Scanner scanner = new Scanner(System.in);

        System.out.print("Host PostgreSQL [localhost]: ");
        String host = scanner.nextLine().trim();

        System.out.print("Username PostgreSQL: ");
        String username = scanner.nextLine().trim();

        System.out.print("Password PostgreSQL: ");
        String password = scanner.nextLine();

        String sql = "SELECT COUNT(*) FROM ristoranti";

        try (Connection conn = DatabaseConnection.getConnection(
                    host, username, password);
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {

            if (rs.next()) {
                System.out.println("Connessione riuscita!");
                System.out.println(
                    "Ristoranti presenti: " + rs.getInt(1)
                );
            }

        } catch (SQLException e) {
            System.err.println(
                "Errore PostgreSQL: " + e.getMessage()
            );
        }

        scanner.close();
    }
}
