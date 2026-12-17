package theknife.common.dto;

import java.time.LocalDate;

/** Dati inviati per creare un account; la password non compare nella rappresentazione testuale. */
public record DatiRegistrazione(String nome, String cognome, String domicilio, String username,
        String password, LocalDate dataNascita, ProfiloUtente.Ruolo ruolo) {

    /** Validazione condivisa; il servizio la ripete sempre, anche per client non grafici. */
    public void valida() {
        campo(nome, "Nome", 100);
        campo(cognome, "Cognome", 100);
        campo(domicilio, "Domicilio", 150);
        campo(username, "Username", 100);
        if (password == null || password.isBlank() || password.length() > 1024) {
            throw new IllegalArgumentException("Password obbligatoria, massimo 1024 caratteri.");
        }
        if (ruolo == null) throw new IllegalArgumentException("Scegli il ruolo Cliente o Gestore.");
        if (dataNascita != null && (dataNascita.getYear() < 1 || dataNascita.isAfter(LocalDate.now()))) {
            throw new IllegalArgumentException("La data di nascita deve essere una data valida non futura.");
        }
    }

    private static void campo(String value, String label, int max) {
        if (value == null || value.isBlank() || value.length() > max || value.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException(label + ": valore obbligatorio, massimo " + max + " caratteri, senza caratteri di controllo.");
        }
    }

    @Override public String toString() { return "DatiRegistrazione[password=<omessa>]"; }
}
