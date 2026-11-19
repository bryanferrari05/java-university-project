
package theknife.service;

import java.sql.SQLException;
import java.util.Scanner;

import theknife.database.UtenteRepository;
import theknife.model.User;

/**
 * Test temporaneo del servizio utenti.
 */
public class TestServizioUtenti {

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

            ServizioUtenti servizio = new ServizioUtenti(repository);

            
            String username = "cliente_id_test";
            String password = "Test123!";

            // Test 1: verifica username prima della registrazione
            if (!servizio.usernameEsistente(username)) {

                int idRegistrato = servizio.registraUtente(
                    "Luigi",
                    "Verdi",
                    "Milano",
                    username,
                    password,
                    "cliente"
                );

                System.out.println(
                    "Registrazione riuscita: " + idRegistrato
                );

            } else {
                System.out.println(
                    "Utente già registrato, salto la registrazione."
                );
            }

            // Test 2: login corretto
            User utente = servizio.login(username, password);

            if (utente != null) {
                System.out.println("Login riuscito!");
                System.out.println("ID PostgreSQL: " + utente.getIdUtente());
                System.out.println("Nome: " + utente.getNome());
                System.out.println("Cognome: " + utente.getCognome());
                System.out.println("Ruolo: " + utente.getRuolo());
                System.out.println("Residenza: " + utente.getResidenza());
            } else {
                System.out.println("Login fallito!");
            }

            // Test 3: login con password sbagliata
            User utenteErrato = servizio.login(
                username, "PasswordSbagliata"
            );

            System.out.println(
                "Login con password errata: "
                + (utenteErrato != null)
            );

        } catch (SQLException e) {
            System.err.println(
                "Errore database: " + e.getMessage()
            );
        }
    }
}