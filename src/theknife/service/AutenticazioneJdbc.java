package theknife.service;

import java.sql.SQLException;
import java.util.Locale;
import theknife.database.ConfigurazioneDatabase;
import theknife.database.UtenteRepository;
import theknife.model.User;
import theknife.common.dto.ProfiloUtente;
import theknife.service.api.ErroreServizio;
import theknife.service.api.ServizioAutenticazione;
import static theknife.service.api.ErroreServizio.Codice.*;

/** Adatta il servizio utenti JDBC al contratto del server, senza conservare sessioni. */
public final class AutenticazioneJdbc implements ServizioAutenticazione {
    private final ServizioUtenti servizio;
    public AutenticazioneJdbc(ConfigurazioneDatabase config) {
        servizio = new ServizioUtenti(new UtenteRepository(config));
    }

    @Override public ProfiloUtente login(String username, String password) throws ErroreServizio {
        if (username == null || username.isBlank() || username.length() > 100
                || password == null || password.isBlank() || password.length() > 1024) {
            throw new ErroreServizio(DATI_NON_VALIDI, "Username o password mancanti o troppo lunghi");
        }
        try {
            User user = servizio.login(username.strip(), password);
            if (user == null) throw new ErroreServizio(CREDENZIALI_NON_VALIDE, "Credenziali non valide");
            ProfiloUtente.Ruolo role;
            try { role = ProfiloUtente.Ruolo.valueOf(user.getRuolo().toUpperCase(Locale.ROOT)); }
            catch (RuntimeException e) { throw new ErroreServizio(ERRORE_INTERNO, "Profilo utente non valido"); }
            return new ProfiloUtente(user.getIdUtente(), user.getUsername(), user.getNome(),
                    user.getCognome(), role, user.getResidenza());
        } catch (SQLException e) {
            boolean unavailable = e.getSQLState() != null && (e.getSQLState().startsWith("08") || e.getSQLState().equals("57014"));
            throw new ErroreServizio(unavailable ? SERVIZIO_NON_DISPONIBILE : ERRORE_INTERNO,
                    unavailable ? "Database non disponibile" : "Errore del servizio utenti");
        }
    }
}
