package theknife.service;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import theknife.database.ConfigurazioneDatabase;
import theknife.common.dto.FiltriRicerca;
import theknife.common.dto.RistoranteSintesi;
import theknife.service.api.ErroreServizio;
import theknife.service.api.ServizioRicerca;
import static theknife.service.api.ErroreServizio.Codice.*;

/** Ricerca PostgreSQL parametrizzata, accessibile a ospiti e utenti autenticati. */
public final class RicercaJdbc implements ServizioRicerca {
    private final ConfigurazioneDatabase config;
    public RicercaJdbc(ConfigurazioneDatabase config) { this.config = config; }

    @Override public List<RistoranteSintesi> cerca(FiltriRicerca f) throws ErroreServizio {
        valida(f);
        StringBuilder sql = new StringBuilder("""
            SELECT r.id_ristorante,r.nome,r.citta,COALESCE(r.nazione,'') AS nazione,
                   COALESCE(r.indirizzo,'') AS indirizzo,COALESCE(r.tipo_cucina,'') AS cucina,
                   r.prezzo_medio,r.delivery,r.prenotazione,
                   COALESCE(v.media,0) AS media,COALESCE(v.numero,0) AS numero
            FROM ristoranti r
            LEFT JOIN (SELECT id_ristorante,AVG(stelle)::double precision AS media,
                              COUNT(*)::integer AS numero FROM recensioni GROUP BY id_ristorante) v
              ON v.id_ristorante=r.id_ristorante
            WHERE POSITION(LOWER(?) IN LOWER(r.citta || ', ' || COALESCE(r.nazione,''))) > 0
            """);
        List<Object> params = new ArrayList<>();
        params.add(f.luogo().trim());
        if (f.nome() != null && !f.nome().isBlank()) {
            sql.append(" AND POSITION(LOWER(?) IN LOWER(r.nome)) > 0"); params.add(f.nome().trim());
        }
        if (f.cucina() != null && !f.cucina().isBlank()) {
            sql.append(" AND POSITION(LOWER(?) IN LOWER(COALESCE(r.tipo_cucina,''))) > 0"); params.add(f.cucina().trim());
        }
        if (f.prezzoMinimoEuro() != null) { sql.append(" AND r.prezzo_medio >= ?"); params.add(f.prezzoMinimoEuro()); }
        if (f.prezzoMassimoEuro() != null) { sql.append(" AND r.prezzo_medio <= ?"); params.add(f.prezzoMassimoEuro()); }
        if (f.richiedeDelivery()) sql.append(" AND r.delivery");
        if (f.richiedePrenotazione()) sql.append(" AND r.prenotazione");
        if (f.mediaMinima() != null) { sql.append(" AND v.numero > 0 AND v.media >= ?"); params.add(f.mediaMinima()); }
        sql.append(" ORDER BY LOWER(r.nome),r.id_ristorante");
        try (var conn = config.apriConnessione(); var stmt = conn.prepareStatement(sql.toString())) {
            stmt.setQueryTimeout(4);
            for (int i = 0; i < params.size(); i++) stmt.setObject(i + 1, params.get(i));
            List<RistoranteSintesi> result = new ArrayList<>();
            try (var rs = stmt.executeQuery()) {
                while (rs.next()) result.add(new RistoranteSintesi(rs.getInt("id_ristorante"), rs.getString("nome"),
                        rs.getString("citta"), rs.getString("nazione"), rs.getString("indirizzo"), rs.getString("cucina"),
                        rs.getBigDecimal("prezzo_medio"), rs.getBoolean("delivery"), rs.getBoolean("prenotazione"),
                        rs.getDouble("media"), rs.getInt("numero")));
            }
            return List.copyOf(result);
        } catch (SQLException e) {
            boolean unavailable = e.getSQLState() != null && (e.getSQLState().startsWith("08") || e.getSQLState().equals("57014"));
            throw new ErroreServizio(unavailable ? SERVIZIO_NON_DISPONIBILE : ERRORE_INTERNO,
                    unavailable ? "Ricerca temporaneamente non disponibile" : "Errore del servizio ricerca");
        }
    }

    private static void valida(FiltriRicerca f) throws ErroreServizio {
        if (f == null || f.luogo() == null || f.luogo().isBlank() || f.luogo().length() > 255
                || (f.nome() != null && f.nome().length() > 255) || (f.cucina() != null && f.cucina().length() > 255)
                || !prezzoValido(f.prezzoMinimoEuro()) || !prezzoValido(f.prezzoMassimoEuro())
                || (f.prezzoMinimoEuro() != null && f.prezzoMassimoEuro() != null && f.prezzoMinimoEuro().compareTo(f.prezzoMassimoEuro()) > 0)
                || (f.mediaMinima() != null && (!Double.isFinite(f.mediaMinima()) || f.mediaMinima() < 1 || f.mediaMinima() > 5))) {
            throw new ErroreServizio(DATI_NON_VALIDI, "Indica un luogo e filtri validi: prezzi non negativi, minimo non superiore al massimo, media da 1 a 5");
        }
    }
    private static boolean prezzoValido(BigDecimal p) {
        return p == null || (p.signum() >= 0 && p.compareTo(new BigDecimal("99999999.99")) <= 0 && p.stripTrailingZeros().scale() <= 2);
    }
}
