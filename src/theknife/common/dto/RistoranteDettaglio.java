package theknife.common.dto;

import java.util.List;

/** Dettaglio remoto completo. Coordinate null se sconosciute; testi assenti vuoti. */
public record RistoranteDettaglio(RistoranteSintesi sintesi, Double latitudine, Double longitudine,
        String fasciaPrezzo, String telefono, String url, String sitoWeb, String riconoscimento,
        String greenStar, String servizi, String descrizione, List<RecensioneDettaglio> recensioni) {
    public RistoranteDettaglio {
        recensioni = List.copyOf(recensioni);
    }
}
