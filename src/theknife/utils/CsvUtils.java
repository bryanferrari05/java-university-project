package theknife.utils;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Lettura CSV UTF-8 con virgolette, virgole e campi su più righe.
 * @author Bryan Ferrari
 * @author Jacopo Fabbri
 */
public final class CsvUtils {
    private CsvUtils() { }

    /**
     * Legge un record, conservando i campi vuoti e le virgolette raddoppiate.
     * @param reader lettore del file
     * @return campi del record, oppure null a fine file
     * @throws IOException se il file non è leggibile o un campo non è chiuso
     */
    public static String[] readRecord(BufferedReader reader) throws IOException {
        String line = reader.readLine();
        if (line == null) return null;
        List<String> fields = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        while (true) {
            for (int i = 0; i < line.length(); i++) {
                char ch = line.charAt(i);
                if (ch == '"') {
                    if (quoted && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        quoted = !quoted;
                    }
                } else if (ch == ',' && !quoted) {
                    fields.add(field.toString());
                    field.setLength(0);
                } else {
                    field.append(ch);
                }
            }
            if (!quoted) {
                fields.add(field.toString());
                return fields.toArray(String[]::new);
            }
            line = reader.readLine();
            if (line == null) throw new IOException("Campo CSV con virgolette non chiuse");
            field.append('\n');
        }
    }

    /**
     * Legge tutti i record senza cambiarne l'ordine.
     * @param path file CSV
     * @return record presenti; lista vuota se il file non esiste
     * @throws IOException in caso di errore di lettura
     */
    public static List<String[]> readAll(Path path) throws IOException {
        List<String[]> rows = new ArrayList<>();
        if (!Files.exists(path)) return rows;
        try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            String[] row;
            while ((row = readRecord(reader)) != null) rows.add(row);
        }
        return rows;
    }

    /**
     * Sostituisce il file solo dopo aver scritto tutti i record in un temporaneo.
     * @param path file da salvare
     * @param rows record, compresa l'intestazione
     * @throws IOException se il salvataggio non riesce
     */
    public static void writeAll(Path path, List<String[]> rows) throws IOException {
        Path target = path.toAbsolutePath();
        Files.createDirectories(target.getParent());
        Path temp = Files.createTempFile(target.getParent(), "theknife-", ".csv.tmp");
        try {
            try (BufferedWriter writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                for (String[] row : rows) {
                    for (int i = 0; i < row.length; i++) {
                        if (i > 0) writer.write(',');
                        String value = row[i] == null ? "" : row[i];
                        if (value.contains(",") || value.contains("\"")
                                || value.contains("\n") || value.contains("\r")) {
                            writer.write('"');
                            writer.write(value.replace("\"", "\"\""));
                            writer.write('"');
                        } else {
                            writer.write(value);
                        }
                    }
                    writer.newLine();
                }
            }
            try {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
