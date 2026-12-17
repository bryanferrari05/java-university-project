package theknife.server;

import theknife.common.dto.ProfiloUtente;
import theknife.network.ProtocolloAutenticazione;
import theknife.service.api.ErroreServizio;
import theknife.service.api.ServizioAutenticazione;
import theknife.service.api.ServizioRicerca;
import theknife.network.ProtocolloRicerca;
import theknife.network.ProtocolloDettaglio;
import theknife.service.api.ServizioDettaglio;
import theknife.service.api.ServizioRegistrazione;
import theknife.network.ProtocolloRegistrazione;
import java.util.List;

/** Stato privato di un solo handler: non esiste un utente globale sul server. */
final class SessioneClient {
    private final ServizioAutenticazione autenticazione;
    private final ServizioRicerca ricerca;
    private final ServizioDettaglio dettaglio;
    private final ServizioRegistrazione registrazione;
    private ProfiloUtente utente;
    SessioneClient(ServizioAutenticazione autenticazione, ServizioRicerca ricerca, ServizioDettaglio dettaglio,
            ServizioRegistrazione registrazione) {
        this.autenticazione = autenticazione; this.ricerca = ricerca; this.dettaglio = dettaglio;
        this.registrazione = registrazione;
    }
    void invalida() { utente = null; }

    List<String> risposte(String message) {
        if (message.equals("TK1\tDETAIL") || message.startsWith("TK1\tDETAIL\t")) {
            try {
                int id = ProtocolloDettaglio.identificatore(message);
                if (dettaglio == null) throw new ErroreServizio(ErroreServizio.Codice.SERVIZIO_NON_DISPONIBILE, "Dettaglio non disponibile");
                return ProtocolloDettaglio.risposta(dettaglio.dettaglio(id, utente != null));
            } catch (IllegalArgumentException e) {
                return List.of(ProtocolloAutenticazione.errore("DATI_NON_VALIDI", "Richiesta non valida o dettaglio troppo ampio"));
            } catch (ErroreServizio e) {
                return List.of(ProtocolloAutenticazione.errore(e.getCodice().name(), e.getMessage()));
            } catch (RuntimeException e) {
                return List.of(ProtocolloAutenticazione.errore("ERRORE_INTERNO", "Errore del servizio dettaglio"));
            }
        }
        if (!message.equals("TK1\tSEARCH") && !message.startsWith("TK1\tSEARCH\t")) return List.of(rispondi(message));
        try {
            var filtri = ProtocolloRicerca.filtri(message);
            if (ricerca == null) throw new ErroreServizio(ErroreServizio.Codice.SERVIZIO_NON_DISPONIBILE, "Ricerca non disponibile");
            return ProtocolloRicerca.risposta(ricerca.cerca(filtri));
        } catch (IllegalArgumentException e) {
            return List.of(ProtocolloAutenticazione.errore("DATI_NON_VALIDI", "Richiesta ricerca non valida o troppo ampia"));
        } catch (ErroreServizio e) {
            return List.of(ProtocolloAutenticazione.errore(e.getCodice().name(), e.getMessage()));
        } catch (RuntimeException e) {
            return List.of(ProtocolloAutenticazione.errore("ERRORE_INTERNO", "Errore del servizio ricerca"));
        }
    }

    String rispondi(String message) {
        String[] parts = message.split("\t", -1);
        try {
            if (parts.length < 2 || !parts[0].equals("TK1")) throw new IllegalArgumentException();
            switch (parts[1]) {
                case "REGISTER":
                    if (utente != null) throw new ErroreServizio(ErroreServizio.Codice.ACCESSO_NEGATO, "Esci dalla sessione prima di registrare un account");
                    var dati = ProtocolloRegistrazione.dati(message);
                    if (registrazione == null) throw new ErroreServizio(ErroreServizio.Codice.SERVIZIO_NON_DISPONIBILE, "Registrazione non disponibile");
                    return ProtocolloRegistrazione.risposta(registrazione.registra(dati));
                case "LOGIN":
                    // Ogni tentativo sostituisce la sessione precedente; il fallimento lascia guest.
                    invalida();
                    if (parts.length != 4) throw new IllegalArgumentException();
                    String username = ProtocolloAutenticazione.decodifica(parts[2]);
                    String password = ProtocolloAutenticazione.decodifica(parts[3]);
                    if (autenticazione == null) {
                        throw new ErroreServizio(ErroreServizio.Codice.SERVIZIO_NON_DISPONIBILE, "Server avviato in modalita solo rete");
                    }
                    utente = autenticazione.login(username, password);
                    return ProtocolloAutenticazione.profilo("LOGIN", utente);
                case "ME":
                    if (parts.length != 2) throw new IllegalArgumentException();
                    if (utente == null) throw new ErroreServizio(ErroreServizio.Codice.NON_AUTENTICATO, "Login richiesto");
                    return ProtocolloAutenticazione.profilo("ME", utente);
                case "LOGOUT":
                    if (parts.length != 2) throw new IllegalArgumentException();
                    invalida();
                    return "TK1\tOK\tLOGOUT";
                default:
                    throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException e) {
            return ProtocolloAutenticazione.errore("DATI_NON_VALIDI", "Richiesta non valida");
        } catch (ErroreServizio e) {
            return ProtocolloAutenticazione.errore(e.getCodice().name(), e.getMessage());
        } catch (RuntimeException e) {
            invalida();
            return ProtocolloAutenticazione.errore("ERRORE_INTERNO", "Errore del servizio");
        }
    }
}
