package theknife.gui;

import java.awt.*;
import java.util.List;
import java.util.concurrent.ExecutionException;
import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import theknife.client.SessioneRemota;
import theknife.common.dto.RecensionePersonale;
import theknife.service.api.ErroreServizio;
import theknife.utils.Theme;

/** Locali recensiti dal cliente, con testo completo, risposte e operazioni sulle proprie recensioni. */
public final class MieRecensioniServerPanel extends JPanel implements AutoCloseable {
    private final SessioneRemota session;
    private final CardLayout cards = new CardLayout();
    private final JPanel elenco = new JPanel(new BorderLayout(8, 10));
    private List<RecensionePersonale> righe = List.of();
    private final Modello model = new Modello();
    private final JTable table = new JTable(model);
    private final JTextArea testo = new JTextArea(5, 50);
    private final JLabel status = new JLabel("Apri la scheda per caricare le tue recensioni.");
    private final JButton aggiorna = Theme.styledButton("Aggiorna"), modifica = Theme.styledButton("Modifica"),
            elimina = Theme.styledButton("Elimina"), apri = Theme.styledButton("Apri ristorante");
    private SwingWorker<List<RecensionePersonale>, Void> worker;
    private EditorRecensionePanel editor;
    private DettaglioServerPanel dettaglio;
    private boolean closed;

    public MieRecensioniServerPanel(SessioneRemota session) {
        this.session = session;
        setName("myReviewsPanel"); setLayout(cards); setBackground(Theme.BACKGROUND);
        setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12)); elenco.setOpaque(false); add(elenco, "elenco");
        elenco.add(new JLabel("Le tue recensioni e i ristoranti recensiti. Seleziona una riga per leggere il testo completo."), BorderLayout.NORTH);
        table.setName("myReviewResults"); table.setAutoCreateRowSorter(true); table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowHeight(26); table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF); table.setFillsViewportHeight(true);
        DefaultTableCellRenderer plain = new DefaultTableCellRenderer(); plain.putClientProperty("html.disable", Boolean.TRUE);
        table.setDefaultRenderer(String.class, plain);
        int[] widths = {200, 125, 60, 260, 240, 65};
        for (int i = 0; i < widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        JScrollPane rows = new JScrollPane(table); rows.setColumnHeaderView(table.getTableHeader());
        testo.setName("myReviewText"); testo.setEditable(false); testo.setLineWrap(true); testo.setWrapStyleWord(true);
        testo.setFont(Theme.NORMAL_FONT); testo.setMargin(new Insets(10, 12, 10, 12));
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, rows, new JScrollPane(testo));
        split.setResizeWeight(0.55); split.setPreferredSize(new Dimension(800, 300)); elenco.add(split, BorderLayout.CENTER);
        JPanel footer = new JPanel(new BorderLayout(8, 6)); footer.setOpaque(false);
        status.setName("myReviewStatus"); footer.add(status, BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT)); actions.setOpaque(false);
        aggiorna.setName("myReviewRefresh"); modifica.setName("myReviewEdit"); elimina.setName("myReviewDelete"); apri.setName("myReviewDetail");
        actions.add(aggiorna); actions.add(apri); actions.add(modifica); actions.add(elimina); footer.add(actions, BorderLayout.SOUTH);
        elenco.add(footer, BorderLayout.SOUTH); busy(false);
        table.getSelectionModel().addListSelectionListener(e -> selezione());
        aggiorna.addActionListener(e -> carica()); modifica.addActionListener(e -> edita(false));
        elimina.addActionListener(e -> edita(true)); apri.addActionListener(e -> apri());
        table.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e) && table.rowAtPoint(e.getPoint()) >= 0) edita(false);
            }
        });
    }

    /** L'ingresso aggiorna l'elenco, conservando un eventuale modulo aperto e il testo non salvato. */
    public void ingresso() { if (editor == null && dettaglio == null) carica(); }
    private void attiva() {
        if (editor != null) { editor.close(); remove(editor); editor = null; }
        if (dettaglio != null) { dettaglio.close(); remove(dettaglio); dettaglio = null; }
        cards.show(this, "elenco"); carica();
    }
    private void carica() {
        if (closed || worker != null) return;
        busy(true); righe = List.of(); model.fireTableDataChanged(); testo.setText(""); status.setText("Caricamento delle tue recensioni...");
        worker = new SwingWorker<>() {
            @Override protected List<RecensionePersonale> doInBackground() throws Exception { return session.mieRecensioni(); }
            @Override protected void done() {
                worker = null; if (closed) return;
                try {
                    righe = get(); model.fireTableDataChanged();
                    status.setText(righe.isEmpty() ? "Non hai ancora scritto recensioni." : "Le tue recensioni: " + righe.size());
                } catch (InterruptedException e) { Thread.currentThread().interrupt(); status.setText("Lettura interrotta."); }
                catch (ExecutionException e) { status.setText(e.getCause() instanceof ErroreServizio error ? error.getMessage() : "Lettura non riuscita. Verifica la connessione."); }
                catch (java.util.concurrent.CancellationException e) { status.setText("Lettura annullata."); }
                busy(false);
            }
        };
        worker.execute();
    }
    private RecensionePersonale selezionata() { return righe.get(table.convertRowIndexToModel(table.getSelectedRow())); }
    private boolean haSelezione() {
        int row = table.getSelectedRow();
        return row >= 0 && row < table.getRowCount() && table.convertRowIndexToModel(row) >= 0
                && table.convertRowIndexToModel(row) < righe.size();
    }
    private void selezione() {
        boolean selected = !closed && worker == null && haSelezione();
        modifica.setEnabled(selected); elimina.setEnabled(selected); apri.setEnabled(selected);
        if (selected) {
            var r = selezionata();
            testo.setText(r.ristorante() + " - " + r.stelle() + " / 5\n\n" + r.testo()
                    + (r.risposta().isBlank() ? "" : "\n\nRisposta del gestore:\n" + r.risposta())); testo.setCaretPosition(0);
        } else testo.setText("");
    }
    private void busy(boolean busy) {
        aggiorna.setEnabled(!busy && !closed); table.setEnabled(!busy && !closed);
        boolean selected = !busy && !closed && haSelezione();
        modifica.setEnabled(selected); elimina.setEnabled(selected); apri.setEnabled(selected);
    }
    private void edita(boolean cancellazione) {
        if (closed || worker != null || !haSelezione()) return;
        var r = selezionata();
        if (editor != null) { editor.close(); remove(editor); }
        editor = new EditorRecensionePanel(session, r.idRistorante(), r.ristorante(), r, cancellazione,
                () -> { firePropertyChange("recensioniCambiate", false, true); attiva(); }, pending -> attiva());
        add(editor, "editor"); cards.show(this, "editor");
    }
    private void apri() {
        if (closed || worker != null || !haSelezione()) return;
        var r = selezionata();
        if (dettaglio != null) { dettaglio.close(); remove(dettaglio); }
        dettaglio = new DettaglioServerPanel(session, r.idRistorante(), this::attiva, "Torna alle mie recensioni");
        dettaglio.addPropertyChangeListener("recensioniCambiate", e -> firePropertyChange("recensioniCambiate", false, true));
        add(dettaglio, "dettaglio"); cards.show(this, "dettaglio");
    }
    private static String breve(String value) {
        String text = value.replace('\n', ' ').replace('\r', ' ');
        return text.codePointCount(0, text.length()) > 100 ? text.substring(0, text.offsetByCodePoints(0, 100)) + "..." : text;
    }
    private final class Modello extends AbstractTableModel {
        private final String[] colonne = {"Ristorante", "Citta", "Stelle", "Recensione", "Risposta del gestore", "ID"};
        @Override public int getRowCount() { return righe.size(); }
        @Override public int getColumnCount() { return colonne.length; }
        @Override public String getColumnName(int col) { return colonne[col]; }
        @Override public Class<?> getColumnClass(int col) { return col == 2 || col == 5 ? Integer.class : String.class; }
        @Override public Object getValueAt(int row, int col) {
            var r = righe.get(row);
            return switch (col) { case 0 -> r.ristorante(); case 1 -> r.citta(); case 2 -> r.stelle(); case 3 -> breve(r.testo()); case 4 -> breve(r.risposta()); case 5 -> r.id(); default -> throw new IndexOutOfBoundsException(); };
        }
    }
    @Override public void close() {
        closed = true; if (worker != null) worker.cancel(true);
        if (editor != null) editor.close(); if (dettaglio != null) dettaglio.close();
    }
}
