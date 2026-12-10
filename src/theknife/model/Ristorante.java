package theknife.model;

import java.math.BigDecimal;
import java.util.Locale;

/**
 * Restaurant data parsed from CSV and derived flags.
 *
 * @author Bryan Ferrari
 * @author Jacopo Fabbri
 */
public class Ristorante {

    /** Identificatore compatibile con il numero di record nel CSV esistente. */
    private int id;
    /** Nazione esplicita, oppure derivata dalla località del dataset. */
    private String nazione;
    /** Prezzo medio dichiarato in euro; null se non conosciuto. */
    private BigDecimal prezzoMedioEuro;

    // ---- CAMPi ORIGINALI DAL CSV ----
    /** Restaurant name. */
    private String nome;
    /** Street address. */
    private String address;
    /** City/location field from CSV. */
    private String location;      // Nel vecchio codice = città
    /** Price range or symbols. */
    private String price;         // Nel vecchio codice = fasciaPrezzo
    /** Cuisine type. */
    private String cuisine;       // Nel vecchio codice = tipo cucina
    /** Longitude coordinate. */
    private double longitude;
    /** Latitude coordinate. */
    private double latitude;
    /** Contact phone number. */
    private String phoneNumber;
    /** CSV url field. */
    private String url;
    /** Website url. */
    private String websiteUrl;
    /** Award text field. */
    private String award;
    /** Green star information. */
    private String greenStar;
    /** Facilities/services text. */
    private String facilitiesAndServices;
    /** Description text. */
    private String description;
    private String proprietario = "";

    // ---- DERIVATI AUTOMATICAMENTE ----
    /** True when delivery or takeaway is detected. */
    private boolean delivery;
    /** True when reservation is detected. */
    private boolean prenotazione;

    // ---- COSTRUTTORE COMPLETO ----
    /**
     * Builds a restaurant record from CSV fields.
     *
     * @param nome name
     * @param address address
     * @param location city/location
     * @param price price range
     * @param cuisine cuisine type
     * @param longitude longitude
     * @param latitude latitude
     * @param phoneNumber phone number
     * @param url raw url
     * @param websiteUrl website url
     * @param award award info
     * @param greenStar green star info
     * @param facilitiesAndServices facilities/services text
     * @param description description
     */
    public Ristorante(String nome, String address, String location, String price, String cuisine,
                      double longitude, double latitude, String phoneNumber, String url,
                      String websiteUrl, String award, String greenStar,
                      String facilitiesAndServices, String description) {

        this.nome = nome;
        this.address = address;
        this.location = location;
        this.price = price;
        this.cuisine = cuisine;
        this.longitude = longitude;
        this.latitude = latitude;
        this.phoneNumber = phoneNumber;
        this.url = url;
        this.websiteUrl = websiteUrl;
        this.award = award;
        this.greenStar = greenStar;
        this.facilitiesAndServices = facilitiesAndServices;
        this.description = description;

        // Analisi automatica dei servizi
        String text = (facilitiesAndServices + " " + description).toLowerCase(Locale.ROOT);

        this.delivery =
                text.contains("delivery")
                || text.contains("takeaway")
                || text.contains("take away");

        this.prenotazione =
                text.contains("reservation")
                || text.contains("book")
                || text.contains("prenot");
    }

        /**
     * Costruttore per i ristoranti inseriti dai gestori.
     *
     * @param nome nome del ristorante
     * @param citta città
     * @param indirizzo indirizzo
     * @param tipoCucina tipologia di cucina
     * @param fasciaPrezzo fascia di prezzo
     * @param delivery disponibilità delivery
     * @param prenotazione disponibilità prenotazione
     * @param proprietario username del gestore
     */
    public Ristorante(
            String nome,
            String citta,
            String indirizzo,
            String tipoCucina,
            String fasciaPrezzo,
            boolean delivery,
            boolean prenotazione,
            String proprietario) {

        this.nome = nome;
        this.location = citta;
        this.address = indirizzo;
        this.cuisine = tipoCucina;
        this.price = fasciaPrezzo;
        this.delivery = delivery;
        this.prenotazione = prenotazione;
        this.proprietario = proprietario;
        this.phoneNumber = "";
        this.url = "";
        this.websiteUrl = "";
        this.award = "";
        this.greenStar = "";
        this.facilitiesAndServices = "";
        this.description = "";
    }

    /**
     * Crea un ristorante con tutti i dati richiesti e prezzo espresso in euro.
     * @param nome nome del locale
     * @param citta città
     * @param nazione nazione
     * @param indirizzo indirizzo
     * @param tipoCucina cucina
     * @param prezzoMedioEuro prezzo medio positivo in euro, al massimo due decimali
     * @param latitudine latitudine fra -90 e 90
     * @param longitudine longitudine fra -180 e 180
     * @param delivery disponibilità delivery
     * @param prenotazione disponibilità prenotazione
     * @param proprietario username del gestore
     * @throws IllegalArgumentException per dati mancanti o non validi
     */
    public Ristorante(String nome, String citta, String nazione, String indirizzo,
                      String tipoCucina, BigDecimal prezzoMedioEuro, double latitudine,
                      double longitudine, boolean delivery, boolean prenotazione, String proprietario) {
        this(nome, citta, indirizzo, tipoCucina, "", delivery, prenotazione, proprietario);
        if (nome == null || nome.isBlank() || citta == null || citta.isBlank()
                || nazione == null || nazione.isBlank() || indirizzo == null || indirizzo.isBlank()
                || tipoCucina == null || tipoCucina.isBlank() || proprietario == null || proprietario.isBlank()) {
            throw new IllegalArgumentException("Compila tutti i campi obbligatori");
        }
        if (prezzoMedioEuro == null || prezzoMedioEuro.signum() <= 0
                || prezzoMedioEuro.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("Inserisci un prezzo positivo con al massimo due decimali");
        }
        if (!Double.isFinite(latitudine) || latitudine < -90 || latitudine > 90
                || !Double.isFinite(longitudine) || longitudine < -180 || longitudine > 180) {
            throw new IllegalArgumentException("Coordinate non valide: latitudine -90..90, longitudine -180..180");
        }
        this.nazione = nazione.trim();
        this.prezzoMedioEuro = prezzoMedioEuro;
        this.price = prezzoMedioEuro.toPlainString() + " EUR";
        this.latitude = latitudine;
        this.longitude = longitudine;
    }

    /** @return identificatore CSV, oppure 0 per un ristorante non ancora salvato */
    public int getId() { return id; }

    /** @param id identificatore del record CSV */
    public void setId(int id) { this.id = id; }

    /** @return nazione esplicita o ultima componente della località del dataset */
    public String getNazione() {
        if (nazione != null && !nazione.isBlank()) return nazione;
        int comma = location == null ? -1 : location.lastIndexOf(',');
        return comma < 0 ? "" : location.substring(comma + 1).trim();
    }

    /** @param nazione nazione esplicita letta dal CSV */
    public void setNazione(String nazione) { this.nazione = nazione; }

    /**
     * Non converte fasce simboliche, intervalli o altre valute in importi inventati.
     * @return prezzo medio in euro, oppure null se non disponibile
     */
    public BigDecimal getPrezzoMedioEuro() {
        if (prezzoMedioEuro != null) return prezzoMedioEuro;
        if (price == null) return null;
        String numeric = price.trim().toUpperCase(Locale.ROOT)
                .replaceFirst("\\s*(EUR|€)$", "").trim();
        if (!numeric.matches("[0-9]+([.,][0-9]{1,2})?")) return null;
        BigDecimal value = new BigDecimal(numeric.replace(',', '.'));
        return value.signum() > 0 ? value : null;
    }

    /** @param prezzoMedioEuro prezzo medio letto dalla colonna dedicata */
    public void setPrezzoMedioEuro(BigDecimal prezzoMedioEuro) {
        if (prezzoMedioEuro != null && (prezzoMedioEuro.signum() <= 0
                || prezzoMedioEuro.stripTrailingZeros().scale() > 2)) {
            throw new IllegalArgumentException("Prezzo medio in euro non valido");
        }
        this.prezzoMedioEuro = prezzoMedioEuro;
    }

    /** @return prezzo medio o fascia storica esplicitamente distinta dall'importo */
    public String getPrezzoDescrizione() {
        BigDecimal value = getPrezzoMedioEuro();
        if (value != null) return value.stripTrailingZeros().toPlainString() + " EUR";
        return "Prezzo medio non disponibile" + (price == null || price.isBlank() ? "" : " (fascia: " + price + ")");
    }

    // ---- GETTER NUOVI (per dettagli) ----

    /**
     * Returns restaurant name.
     *
     * @return restaurant name
     */
    public String getNome() { return nome; }
    /**
     * Returns street address.
     *
     * @return street address
     */
    public String getAddress() { return address; }
    /**
     * Returns city/location.
     *
     * @return city/location
     */
    public String getLocation() { return location; }
    /**
     * Returns price range.
     *
     * @return price range
     */
    public String getPrice() { return price; }
    /**
     * Returns cuisine type.
     *
     * @return cuisine type
     */
    public String getCuisine() { return cuisine; }
    /**
     * Returns longitude.
     *
     * @return longitude
     */
    public double getLongitude() { return longitude; }
    /**
     * Returns latitude.
     *
     * @return latitude
     */
    public double getLatitude() { return latitude; }
    /**
     * Returns phone number.
     *
     * @return phone number
     */
    public String getPhoneNumber() { return phoneNumber; }
    /**
     * Returns raw url.
     *
     * @return raw url
     */
    public String getUrl() { return url; }
    /**
     * Returns website url.
     *
     * @return website url
     */
    public String getWebsiteUrl() { return websiteUrl; }
    /**
     * Returns award info.
     *
     * @return award info
     */
    public String getAward() { return award; }
    /**
     * Returns green star info.
     *
     * @return green star info
     */
    public String getGreenStar() { return greenStar; }
    /**
     * Returns facilities and services.
     *
     * @return facilities and services
     */
    public String getFacilitiesAndServices() { return facilitiesAndServices; }
    /**
     * Returns description.
     *
     * @return description
     */
    public String getDescription() { return description; }

    /**
     * Returns true if delivery or takeaway is available.
     *
     * @return true if delivery or takeaway is available
     */
    public boolean isDelivery() { return delivery; }
    /**
     * Returns true if reservation is available.
     *
     * @return true if reservation is available
     */
    public boolean isPrenotazione() { return prenotazione; }

    /**
     * Extracts the star count from the award text.
     *
     * @return number of stars, 0 if missing
     */
    public int getStarCount() {
        if (award == null) return 0;
        String lower = award.toLowerCase();
        if (!lower.contains("star")) return 0;
        for (int i = 0; i < lower.length(); i++) {
            char ch = lower.charAt(i);
            if (ch >= '1' && ch <= '5') return ch - '0';
        }
        return 0;
    }

    // ---- GETTER DI COMPATIBILITÀ (vecchio codice SectionPanels) ----

    // Il vecchio codice usava getCitta() → ora ritorna "location"
    /**
     * Returns location field for legacy code.
     *
     * @return location field for legacy code
     */
    public String getCitta() {
        return location;
    }

    // Il vecchio codice usava getTipoCucina() → ora ritorna "cuisine"
    /**
     * Returns cuisine field for legacy code.
     *
     * @return cuisine field for legacy code
     */
    public String getTipoCucina() {
        return cuisine;
    }

    // Il vecchio codice usava getFasciaPrezzo() → ora ritorna "price"
    /**
     * Returns price field for legacy code.
     *
     * @return price field for legacy code
     */
    public String getFasciaPrezzo() {
        return price;
    }

        /**
     * Restituisce il proprietario del ristorante.
     *
     * @return username del proprietario
     */
    public String getProprietario() {
        return proprietario;
    }

    /**
     * Imposta il proprietario del ristorante.
     *
     * @param proprietario username del proprietario
     */
    public void setProprietario(String proprietario) {
        this.proprietario = proprietario;
    }

        /**
     * Restituisce l'indirizzo del ristorante.
     *
     * @return indirizzo del ristorante
     */
    public String getIndirizzo() {
        return address;
    }
}
