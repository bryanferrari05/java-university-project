package theknife.gui;

import java.awt.Component;
import java.math.BigDecimal;
import java.util.List;
import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import theknife.common.dto.RistoranteSintesi;

/** Tabella condivisa fra ricerca remota e preferiti; selezione convertita all'indice del modello. */
final class TabellaRistoranti extends JTable {
    private final Modello dati;
    TabellaRistoranti() {
        super(new Modello());
        dati = (Modello) getModel();
        setAutoCreateRowSorter(true); setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        setAutoResizeMode(JTable.AUTO_RESIZE_OFF); setRowHeight(26); setFillsViewportHeight(true);
        int[] widths = {190, 130, 130, 135, 85, 110, 65, 90, 220, 130, 65};
        for (int i = 0; i < widths.length; i++) getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        DefaultTableCellRenderer numbers = new DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable t, Object value, boolean selected, boolean focus, int row, int col) {
                super.getTableCellRendererComponent(t, value, selected, focus, row, col);
                setText(value == null ? "N/D" : value instanceof Double d ? String.format(java.util.Locale.ITALY, "%.1f", d) : value.toString());
                return this;
            }
        };
        setDefaultRenderer(BigDecimal.class, numbers); setDefaultRenderer(Double.class, numbers);
    }
    void carica(List<RistoranteSintesi> results) { dati.righe = List.copyOf(results); dati.fireTableDataChanged(); }
    int idSelezionato() { return dati.righe.get(convertRowIndexToModel(getSelectedRow())).id(); }

    private static final class Modello extends AbstractTableModel {
        private List<RistoranteSintesi> righe = List.of();
        private final String[] colonne = {"Nome", "Citta", "Cucina", "Prezzo medio EUR", "Delivery", "Prenotazione", "Media", "Recensioni", "Indirizzo", "Nazione", "ID"};
        private final Class<?>[] tipi = {String.class, String.class, String.class, BigDecimal.class, Boolean.class,
                Boolean.class, Double.class, Integer.class, String.class, String.class, Integer.class};
        @Override public int getRowCount() { return righe.size(); }
        @Override public int getColumnCount() { return colonne.length; }
        @Override public String getColumnName(int col) { return colonne[col]; }
        @Override public Class<?> getColumnClass(int col) { return tipi[col]; }
        @Override public Object getValueAt(int row, int col) {
            var r = righe.get(row);
            return switch (col) {
                case 0 -> r.nome(); case 1 -> r.citta(); case 2 -> r.cucina(); case 3 -> r.prezzoMedioEuro();
                case 4 -> r.delivery(); case 5 -> r.prenotazione(); case 6 -> r.numeroRecensioni() == 0 ? null : r.mediaRecensioni();
                case 7 -> r.numeroRecensioni(); case 8 -> r.indirizzo(); case 9 -> r.nazione(); case 10 -> r.id();
                default -> throw new IndexOutOfBoundsException();
            };
        }
    }
}
