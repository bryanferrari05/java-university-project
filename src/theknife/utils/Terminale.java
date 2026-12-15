package theknife.utils;

import java.io.Console;
import java.util.Arrays;
import theknife.database.ConfigurazioneDatabase;

/** Input interattivo: le password vengono lette senza eco, mai da argomenti o log. */
public final class Terminale {
    private Terminale() { }
    public static Console console() {
        Console console = System.console();
        if (console == null) throw new IllegalArgumentException("Avvia java da un terminale interattivo, non dalla console Debug o da una pipe");
        return console;
    }
    public static String chiedi(String label, String defaultValue) {
        String text = console().readLine("%s [%s]: ", label, defaultValue);
        if (text == null) throw new IllegalArgumentException("Input interrotto");
        return text.isBlank() ? defaultValue : text.trim();
    }
    public static String password(String label) {
        char[] chars = console().readPassword("%s: ", label);
        if (chars == null) throw new IllegalArgumentException("Input interrotto");
        try { return new String(chars); } finally { Arrays.fill(chars, '\0'); }
    }
    public static ConfigurazioneDatabase database() {
        return new ConfigurazioneDatabase(chiedi("Host PostgreSQL", "localhost"),
                Integer.parseInt(chiedi("Porta PostgreSQL", "5432")), chiedi("Database", "dbTK"),
                chiedi("Utente PostgreSQL", "postgres"), password("Password PostgreSQL"));
    }
}
