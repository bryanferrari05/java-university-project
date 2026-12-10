package theknife.gui.components.search;

import java.awt.*;
import java.math.BigDecimal;
import java.util.List;
import javax.swing.*;

import theknife.gui.components.RestaurantDetailsFrame;
import theknife.gui.components.SectionPanels;
import theknife.controller.GestioneRecensioni;
import theknife.model.Ristorante;

/**
 * Factory for the restaurant search panel.
 *
 * @author Bryan Ferrari
 * @author Jacopo Fabbri
 */
public class SearchPanelFactory {

    /**
     * Creates a new SearchPanelFactory instance.
     */
    public SearchPanelFactory() {
    }

    /**
     * Builds the search UI panel.
     *
     * @return panel instance
     */
    public static JPanel creaCercaRistoranti() {

        JPanel panel = new JPanel(new BorderLayout());
        panel.setBackground(Color.WHITE);

        JLabel title = new JLabel("Cerca Ristoranti", SwingConstants.CENTER);
        title.setFont(new Font("Segoe UI", Font.BOLD, 26));
        title.setForeground(new Color(230, 57, 70));
        title.setBorder(BorderFactory.createEmptyBorder(20, 0, 10, 0));

        JPanel filters = new JPanel(new GridBagLayout());
        filters.setBackground(Color.WHITE);
        filters.setBorder(BorderFactory.createEmptyBorder(10, 30, 10, 30));

        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(6, 8, 6, 8);
        c.fill = GridBagConstraints.HORIZONTAL;

        JTextField nomeField = new JTextField(12);
        JTextField cittaField = new JTextField(10);
        JTextField tipoField = new JTextField(10);
        JTextField prezzoMinField = new JTextField(7);
        JTextField prezzoMaxField = new JTextField(7);
        JPanel prezzi = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        prezzi.setBackground(Color.WHITE);
        prezzi.add(new JLabel("Da"));
        prezzi.add(prezzoMinField);
        prezzi.add(new JLabel("a"));
        prezzi.add(prezzoMaxField);
        JComboBox<String> stelleBox = new JComboBox<>(new String[]{
                "Qualsiasi", "1+", "2+", "3+", "4+", "5"
        });
        JCheckBox deliveryBox = new JCheckBox("Delivery disponibile");
        JCheckBox prenotaBox = new JCheckBox("Prenotazione online");

        c.gridx = 0; c.gridy = 0; filters.add(new JLabel("Nome:"), c);
        c.gridx = 1; filters.add(nomeField, c);
        c.gridx = 2; filters.add(new JLabel("Tipo cucina:"), c);
        c.gridx = 3; filters.add(tipoField, c);

        c.gridx = 0; c.gridy = 1; filters.add(new JLabel("Città*:"), c);
        c.gridx = 1; filters.add(cittaField, c);
        c.gridx = 2; filters.add(new JLabel("Prezzo medio (EUR):"), c);
        c.gridx = 3; filters.add(prezzi, c);

        c.gridx = 0; c.gridy = 2; filters.add(new JLabel("Media recensioni minima:"), c);
        c.gridx = 1; filters.add(stelleBox, c);

        c.gridx = 0; c.gridy = 3; filters.add(deliveryBox, c);
        c.gridx = 1; filters.add(prenotaBox, c);

        JButton cercaBtn = new JButton("Cerca");
        cercaBtn.setBackground(new Color(230, 57, 70));
        cercaBtn.setForeground(Color.WHITE);
        cercaBtn.setFocusPainted(false);
        c.gridx = 3; c.gridy = 3; filters.add(cercaBtn, c);
        c.gridx = 0; c.gridy = 4; c.gridwidth = 4;
        filters.add(new JLabel("<html>Prezzi facoltativi. Se indichi un importo, sono inclusi solo i locali<br>"
                + "con prezzo medio disponibile.</html>"), c);

        JPanel header = new JPanel(new BorderLayout());
        header.add(title, BorderLayout.NORTH);
        header.add(filters, BorderLayout.CENTER);
        panel.add(header, BorderLayout.NORTH);

        JPanel resultsPanel = new JPanel();
        resultsPanel.setBackground(Color.WHITE);
        resultsPanel.setLayout(new BoxLayout(resultsPanel, BoxLayout.Y_AXIS));

        JScrollPane scroll = new JScrollPane(resultsPanel);
        scroll.setBorder(BorderFactory.createEmptyBorder(10, 20, 20, 20));
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        panel.add(scroll, BorderLayout.CENTER);

        cercaBtn.addActionListener(e -> {
            String nome = nomeField.getText().trim();
            String citta = cittaField.getText().trim();
            String tipo = tipoField.getText().trim();
            boolean delivery = deliveryBox.isSelected();
            boolean prenota = prenotaBox.isSelected();

            if (citta.isEmpty()) {
                JOptionPane.showMessageDialog(panel,
                        "Inserisci almeno la citta per effettuare la ricerca.",
                        "Errore", JOptionPane.ERROR_MESSAGE);
                return;
            }

            Integer stelleMinime = parseMinStars((String) stelleBox.getSelectedItem());
            List<Ristorante> risultati;
            try {
                risultati = RistoranteRepository.cerca(citta, nome, tipo,
                        parsePrezzo(prezzoMinField.getText()), parsePrezzo(prezzoMaxField.getText()),
                        delivery, prenota, stelleMinime);
            } catch (IllegalArgumentException | java.io.UncheckedIOException ex) {
                JOptionPane.showMessageDialog(panel, ex.getMessage(), "Ricerca non riuscita", JOptionPane.ERROR_MESSAGE);
                return;
            }
            resultsPanel.removeAll();

            if (risultati.isEmpty()) {
                JLabel no = new JLabel("Nessun ristorante trovato.", SwingConstants.CENTER);
                no.setAlignmentX(Component.CENTER_ALIGNMENT);
                resultsPanel.add(no);
            } else {
                for (Ristorante r : risultati) {
                    JPanel card = new JPanel(new BorderLayout());
                    card.setBorder(BorderFactory.createCompoundBorder(
                            BorderFactory.createLineBorder(new Color(230, 57, 70), 1),
                            BorderFactory.createEmptyBorder(8, 12, 8, 12)
                    ));
                    card.setBackground(Color.WHITE);

                    JLabel nomeL = new JLabel(r.getNome());
                    nomeL.setFont(new Font("Segoe UI", Font.BOLD, 15));
                    JLabel infoL = new JLabel(
                            r.getCitta() + " | " + r.getTipoCucina() + " | " + r.getPrezzoDescrizione()
                    );
                    infoL.setForeground(new Color(90, 90, 90));

                    JPanel text = new JPanel();
                    text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
                    text.setBackground(Color.WHITE);
                    text.add(nomeL);
                    text.add(infoL);

                    card.add(text, BorderLayout.CENTER);

                    JButton vediBtn = new JButton("Visualizza dettagli");
                    vediBtn.addActionListener(ev -> {
                        int id = RistoranteRepository.getIdByRistorante(r);
                        Window parentWindow = SwingUtilities.getWindowAncestor(panel);
                        new RestaurantDetailsFrame(parentWindow, SectionPanels.CURRENT_USER, id, r);
                    });

                    boolean isCliente = SectionPanels.CURRENT_USER != null
                            && "cliente".equalsIgnoreCase(SectionPanels.CURRENT_ROLE);

                    JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
                    actions.setBackground(Color.WHITE);
                    if (isCliente) {
                        JButton recensioneBtn = new JButton("Lascia recensione");
                        recensioneBtn.addActionListener(ev -> {
                            int ristoranteId = RistoranteRepository.getIdByRistorante(r);
                            if (ristoranteId < 0) {
                                JOptionPane.showMessageDialog(panel,
                                        "Impossibile trovare il ristorante selezionato.",
                                        "Errore", JOptionPane.ERROR_MESSAGE);
                                return;
                            }
                            apriDialogRecensione(panel, r, ristoranteId);
                        });
                        actions.add(recensioneBtn);
                    }
                    actions.add(vediBtn);

                    card.add(actions, BorderLayout.EAST);

                    resultsPanel.add(card);
                    resultsPanel.add(Box.createVerticalStrut(10));
                }
            }

            resultsPanel.revalidate();
            resultsPanel.repaint();
        });

        return panel;
    }

    /**
     * Opens a dialog to submit a review.
     *
     * @param parent parent component
     * @param ristorante restaurant model
     * @param ristoranteId restaurant id
     */
    private static void apriDialogRecensione(Component parent, Ristorante ristorante, int ristoranteId) {
        JComboBox<String> stelleBox = new JComboBox<>(
                new String[]{"1", "2", "3", "4", "5"}
        );

        JTextArea testoArea = new JTextArea(5, 24);
        testoArea.setLineWrap(true);
        testoArea.setWrapStyleWord(true);
        JScrollPane testoScroll = new JScrollPane(testoArea);

        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(6, 8, 6, 8);
        gc.anchor = GridBagConstraints.WEST;
        gc.fill = GridBagConstraints.HORIZONTAL;

        gc.gridx = 0; gc.gridy = 0;
        form.add(new JLabel("Stelle (1-5):"), gc);
        gc.gridx = 1;
        form.add(stelleBox, gc);

        gc.gridx = 0; gc.gridy = 1; gc.gridwidth = 2;
        form.add(new JLabel("Recensione:"), gc);
        gc.gridy = 2; gc.weightx = 1.0; gc.weighty = 1.0;
        gc.fill = GridBagConstraints.BOTH;
        form.add(testoScroll, gc);

        int result = JOptionPane.showConfirmDialog(
                parent, form, "Lascia una recensione - " + ristorante.getNome(),
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE
        );

        if (result != JOptionPane.OK_OPTION) return;

        String testo = testoArea.getText().trim();
        int stelle = Integer.parseInt((String) stelleBox.getSelectedItem());

        if (testo.isEmpty()) {
            JOptionPane.showMessageDialog(parent,
                    "Inserisci il testo della recensione.",
                    "Errore", JOptionPane.ERROR_MESSAGE);
            return;
        }

        try {
            GestioneRecensioni.aggiungiRecensione(
                ristoranteId,
                ristorante.getNome(),
                ristorante.getCitta(),
                SectionPanels.CURRENT_USERNAME,
                stelle,
                testo
        );
        } catch (IllegalArgumentException | java.io.UncheckedIOException ex) {
            JOptionPane.showMessageDialog(parent, ex.getMessage(), "Salvataggio non riuscito", JOptionPane.ERROR_MESSAGE);
            return;
        }

        JOptionPane.showMessageDialog(parent,
                "Recensione salvata.",
                "OK", JOptionPane.INFORMATION_MESSAGE);
    }

    /**
     * Parses the minimum stars selection.
     *
     * @param selection combo selection
     * @return minimum stars or null
     */
    private static Integer parseMinStars(String selection) {
        if (selection == null || selection.equals("Qualsiasi")) return null;
        String digits = selection.replace("+", "").trim();
        try {
            return Integer.parseInt(digits);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Legge un limite di prezzo facoltativo, ammettendo virgola o punto decimale.
     * @param text importo o testo vuoto
     * @return importo, oppure null
     * @throws IllegalArgumentException per importi non validi
     */
    private static BigDecimal parsePrezzo(String text) {
        if (text.isBlank()) return null;
        if (!text.trim().matches("[0-9]+([.,][0-9]{1,2})?")) {
            throw new IllegalArgumentException("Inserisci prezzi in euro con al massimo due decimali");
        }
        return new BigDecimal(text.trim().replace(',', '.'));
    }
}
