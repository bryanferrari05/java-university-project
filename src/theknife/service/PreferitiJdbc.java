package theknife.service;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import theknife.common.dto.*;
import theknife.database.ConfigurazioneDatabase;
import theknife.service.api.*;
import static theknife.service.api.ErroreServizio.Codice.*;

/** Operazioni PostgreSQL atomiche, con una connessione indipendente per richiesta. */
public final class PreferitiJdbc implements ServizioPreferiti {
    private final ConfigurazioneDatabase config;
    public PreferitiJdbc(ConfigurazioneDatabase config) { this.config = config; }

    @Override public List<RistoranteSintesi> elenca(ProfiloUtente cliente) throws ErroreServizio {
        validaCliente(cliente);
        String sql = """
                SELECT r.id_ristorante,r.nome,r.citta,COALESCE(r.nazione,'') AS nazione,
                       COALESCE(r.indirizzo,'') AS indirizzo,COALESCE(r.tipo_cucina,'') AS cucina,
                       r.prezzo_medio,r.delivery,r.prenotazione,
                       COALESCE(v.media,0) AS media,COALESCE(v.numero,0) AS numero
                FROM preferiti p JOIN ristoranti r ON r.id_ristorante=p.id_ristorante
                LEFT JOIN (SELECT id_ristorante,AVG(stelle)::double precision AS media,
                                  COUNT(*)::integer AS numero FROM recensioni GROUP BY id_ristorante) v
                  ON v.id_ristorante=r.id_ristorante
                WHERE p.id_utente=? ORDER BY LOWER(r.nome),r.id_ristorante
                """;
        try (var conn = config.apriConnessione(); var stmt = conn.prepareStatement(sql)) {
            stmt.setQueryTimeout(4); stmt.setMaxRows(MAX_RISULTATI + 1); stmt.setInt(1, cliente.id());
            List<RistoranteSintesi> result = new ArrayList<>();
            try (var rs = stmt.executeQuery()) {
                while (rs.next()) {
                    if (result.size() == MAX_RISULTATI) throw new ErroreServizio(SERVIZIO_NON_DISPONIBILE, "Troppi preferiti da visualizzare");
                    result.add(new RistoranteSintesi(rs.getInt("id_ristorante"), rs.getString("nome"), rs.getString("citta"),
                            rs.getString("nazione"), rs.getString("indirizzo"), rs.getString("cucina"), rs.getBigDecimal("prezzo_medio"),
                            rs.getBoolean("delivery"), rs.getBoolean("prenotazione"), rs.getDouble("media"), rs.getInt("numero")));
                }
            }
            return List.copyOf(result);
        } catch (SQLException e) { throw errore(e); }
    }

    @Override public boolean aggiungi(ProfiloUtente cliente, int id) throws ErroreServizio {
        validaCliente(cliente); validaId(id);
        return scrivi("INSERT INTO preferiti(id_utente,id_ristorante) VALUES (?,?) ON CONFLICT (id_utente,id_ristorante) DO NOTHING", cliente.id(), id);
    }

    @Override public boolean rimuovi(ProfiloUtente cliente, int id) throws ErroreServizio {
        validaCliente(cliente); validaId(id);
        return scrivi("DELETE FROM preferiti WHERE id_utente=? AND id_ristorante=?", cliente.id(), id);
    }

    private boolean scrivi(String sql, int cliente, int ristorante) throws ErroreServizio {
        try (var conn = config.apriConnessione(); var stmt = conn.prepareStatement(sql)) {
            stmt.setQueryTimeout(4); stmt.setInt(1, cliente); stmt.setInt(2, ristorante);
            return stmt.executeUpdate() == 1;
        } catch (SQLException e) {
            if ("23503".equals(e.getSQLState())) throw new ErroreServizio(NON_TROVATO, "Ristorante o account non piu disponibile");
            throw errore(e);
        }
    }

    private static void validaCliente(ProfiloUtente p) throws ErroreServizio {
        if (p == null) throw new ErroreServizio(NON_AUTENTICATO, "Login richiesto");
        if (p.ruolo() != ProfiloUtente.Ruolo.CLIENTE) throw new ErroreServizio(ACCESSO_NEGATO, "Preferiti riservati ai clienti");
        if (p.id() <= 0) throw new ErroreServizio(DATI_NON_VALIDI, "Profilo non valido");
    }
    private static void validaId(int id) throws ErroreServizio {
        if (id <= 0) throw new ErroreServizio(DATI_NON_VALIDI, "Identificatore ristorante non valido");
    }
    private static ErroreServizio errore(SQLException e) {
        boolean unavailable = e.getSQLState() != null && (e.getSQLState().startsWith("08") || e.getSQLState().equals("57014"));
        return new ErroreServizio(unavailable ? SERVIZIO_NON_DISPONIBILE : ERRORE_INTERNO,
                unavailable ? "Preferiti temporaneamente non disponibili" : "Errore del servizio preferiti");
    }
}
