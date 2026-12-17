package theknife.common.dto;

/** Recensione consultabile. Autore null per gli ospiti; nessun ID utente o dato di login. */
public record RecensioneDettaglio(int id, int stelle, String autore, String testo, String risposta) { }
