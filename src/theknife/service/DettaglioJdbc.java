package theknife.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import theknife.common.dto.*;
import theknife.database.ConfigurazioneDatabase;
import theknife.service.api.*;
import static theknife.service.api.ErroreServizio.Codice.*;

/** Lettura coerente di ristorante e recensioni nello stesso snapshot PostgreSQL. */
public final class DettaglioJdbc implements ServizioDettaglio {
    private final ConfigurazioneDatabase config;

    public DettaglioJdbc(ConfigurazioneDatabase config) { this.config = config; }

    @Override public RistoranteDettaglio dettaglio(int id, boolean mostraAutori) throws ErroreServizio {
        if (id <= 0) throw new ErroreServizio(DATI_NON_VALIDI, "Identificatore ristorante non valido");
        try (var conn = config.apriConnessione()) {
            conn.setReadOnly(true);
            conn.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            conn.setAutoCommit(false);
            try {
                RistoranteDettaglio result = leggi(conn, id, mostraAutori);
                conn.commit();
                return result;
            } catch (SQLException | ErroreServizio | RuntimeException e) {
                try { conn.rollback(); } catch (SQLException rollback) { e.addSuppressed(rollback); }
                throw e;
            }
        } catch (SQLException e) {
            boolean unavailable = e.getSQLState() != null && (e.getSQLState().startsWith("08") || e.getSQLState().equals("57014"));
            throw new ErroreServizio(unavailable ? SERVIZIO_NON_DISPONIBILE : ERRORE_INTERNO,
                    unavailable ? "Dettaglio temporaneamente non disponibile" : "Errore del servizio dettaglio");
        }
    }

    private RistoranteDettaglio leggi(Connection conn, int id, boolean mostraAutori) throws SQLException, ErroreServizio {
        try (var stmt = conn.prepareStatement("""
                SELECT nome,citta,nazione,indirizzo,tipo_cucina,prezzo_medio,delivery,prenotazione,
                       latitudine,longitudine,fascia_prezzo,telefono,url,sito_web,riconoscimento,
                       green_star,servizi,descrizione
                FROM ristoranti WHERE id_ristorante=?
                """)) {
            stmt.setQueryTimeout(4);
            stmt.setInt(1, id);
            try (var rs = stmt.executeQuery()) {
                if (!rs.next()) throw new ErroreServizio(NON_TROVATO, "Ristorante non trovato");
                var recensioni = new ArrayList<RecensioneDettaglio>();
                // In modalita ospite non si interroga neppure la tabella utenti.
                String sql = mostraAutori
                        ? "SELECT v.id_recensione,v.stelle,v.testo,v.risposta_ristoratore,u.username AS autore FROM recensioni v JOIN utenti u ON u.id_utente=v.id_utente WHERE v.id_ristorante=? ORDER BY v.id_recensione"
                        : "SELECT v.id_recensione,v.stelle,v.testo,v.risposta_ristoratore,NULL::text AS autore FROM recensioni v WHERE v.id_ristorante=? ORDER BY v.id_recensione";
                try (var reviews = conn.prepareStatement(sql)) {
                    reviews.setQueryTimeout(4);
                    reviews.setMaxRows(MAX_RECENSIONI + 1);
                    reviews.setInt(1, id);
                    try (var rows = reviews.executeQuery()) {
                        while (rows.next()) {
                            if (recensioni.size() == MAX_RECENSIONI) throw new ErroreServizio(SERVIZIO_NON_DISPONIBILE, "Troppe recensioni da visualizzare");
                            recensioni.add(new RecensioneDettaglio(rows.getInt("id_recensione"), rows.getInt("stelle"),
                                    rows.getString("autore"), rows.getString("testo"), testo(rows, "risposta_ristoratore")));
                        }
                    }
                }
                double media = recensioni.stream().mapToInt(RecensioneDettaglio::stelle).average().orElse(0);
                var sintesi = new RistoranteSintesi(id, rs.getString("nome"), rs.getString("citta"), testo(rs, "nazione"),
                        testo(rs, "indirizzo"), testo(rs, "tipo_cucina"), rs.getBigDecimal("prezzo_medio"),
                        rs.getBoolean("delivery"), rs.getBoolean("prenotazione"), media, recensioni.size());
                return new RistoranteDettaglio(sintesi, rs.getObject("latitudine", Double.class), rs.getObject("longitudine", Double.class),
                        testo(rs, "fascia_prezzo"), testo(rs, "telefono"), testo(rs, "url"), testo(rs, "sito_web"),
                        testo(rs, "riconoscimento"), testo(rs, "green_star"), testo(rs, "servizi"), testo(rs, "descrizione"), recensioni);
            }
        }
    }

    private static String testo(java.sql.ResultSet rs, String column) throws SQLException {
        String text = rs.getString(column);
        return text == null ? "" : text;
    }
}
