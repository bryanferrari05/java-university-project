package theknife.gui.components;

import theknife.controller.GestioneRistoranti;
import theknife.model.Ristorante;
import java.math.BigDecimal;
import java.io.UncheckedIOException;
import javax.swing.*;
import java.awt.*;

/**
 * Inserimento di un ristorante completo, conservato nel CSV.
 * @author Bryan Ferrari
 * @author Jacopo Fabbri
 */
public class DialogNuovoRistorante extends JDialog {
    /**
     * Costruisce il modulo riservato al gestore.
     * @param parent finestra proprietaria
     * @param username username del gestore
     */
    public DialogNuovoRistorante(Frame parent, String username) {
        super(parent, "Aggiungi Ristorante", true);
        setLayout(new BorderLayout());
        JPanel form = new JPanel(new GridBagLayout());
        String[] labels = {"Nome:", "Citt?:", "Nazione:", "Indirizzo:", "Tipo di cucina:",
                "Prezzo medio (EUR):", "Latitudine (-90..90):", "Longitudine (-180..180):"};
        JTextField[] fields = new JTextField[labels.length];
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(8, 8, 8, 8);
        c.fill = GridBagConstraints.HORIZONTAL;
        for (int i = 0; i < labels.length; i++) {
            c.gridy = i;
            c.gridx = 0;
            c.weightx = 0;
            form.add(new JLabel(labels[i]), c);
            fields[i] = new JTextField(22);
            c.gridx = 1;
            c.weightx = 1;
            form.add(fields[i], c);
        }
        JCheckBox delivery = new JCheckBox("Delivery disponibile");
        JCheckBox prenotazione = new JCheckBox("Prenotazione online");
        c.gridy = labels.length;
        c.gridx = 0;
        form.add(delivery, c);
        c.gridx = 1;
        form.add(prenotazione, c);
        add(new JScrollPane(form), BorderLayout.CENTER);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        JButton annulla = new JButton("Annulla");
        JButton conferma = new JButton("Conferma");
        footer.add(annulla);
        footer.add(conferma);
        add(footer, BorderLayout.SOUTH);
        annulla.addActionListener(e -> dispose());
        conferma.addActionListener(e -> {
            try {
                for (JTextField field : fields) {
                    if (field.getText().isBlank()) throw new IllegalArgumentException("Compila tutti i campi obbligatori");
                }
                String priceText = fields[5].getText().trim();
                if (!priceText.matches("[0-9]+([.,][0-9]{1,2})?")) {
                    throw new IllegalArgumentException("Inserisci un prezzo positivo con al massimo due decimali");
                }
                BigDecimal price = new BigDecimal(priceText.replace(',', '.'));
                double lat = Double.parseDouble(fields[6].getText().trim().replace(',', '.'));
                double lon = Double.parseDouble(fields[7].getText().trim().replace(',', '.'));
                Ristorante r = new Ristorante(fields[0].getText().trim(), fields[1].getText().trim(),
                        fields[2].getText().trim(), fields[3].getText().trim(), fields[4].getText().trim(),
                        price, lat, lon, delivery.isSelected(), prenotazione.isSelected(), username);
                GestioneRistoranti.aggiungiRistorante(r);
                JOptionPane.showMessageDialog(this, "Ristorante aggiunto con successo", "OK", JOptionPane.INFORMATION_MESSAGE);
                dispose();
            } catch (NumberFormatException ex) {
                JOptionPane.showMessageDialog(this, "Inserisci coordinate numeriche valide", "Dati non validi", JOptionPane.ERROR_MESSAGE);
            } catch (IllegalArgumentException | UncheckedIOException ex) {
                JOptionPane.showMessageDialog(this, ex.getMessage(), "Salvataggio non riuscito", JOptionPane.ERROR_MESSAGE);
            }
        });
        setSize(600, 580);
        Dimension screen = Toolkit.getDefaultToolkit().getScreenSize();
        setSize(Math.min(getWidth(), screen.width * 9 / 10), Math.min(getHeight(), screen.height * 9 / 10));
        setLocationRelativeTo(parent);
    }
}
