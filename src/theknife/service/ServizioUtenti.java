
package theknife.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.SQLException;
import java.util.HexFormat;

import theknife.database.UtenteRepository;
import theknife.model.User;

/**
 * Gestisce la logica applicativa degli utenti
 * utilizzando il database PostgreSQL.
 */
public class ServizioUtenti {

    private final UtenteRepository repository;

    public ServizioUtenti(UtenteRepository repository) {
        this.repository = repository;
    }

    /**
     * Verifica se uno username è già utilizzato.
     */
    public boolean usernameEsistente(String username)
            throws SQLException {

        return repository.usernameEsistente(username);
    }

    
    /**
     * Registra un nuovo utente e restituisce
     * l'identificatore assegnato da PostgreSQL.
     *
     * @return ID utente, oppure 0 se la registrazione non riesce
     * @throws SQLException in caso di errore SQL
     */
    public int registraUtente(
            String nome,
            String cognome,
            String residenza,
            String username,
            String password,
            String ruolo) throws SQLException {

        String passwordHash = hashPassword(password);

        return repository.salvaUtenteConId(
            nome,
            cognome,
            username,
            passwordHash,
            residenza,
            ruolo
        );
    }


    /**
     * Autentica un utente e restituisce il suo profilo.
     */
    public User login(String username, String password)
            throws SQLException {

        String passwordHash = hashPassword(password);

        return repository.autenticaUtente(
            username, passwordHash
        );
    }

    /**
     * Calcola l'hash SHA-256 della password.
     * Compatibile con il sistema della Parte A.
     */
    private String hashPassword(String password) {

        try {
            MessageDigest digest =
                MessageDigest.getInstance("SHA-256");

            byte[] hash = digest.digest(
                password.getBytes(StandardCharsets.UTF_8)
            );

            return HexFormat.of().formatHex(hash);

        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(
                "Algoritmo SHA-256 non disponibile", e
            );
        }
    }
}