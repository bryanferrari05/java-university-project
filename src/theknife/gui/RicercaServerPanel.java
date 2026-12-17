package theknife.gui;

import java.awt.*;
import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.ExecutionException;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import theknife.client.SessioneRemota;
import theknife.common.dto.FiltriRicerca;
import theknife.common.dto.RistoranteSintesi;
import theknife.service.api.ErroreServizio;
import theknife.utils.Theme;

/** Consultazione remota, senza accessi diretti al DB o ai CSV. */
public final class RicercaServerPanel extends JPanel implements AutoCloseable {
    private final SessioneRemota session;
    private final JTextField luogo = new JTextField(16), nome = new JTextField(16), cucina = new JTextField(16);
    private final JTextField minimo = new JTextField(8), massimo = new JTextField(8), media = new JTextField(5);
    private final JCheckBox delivery = new JCheckBox("Delivery"), prenotazione = new JCheckBox("Prenotazione online");
    private final JButton cerca = Theme.styledButton("Cerca");
    private final JButton apri = Theme.styledButton("Apri dettaglio");
    private final CardLayout cards = new CardLayout();
    private final JPanel risultati = new JPanel(new BorderLayout(8, 12));
    private DettaglioServerPanel dettaglio;
    private final JLabel status = new JLabel("Indica un luogo per cercare.");
    private final RisultatiModel model = new RisultatiModel();
    private final JTable table = new JTable(model);
    private SwingWorker<List<RistoranteSintesi>, Void> worker;
    private boolean closed;

    public RicercaServerPanel(SessioneRemota session) {
        this.session = session;
        setLayout(cards);
        risultati.setOpaque(false);
        add(risultati, "risultati");
        setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        setBackground(Theme.BACKGROUND);
        JPanel filters = new JPanel(new GridBagLayout());
        filters.setOpaque(false);
        String[] labels = {"Luogo*:", "Nome:", "Cucina:", "Prezzo minimo EUR:", "Prezzo massimo EUR:", "Media minima (1-5):"};
        String[] names = {"searchLuogo", "searchNome", "searchCucina", "searchMin", "searchMax", "searchMedia"};
        JTextField[] fields = {luogo, nome, cucina, minimo, massimo, media};
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(5, 6, 5, 6);
        c.fill = GridBagConstraints.HORIZONTAL;
        for (int i = 0; i < fields.length; i++) {
            fields[i].setName(names[i]);
            c.gridy = i / 2;
            c.gridx = (i % 2) * 2;
            c.weightx = 0;
            JLabel label = new JLabel(labels[i]);
            label.setLabelFor(fields[i]);
            filters.add(label, c);
            c.gridx++;
            c.weightx = 1;
            filters.add(fields[i], c);
        }
        luogo.setText(session.getLuogoIniziale());
        delivery.setName("searchDelivery"); prenotazione.setName("searchPrenotazione");
        c.gridy = 3; c.gridx = 0; c.gridwidth = 2; filters.add(delivery, c);
        c.gridx = 2; c.gridwidth = 1; filters.add(prenotazione, c);
        c.gridx = 3; cerca.setName("search"); filters.add(cerca, c);
        c.gridy = 4; c.gridx = 0; c.gridwidth = 4;
        filters.add(new JLabel("Prezzi e media facoltativi. Se filtrati, i dati non disponibili sono esclusi."), c);
        risultati.add(filters, BorderLayout.NORTH);
        table.setName("searchResults");
        table.setAutoCreateRowSorter(true);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        table.setRowHeight(26);
        table.setFillsViewportHeight(true);
        int[] widths = {190, 130, 130, 135, 85, 110, 65, 90, 220, 130, 65};
        for (int i = 0; i < widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        DefaultTableCellRenderer numbers = new DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable t, Object value, boolean selected, boolean focus, int row, int col) {
                super.getTableCellRendererComponent(t, value, selected, focus, row, col);
                setText(value == null ? "N/D" : value instanceof Double d ? String.format(java.util.Locale.ITALY, "%.1f", d) : value.toString());
                return this;
            }
        };
        table.setDefaultRenderer(BigDecimal.class, numbers);
        table.setDefaultRenderer(Double.class, numbers);
        JScrollPane scroll = new JScrollPane(table);
        scroll.setColumnHeaderView(table.getTableHeader());
        scroll.setPreferredSize(new Dimension(800, 230));
        risultati.add(scroll, BorderLayout.CENTER);
        status.setName("searchStatus");
        JPanel footer = new JPanel(new BorderLayout(8, 8));
        footer.setOpaque(false);
        footer.add(status, BorderLayout.CENTER);
        apri.setName("searchDetail"); apri.setEnabled(false);
        footer.add(apri, BorderLayout.EAST);
        risultati.add(footer, BorderLayout.SOUTH);
        table.getSelectionModel().addListSelectionListener(e -> apri.setEnabled(!closed && worker == null && table.getSelectedRow() >= 0));
        apri.addActionListener(e -> apriDettaglio());
        table.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e) && table.rowAtPoint(e.getPoint()) >= 0) apriDettaglio();
            }
        });
        table.getInputMap().put(KeyStroke.getKeyStroke("ENTER"), "apriDettaglio");
        table.getActionMap().put("apriDettaglio", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) { apriDettaglio(); }
        });
        cerca.addActionListener(e -> cerca());
        luogo.addActionListener(e -> cerca());
        if (!luogo.getText().isBlank()) SwingUtilities.invokeLater(this::cerca);
    }

    private static BigDecimal prezzo(String text) {
        if (text.isBlank()) return null;
        if (!text.trim().matches("[0-9]+([.,][0-9]{1,2})?")) throw new IllegalArgumentException("Prezzo non valido: usa al massimo due decimali.");
        return new BigDecimal(text.trim().replace(',', '.'));
    }

    private void cerca() {
        if (closed || worker != null) return;
        FiltriRicerca filter;
        try {
            if (luogo.getText().isBlank()) throw new IllegalArgumentException("Indica un luogo per cercare.");
            filter = new FiltriRicerca(luogo.getText().trim(), nome.getText().trim(), cucina.getText().trim(),
                    prezzo(minimo.getText()), prezzo(massimo.getText()), delivery.isSelected(), prenotazione.isSelected(),
                    media.getText().isBlank() ? null : Double.valueOf(media.getText().trim().replace(',', '.')));
        } catch (IllegalArgumentException ex) { status.setText("Filtri non validi: controlla luogo, prezzi e media."); return; }
        busy(true);
        model.setRowCount(0);
        status.setText("Ricerca in corso...");
        worker = new SwingWorker<>() {
            @Override protected List<RistoranteSintesi> doInBackground() throws Exception { return session.cerca(filter); }
            @Override protected void done() {
                worker = null;
                if (closed) return;
                try {
                    List<RistoranteSintesi> results = get();
                    model.carica(results);
                    status.setText(results.isEmpty() ? "Nessun ristorante trovato." : "Ristoranti trovati: " + results.size());
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt(); status.setText("Ricerca interrotta.");
                } catch (ExecutionException ex) {
                    status.setText(ex.getCause() instanceof ErroreServizio error ? error.getMessage() : "Ricerca non riuscita. Verifica la connessione al server.");
                } catch (java.util.concurrent.CancellationException ex) { status.setText("Ricerca annullata."); }
                busy(false);
            }
        };
        worker.execute();
    }

    private void busy(boolean busy) {
        for (JTextField field : new JTextField[] {luogo, nome, cucina, minimo, massimo, media}) field.setEnabled(!busy);
        delivery.setEnabled(!busy);
        prenotazione.setEnabled(!busy);
        cerca.setEnabled(!busy);
        apri.setEnabled(!busy && table.getSelectedRow() >= 0);
    }

    private void apriDettaglio() {
        if (closed || worker != null || table.getSelectedRow() < 0) return;
        int row = table.convertRowIndexToModel(table.getSelectedRow());
        int id = (Integer) model.getValueAt(row, 10);
        if (dettaglio != null) { dettaglio.close(); remove(dettaglio); }
        dettaglio = new DettaglioServerPanel(session, id, () -> cards.show(this, "risultati"));
        add(dettaglio, "dettaglio");
        cards.show(this, "dettaglio");
    }

    /** Aggiorna la tabella con un solo evento, evitando ordinamenti ripetuti per ogni riga. */
    private static final class RisultatiModel extends DefaultTableModel {
        private final Class<?>[] types = {String.class, String.class, String.class, BigDecimal.class, Boolean.class,
                Boolean.class, Double.class, Integer.class, String.class, String.class, Integer.class};
        RisultatiModel() {
            super(new String[] {"Nome", "Citta", "Cucina", "Prezzo medio EUR", "Delivery", "Prenotazione", "Media",
                    "Recensioni", "Indirizzo", "Nazione", "ID"}, 0);
        }
        @Override public boolean isCellEditable(int row, int column) { return false; }
        @Override public Class<?> getColumnClass(int column) { return types[column]; }
        void carica(List<RistoranteSintesi> results) {
            dataVector.clear();
            for (RistoranteSintesi r : results) {
                Object[] values = {r.nome(), r.citta(), r.cucina(), r.prezzoMedioEuro(), r.delivery(), r.prenotazione(),
                        r.numeroRecensioni() == 0 ? null : r.mediaRecensioni(), r.numeroRecensioni(), r.indirizzo(), r.nazione(), r.id()};
                dataVector.add(new java.util.Vector<>(java.util.Arrays.asList(values)));
            }
            fireTableDataChanged();
        }
    }

    @Override public void close() {
        closed = true;
        if (dettaglio != null) dettaglio.close();
        if (worker != null) worker.cancel(true);
    }
}
