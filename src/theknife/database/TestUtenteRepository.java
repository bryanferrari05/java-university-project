
package theknife.database;

import java.sql.SQLException;
import java.util.Scanner;

/**
 * Test del controllo username senza distinzione
 * tra lettere maiuscole e minuscole.
 */
public class TestUtenteRepository {

    public static void main(String[] args) {

        try (Scanner scanner = new Scanner(System.in)) {

            System.out.print("Host PostgreSQL [localhost]: ");
            String host = scanner.nextLine().trim();

            System.out.print("Username PostgreSQL: ");
            String usernameDB = scanner.nextLine().trim();

            System.out.print("Password PostgreSQL: ");
            String passwordDB = scanner.nextLine();

            UtenteRepository repository = new UtenteRepository(
                host, usernameDB, passwordDB
            );

            String[] usernames = {
                "utente_test",
                "UTENTE_TEST",
                "Utente_Test",
                "utente_inesistente"
            };

            for (String username : usernames) {
                System.out.println(
                    username + ": "
                    + repository.usernameEsistente(username)
                );
            }

        } catch (SQLException e) {
            System.err.println(
                "Errore database: " + e.getMessage()
            );
        }
    }
}