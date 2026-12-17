
package theknife.service;

import java.sql.SQLException;
import java.time.LocalDate;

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
        return registraUtente(nome, cognome, residenza, username, password, ruolo, null);
    }

    /** Registra anche la data di nascita facoltativa, usando PBKDF2 con salt casuale. */
    public int registraUtente(String nome, String cognome, String residenza, String username,
            String password, String ruolo, LocalDate dataNascita) throws SQLException {
        return repository.salvaUtenteConId(nome, cognome, username, PasswordUtenti.crea(password),
                residenza, ruolo, dataNascita);
    }

    /**
     * Autentica un utente e restituisce il suo profilo.
     */
    public User login(String username, String password)
            throws SQLException {

        var credenziali = repository.caricaCredenziali(username);
        return credenziali != null && PasswordUtenti.verifica(password, credenziali.passwordHash())
                ? credenziali.utente() : null;
    }
}
