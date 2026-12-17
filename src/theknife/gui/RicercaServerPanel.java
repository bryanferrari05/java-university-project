package theknife.gui;

import java.awt.*;
import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.ExecutionException;
import javax.swing.*;
import theknife.client.SessioneRemota;
import theknife.common.dto.FiltriRicerca;
import theknife.common.dto.RistoranteSintesi;
import theknife.common.dto.ProfiloUtente;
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
    private final JButton salva = Theme.styledButton("Aggiungi ai preferiti");
    private final CardLayout cards = new CardLayout();
    private final JPanel risultati = new JPanel(new BorderLayout(8, 12));
    private DettaglioServerPanel dettaglio;
    private final JLabel status = new JLabel("Indica un luogo per cercare.");
    private final TabellaRistoranti table = new TabellaRistoranti();
    private SwingWorker<?, Void> worker;
    private boolean closed;
    private long modificheRecensioni, letturaRecensioni;

    public RicercaServerPanel(SessioneRemota session) {
        this.session = session;
        setName("searchPanel");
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
        JScrollPane scroll = new JScrollPane(table);
        scroll.setColumnHeaderView(table.getTableHeader());
        scroll.setPreferredSize(new Dimension(800, 230));
        risultati.add(scroll, BorderLayout.CENTER);
        status.setName("searchStatus");
        JPanel footer = new JPanel(new BorderLayout(8, 8));
        footer.setOpaque(false);
        footer.add(status, BorderLayout.CENTER);
        apri.setName("searchDetail"); apri.setEnabled(false);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT)); actions.setOpaque(false);
        salva.setName("searchFavoriteAdd"); salva.setEnabled(false);
        if (session.getProfilo() != null && session.getProfilo().ruolo() == ProfiloUtente.Ruolo.CLIENTE) actions.add(salva);
        actions.add(apri); footer.add(actions, BorderLayout.SOUTH);
        risultati.add(footer, BorderLayout.SOUTH);
        table.getSelectionModel().addListSelectionListener(e -> {
            boolean enabled = !closed && worker == null && table.getSelectedRow() >= 0;
            apri.setEnabled(enabled); salva.setEnabled(enabled);
        });
        salva.addActionListener(e -> salvaPreferito());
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
        cerca(null);
    }
    private void cerca(Integer idDaSelezionare) {
        if (closed || worker != null) return;
        long versioneLettura = modificheRecensioni;
        FiltriRicerca filter;
        try {
            if (luogo.getText().isBlank()) throw new IllegalArgumentException("Indica un luogo per cercare.");
            filter = new FiltriRicerca(luogo.getText().trim(), nome.getText().trim(), cucina.getText().trim(),
                    prezzo(minimo.getText()), prezzo(massimo.getText()), delivery.isSelected(), prenotazione.isSelected(),
                    media.getText().isBlank() ? null : Double.valueOf(media.getText().trim().replace(',', '.')));
        } catch (IllegalArgumentException ex) { status.setText("Filtri non validi: controlla luogo, prezzi e media."); return; }
        busy(true);
        table.carica(List.of());
        status.setText("Ricerca in corso...");
        worker = new SwingWorker<List<RistoranteSintesi>, Void>() {
            @Override protected List<RistoranteSintesi> doInBackground() throws Exception { return session.cerca(filter); }
            @Override protected void done() {
                worker = null;
                if (closed) return;
                try {
                    List<RistoranteSintesi> results = get();
                    table.carica(results);
                    letturaRecensioni = versioneLettura;
                    if (idDaSelezionare != null) {
                        for (int row = 0; row < results.size(); row++) if (results.get(row).id() == idDaSelezionare) {
                            int view = table.convertRowIndexToView(row); table.setRowSelectionInterval(view, view); break;
                        }
                    }
                    status.setText(results.isEmpty() ? "Nessun ristorante trovato." : "Ristoranti trovati: " + results.size());
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt(); status.setText("Ricerca interrotta.");
                } catch (ExecutionException ex) {
                    status.setText(ex.getCause() instanceof ErroreServizio error ? error.getMessage() : "Ricerca non riuscita. Verifica la connessione al server.");
                } catch (java.util.concurrent.CancellationException ex) { status.setText("Ricerca annullata."); }
                busy(false);
                if (modificheRecensioni != letturaRecensioni && letturaRecensioni == versioneLettura) SwingUtilities.invokeLater(RicercaServerPanel.this::aggiornaSeNecessario);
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
        salva.setEnabled(!busy && table.getSelectedRow() >= 0);
        table.setEnabled(!busy);
    }

    private void apriDettaglio() {
        if (closed || worker != null || table.getSelectedRow() < 0) return;
        int id = table.idSelezionato();
        if (dettaglio != null) { dettaglio.close(); remove(dettaglio); }
        dettaglio = new DettaglioServerPanel(session, id, () -> { cards.show(this, "risultati"); aggiornaSeNecessario(); });
        dettaglio.addPropertyChangeListener("recensioniCambiate", e -> segnalaRecensioniCambiate());
        add(dettaglio, "dettaglio");
        cards.show(this, "dettaglio");
    }

    /** Invalida soltanto le statistiche locali; la rilettura avviene quando si torna ai risultati. */
    public void segnalaRecensioniCambiate() { modificheRecensioni++; }
    public void aggiornaSeNecessario() {
        if (closed || worker != null || !isVisible() || !risultati.isVisible() || modificheRecensioni == letturaRecensioni) return;
        Integer id = table.getSelectedRow() >= 0 ? table.idSelezionato() : null;
        cerca(id);
    }

    private void salvaPreferito() {
        if (closed || worker != null || table.getSelectedRow() < 0) return;
        int id = table.idSelezionato(); busy(true); status.setText("Salvataggio del preferito...");
        worker = new SwingWorker<Boolean, Void>() {
            @Override protected Boolean doInBackground() throws Exception { return session.aggiungiPreferito(id); }
            @Override protected void done() {
                worker = null; if (closed) return;
                try { status.setText(get() ? "Ristorante aggiunto ai preferiti." : "Ristorante gia presente nei preferiti."); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); status.setText("Operazione interrotta. Aggiorna i preferiti."); }
                catch (ExecutionException e) { status.setText(e.getCause() instanceof ErroreServizio error ? error.getMessage() : "Operazione non confermata. Verifica la connessione e aggiorna i preferiti."); }
                catch (java.util.concurrent.CancellationException e) { status.setText("Operazione annullata. Aggiorna i preferiti."); }
                busy(false);
            }
        };
        worker.execute();
    }

    @Override public void close() {
        closed = true;
        if (dettaglio != null) dettaglio.close();
        if (worker != null) worker.cancel(true);
    }
}
