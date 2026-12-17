package theknife.service;

import java.sql.SQLException;
import java.util.Locale;
import theknife.common.dto.DatiRegistrazione;
import theknife.database.ConfigurazioneDatabase;
import theknife.database.UtenteRepository;
import theknife.service.api.*;
import static theknife.service.api.ErroreServizio.Codice.*;

/** Registrazione reale, senza pre-controllo dei duplicati: decide il vincolo UNIQUE del DB. */
public final class RegistrazioneJdbc implements ServizioRegistrazione {
    private final ServizioUtenti servizio;
    public RegistrazioneJdbc(ConfigurazioneDatabase config) {
        servizio = new ServizioUtenti(new UtenteRepository(config));
    }

    @Override public int registra(DatiRegistrazione dati) throws ErroreServizio {
        try {
            if (dati == null) throw new IllegalArgumentException("Dati di registrazione mancanti.");
            dati.valida();
        } catch (IllegalArgumentException e) { throw new ErroreServizio(DATI_NON_VALIDI, e.getMessage()); }
        try {
            int id = servizio.registraUtente(dati.nome().strip(), dati.cognome().strip(), dati.domicilio().strip(),
                    dati.username().strip(), dati.password(), dati.ruolo().name().toLowerCase(Locale.ROOT), dati.dataNascita());
            if (id <= 0) throw new ErroreServizio(SERVIZIO_NON_DISPONIBILE, "Ruolo non configurato nel database");
            return id;
        } catch (SQLException e) {
            if ("23505".equals(e.getSQLState())) throw new ErroreServizio(CONFLITTO, "Username gia utilizzato");
            boolean unavailable = e.getSQLState() != null && (e.getSQLState().startsWith("08") || e.getSQLState().equals("57014"));
            throw new ErroreServizio(unavailable ? SERVIZIO_NON_DISPONIBILE : ERRORE_INTERNO,
                    unavailable ? "Registrazione temporaneamente non disponibile" : "Errore del servizio registrazione");
        }
    }
}
