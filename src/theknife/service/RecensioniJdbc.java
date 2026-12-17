package theknife.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import theknife.common.dto.*;
import theknife.database.ConfigurazioneDatabase;
import theknife.service.api.*;
import static theknife.service.api.ErroreServizio.Codice.*;

/** Recensioni JDBC: proprieta controllata sul server e lock di riga per modifiche concorrenti. */
public final class RecensioniJdbc implements ServizioRecensioni {
    private final ConfigurazioneDatabase config;
    public RecensioniJdbc(ConfigurazioneDatabase config) { this.config = config; }

    @Override public List<RecensionePersonale> mie(ProfiloUtente cliente) throws ErroreServizio {
        validaCliente(cliente);
        String sql = """
                SELECT v.id_recensione,v.id_ristorante,r.nome,r.citta,v.stelle,v.testo,
                       COALESCE(v.risposta_ristoratore,'') AS risposta
                FROM recensioni v JOIN ristoranti r ON r.id_ristorante=v.id_ristorante
                WHERE v.id_utente=? ORDER BY LOWER(r.nome),r.id_ristorante,v.id_recensione
                """;
        try (var conn = config.apriConnessione(); var stmt = conn.prepareStatement(sql)) {
            stmt.setQueryTimeout(4); stmt.setMaxRows(MAX_RISULTATI + 1); stmt.setInt(1, cliente.id());
            List<RecensionePersonale> result = new ArrayList<>();
            try (var rs = stmt.executeQuery()) {
                while (rs.next()) {
                    if (result.size() == MAX_RISULTATI) throw new ErroreServizio(SERVIZIO_NON_DISPONIBILE, "Troppe recensioni da visualizzare");
                    int stelle = rs.getInt("stelle"); String testo = rs.getString("testo");
                    result.add(new RecensionePersonale(rs.getInt("id_recensione"), rs.getInt("id_ristorante"),
                            rs.getString("nome"), rs.getString("citta"), stelle, testo, rs.getString("risposta"), VersioneRecensione.calcola(stelle, testo)));
                }
            }
            return List.copyOf(result);
        } catch (SQLException e) { throw errore(e); }
    }

    @Override public int inserisci(ProfiloUtente cliente, int idRistorante, DatiRecensione dati) throws ErroreServizio {
        validaCliente(cliente); validaId(idRistorante); validaDati(dati);
        try (var conn = config.apriConnessione(); var stmt = conn.prepareStatement(
                "INSERT INTO recensioni(id_utente,id_ristorante,stelle,testo) VALUES (?,?,?,?) RETURNING id_recensione")) {
            stmt.setQueryTimeout(4); stmt.setInt(1, cliente.id()); stmt.setInt(2, idRistorante);
            stmt.setInt(3, dati.stelle()); stmt.setString(4, dati.testo());
            try (var rs = stmt.executeQuery()) {
                if (!rs.next()) throw new ErroreServizio(ERRORE_INTERNO, "Inserimento recensione non riuscito");
                return rs.getInt(1);
            }
        } catch (SQLException e) {
            if ("23503".equals(e.getSQLState())) throw new ErroreServizio(NON_TROVATO, "Ristorante o account non piu disponibile");
            throw errore(e);
        }
    }

    @Override public void modifica(ProfiloUtente cliente, int id, String versione, DatiRecensione dati) throws ErroreServizio {
        validaCliente(cliente); validaId(id); validaDati(dati); validaVersione(versione);
        cambia(cliente, id, versione, dati);
    }
    @Override public void elimina(ProfiloUtente cliente, int id, String versione) throws ErroreServizio {
        validaCliente(cliente); validaId(id); validaVersione(versione);
        cambia(cliente, id, versione, null);
    }

    private void cambia(ProfiloUtente cliente, int id, String versione, DatiRecensione dati) throws ErroreServizio {
        try (var conn = config.apriConnessione()) {
            conn.setAutoCommit(false);
            try {
                bloccaEVerifica(conn, cliente.id(), id, versione);
                String sql = dati == null ? "DELETE FROM recensioni WHERE id_recensione=? AND id_utente=?"
                        : "UPDATE recensioni SET stelle=?,testo=? WHERE id_recensione=? AND id_utente=?";
                try (var stmt = conn.prepareStatement(sql)) {
                    stmt.setQueryTimeout(4); int n = 1;
                    if (dati != null) { stmt.setInt(n++, dati.stelle()); stmt.setString(n++, dati.testo()); }
                    stmt.setInt(n++, id); stmt.setInt(n, cliente.id());
                    if (stmt.executeUpdate() != 1) throw new ErroreServizio(CONFLITTO, "Recensione cambiata. Aggiorna l'elenco.");
                }
                conn.commit();
            } catch (SQLException | ErroreServizio | RuntimeException e) {
                try { conn.rollback(); } catch (SQLException rollback) { e.addSuppressed(rollback); }
                throw e;
            }
        } catch (SQLException e) { throw errore(e); }
    }

    private static void bloccaEVerifica(Connection conn, int user, int id, String versione) throws SQLException, ErroreServizio {
        try (var stmt = conn.prepareStatement("SELECT id_utente,stelle,testo FROM recensioni WHERE id_recensione=? FOR UPDATE")) {
            stmt.setQueryTimeout(4); stmt.setInt(1, id);
            try (var rs = stmt.executeQuery()) {
                if (!rs.next()) throw new ErroreServizio(NON_TROVATO, "Recensione non trovata");
                if (rs.getInt("id_utente") != user) throw new ErroreServizio(ACCESSO_NEGATO, "Puoi modificare o eliminare solo le tue recensioni");
                if (!VersioneRecensione.calcola(rs.getInt("stelle"), rs.getString("testo")).equals(versione)) {
                    throw new ErroreServizio(CONFLITTO, "Recensione cambiata. Aggiorna l'elenco prima di riprovare.");
                }
            }
        }
    }
    private static void validaCliente(ProfiloUtente p) throws ErroreServizio {
        if (p == null) throw new ErroreServizio(NON_AUTENTICATO, "Login richiesto");
        if (p.ruolo() != ProfiloUtente.Ruolo.CLIENTE) throw new ErroreServizio(ACCESSO_NEGATO, "Scrittura recensioni riservata ai clienti");
        if (p.id() <= 0) throw new ErroreServizio(DATI_NON_VALIDI, "Profilo non valido");
    }
    private static void validaId(int id) throws ErroreServizio {
        if (id <= 0) throw new ErroreServizio(DATI_NON_VALIDI, "Identificatore non valido");
    }
    private static void validaDati(DatiRecensione dati) throws ErroreServizio {
        try {
            if (dati == null) throw new IllegalArgumentException("Dati della recensione mancanti.");
            dati.valida();
        } catch (IllegalArgumentException e) { throw new ErroreServizio(DATI_NON_VALIDI, e.getMessage()); }
    }
    private static void validaVersione(String versione) throws ErroreServizio {
        try { VersioneRecensione.valida(versione); }
        catch (IllegalArgumentException e) { throw new ErroreServizio(DATI_NON_VALIDI, e.getMessage()); }
    }
    private static ErroreServizio errore(SQLException e) {
        boolean unavailable = e.getSQLState() != null && (e.getSQLState().startsWith("08") || e.getSQLState().equals("57014"));
        return new ErroreServizio(unavailable ? SERVIZIO_NON_DISPONIBILE : ERRORE_INTERNO,
                unavailable ? "Recensioni temporaneamente non disponibili" : "Errore del servizio recensioni");
    }
}
