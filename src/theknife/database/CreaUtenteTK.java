package theknife.database;

import java.sql.SQLException;
import theknife.service.ServizioUtenti;
import theknife.utils.Terminale;

/** Crea esplicitamente un account applicativo nel DB scelto, senza password predefinite. */
public final class CreaUtenteTK {
    private CreaUtenteTK() { }
    public static void main(String[] args) {
        try {
            ConfigurazioneDatabase config = Terminale.database();
            String nome = campo("Nome", 100), cognome = campo("Cognome", 100);
            String domicilio = campo("Domicilio", 150), username = campo("Username applicativo", 100);
            String ruolo = Terminale.chiedi("Ruolo: cliente oppure ristoratore", "cliente");
            if (!ruolo.equals("cliente") && !ruolo.equals("ristoratore")) throw new IllegalArgumentException("Ruolo non valido");
            String password = Terminale.password("Password applicativa");
            String conferma = Terminale.password("Conferma password applicativa");
            if (password.isBlank() || password.length() > 1024 || !password.equals(conferma)) {
                throw new IllegalArgumentException("Password mancanti, troppo lunghe o non coincidenti");
            }
            int id = new ServizioUtenti(new UtenteRepository(config))
                    .registraUtente(nome, cognome, domicilio, username, password, ruolo);
            if (id <= 0) throw new IllegalArgumentException("Ruolo non configurato nel database");
            System.out.println("Account creato. ID: " + id + " | Ruolo: " + ruolo);
        } catch (SQLException e) {
            System.err.println("23505".equals(e.getSQLState()) ? "Username gia utilizzato" : "Creazione fallita: verificare DB, schema e credenziali");
            System.exit(1);
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage());
            System.exit(1);
        }
    }
    private static String campo(String label, int max) {
        String value = Terminale.chiedi(label, "");
        if (value.isBlank() || value.length() > max) throw new IllegalArgumentException(label + ": valore mancante o troppo lungo");
        return value;
    }
}
