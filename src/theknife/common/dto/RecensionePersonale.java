package theknife.common.dto;

/** Recensione appartenente alla sessione corrente; versione identifica il contenuto letto. */
public record RecensionePersonale(int id, int idRistorante, String ristorante, String citta,
        int stelle, String testo, String risposta, String versione) { }
