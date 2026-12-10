package theknife.data;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import theknife.model.Ristorante;
import theknife.utils.CsvUtils;

/**
 * Accesso CSV condiviso da ricerca e gestione dei ristoranti.
 * Mantiene ordine e riferimenti dei record esistenti, aggiungendo solo colonne finali.
 * @author Bryan Ferrari
 * @author Jacopo Fabbri
 */
public final class RistoranteCsv {
    private static final Path FILE = Path.of("data/ristoranti.csv");
    private static final Path UTENTI = Path.of("data/utenti.csv");
    private static final String[] HEADER = {
        "Name", "Address", "Location", "Price", "Cuisine", "Longitude", "Latitude",
        "PhoneNumber", "Url", "WebsiteUrl", "Award", "GreenStar", "FacilitiesAndServices",
        "Description", "RistoratoreRow", "Country", "AveragePriceEUR"
    };

    private RistoranteCsv() { }

    /**
     * Legge anche i precedenti formati da 14/15 colonne.
     * @return ristoranti con ID corrispondenti ai record originali
     * @throws UncheckedIOException se il file non può essere letto
     */
    public static synchronized List<Ristorante> leggi() {
        List<Ristorante> result = new ArrayList<>();
        if (!Files.exists(FILE)) return result;
        try {
            List<String> users = leggiUsername();
            try (BufferedReader reader = Files.newBufferedReader(FILE, StandardCharsets.UTF_8)) {
                CsvUtils.readRecord(reader);
                String[] c;
                int id = 0;
                while ((c = CsvUtils.readRecord(reader)) != null) {
                    id++; // non rinumerare i record successivi a una riga incompleta
                    if (c.length < 14) continue;
                    Ristorante r = new Ristorante(c[0], c[1], c[2], c[3], c[4],
                            coordinata(c[5]), coordinata(c[6]), c[7], c[8], c[9],
                            c[10], c[11], c[12], c[13]);
                    r.setId(id);
                    if (c.length > 14 && !c[14].isBlank()) {
                        int ownerRow = Integer.parseInt(c[14].trim());
                        if (ownerRow > 0 && ownerRow <= users.size()) r.setProprietario(users.get(ownerRow - 1));
                    }
                    if (c.length > 15) r.setNazione(c[15]);
                    if (c.length > 16 && !c[16].isBlank()) {
                        r.setPrezzoMedioEuro(new BigDecimal(c[16].trim().replace(',', '.')));
                    }
                    result.add(r);
                }
            }
            return result;
        } catch (IOException e) {
            throw new UncheckedIOException("Impossibile leggere i ristoranti", e);
        }
    }

    /**
     * Salva un nuovo ristorante senza cambiare ID, ordine o dati dei precedenti.
     * @param r ristorante da aggiungere
     * @throws UncheckedIOException se non è possibile salvare il file
     * @throws IllegalArgumentException se il gestore non è registrato
     */
    public static synchronized void aggiungi(Ristorante r) {
        try {
            List<String[]> users = CsvUtils.readAll(UTENTI);
            int ownerRow = 0;
            for (int i = 1; i < users.size(); i++) {
                String[] user = users.get(i);
                if (user.length > 4 && user[2].trim().equalsIgnoreCase(r.getProprietario())) {
                    if (!"ristoratore".equalsIgnoreCase(user[4].trim())) {
                        throw new IllegalArgumentException("Solo un ristoratore può inserire un locale");
                    }
                    ownerRow = i;
                    break;
                }
            }
            if (ownerRow == 0) throw new IllegalArgumentException("Gestore non presente nel file utenti");
            List<String[]> rows = CsvUtils.readAll(FILE);
            if (rows.isEmpty()) {
                rows.add(HEADER.clone());
            } else {
                String[] header = Arrays.copyOf(rows.get(0), Math.max(HEADER.length, rows.get(0).length));
                for (int i = 14; i < HEADER.length; i++) header[i] = HEADER[i];
                rows.set(0, header);
            }
            String facilities = (r.isDelivery() ? "Delivery" : "")
                    + (r.isDelivery() && r.isPrenotazione() ? ", " : "")
                    + (r.isPrenotazione() ? "Reservation" : "");
            BigDecimal price = r.getPrezzoMedioEuro();
            int id = rows.size();
            rows.add(new String[] {r.getNome(), r.getAddress(), r.getCitta(), r.getPrice(),
                r.getTipoCucina(), Double.toString(r.getLongitude()), Double.toString(r.getLatitude()),
                r.getPhoneNumber(), r.getUrl(), r.getWebsiteUrl(), r.getAward(), r.getGreenStar(),
                facilities, r.getDescription(), Integer.toString(ownerRow), r.getNazione(),
                price == null ? "" : price.toPlainString()});
            CsvUtils.writeAll(FILE, rows);
            r.setId(id);
        } catch (IOException e) {
            throw new UncheckedIOException("Impossibile salvare il ristorante", e);
        }
    }

    private static double coordinata(String value) {
        return value.isBlank() ? Double.NaN : Double.parseDouble(value.trim());
    }

    private static List<String> leggiUsername() throws IOException {
        List<String> result = new ArrayList<>();
        List<String[]> rows = CsvUtils.readAll(UTENTI);
        for (int i = 1; i < rows.size(); i++) {
            String[] row = rows.get(i);
            result.add(row.length > 2 ? row[2].trim() : "");
        }
        return result;
    }
}
