package theknife.gui;

import java.awt.*;
import java.util.List;
import java.util.concurrent.ExecutionException;
import javax.swing.*;
import theknife.client.SessioneRemota;
import theknife.common.dto.RistoranteSintesi;
import theknife.service.api.ErroreServizio;
import theknife.utils.Theme;

/** Elenco personale su PostgreSQL, con rimozione e apertura del dettaglio remoto. */
public final class PreferitiServerPanel extends JPanel implements AutoCloseable {
    private final SessioneRemota session;
    private final CardLayout cards = new CardLayout();
    private final JPanel elenco = new JPanel(new BorderLayout(8, 12));
    private final TabellaRistoranti table = new TabellaRistoranti();
    private final JLabel status = new JLabel("Apri la scheda per caricare i preferiti.");
    private final JButton aggiorna = Theme.styledButton("Aggiorna"), rimuovi = Theme.styledButton("Rimuovi dai preferiti"),
            apri = Theme.styledButton("Apri dettaglio");
    private SwingWorker<?, Void> worker;
    private DettaglioServerPanel dettaglio;
    private boolean closed;

    public PreferitiServerPanel(SessioneRemota session) {
        this.session = session;
        setName("favoritesPanel"); setLayout(cards); setBackground(Theme.BACKGROUND);
        setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        elenco.setOpaque(false); add(elenco, "elenco");
        elenco.add(new JLabel("I tuoi ristoranti preferiti. Premi Aggiorna per rileggere le modifiche da altre finestre."), BorderLayout.NORTH);
        table.setName("favoriteResults");
        JScrollPane scroll = new JScrollPane(table); scroll.setPreferredSize(new Dimension(800, 230));
        scroll.setColumnHeaderView(table.getTableHeader());
        elenco.add(scroll, BorderLayout.CENTER);
        JPanel footer = new JPanel(new BorderLayout(8, 8)); footer.setOpaque(false);
        status.setName("favoriteStatus"); footer.add(status, BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT)); actions.setOpaque(false);
        aggiorna.setName("favoriteRefresh"); rimuovi.setName("favoriteRemove"); apri.setName("favoriteDetail");
        rimuovi.setEnabled(false); apri.setEnabled(false);
        actions.add(aggiorna); actions.add(rimuovi); actions.add(apri); footer.add(actions, BorderLayout.SOUTH);
        elenco.add(footer, BorderLayout.SOUTH);
        table.getSelectionModel().addListSelectionListener(e -> selezione());
        aggiorna.addActionListener(e -> carica()); rimuovi.addActionListener(e -> rimuovi()); apri.addActionListener(e -> apri());
        table.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e) && table.rowAtPoint(e.getPoint()) >= 0) apri();
            }
        });
        table.getInputMap().put(KeyStroke.getKeyStroke("ENTER"), "dettaglioPreferito");
        table.getActionMap().put("dettaglioPreferito", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) { apri(); }
        });
    }

    /** Chiamare sull'EDT quando si entra nella scheda: ritorna all'elenco e lo aggiorna. */
    public void attiva() {
        if (closed) return;
        if (dettaglio != null) { dettaglio.close(); remove(dettaglio); dettaglio = null; }
        cards.show(this, "elenco"); carica();
    }

    private void carica() {
        if (closed || worker != null) return;
        busy(true); table.carica(List.of()); status.setText("Caricamento preferiti...");
        worker = new SwingWorker<List<RistoranteSintesi>, Void>() {
            @Override protected List<RistoranteSintesi> doInBackground() throws Exception { return session.preferiti(); }
            @Override protected void done() {
                worker = null; if (closed) return;
                try {
                    var results = get(); table.carica(results);
                    status.setText(results.isEmpty() ? "Nessun preferito salvato." : "Preferiti: " + results.size());
                } catch (InterruptedException e) { Thread.currentThread().interrupt(); status.setText("Lettura interrotta."); }
                catch (ExecutionException e) { errore(e); }
                catch (java.util.concurrent.CancellationException e) { status.setText("Lettura annullata."); }
                busy(false);
            }
        };
        worker.execute();
    }

    private void rimuovi() {
        if (closed || worker != null || table.getSelectedRow() < 0) return;
        int id = table.idSelezionato(); busy(true); status.setText("Rimozione del preferito...");
        worker = new SwingWorker<Boolean, Void>() {
            @Override protected Boolean doInBackground() throws Exception { return session.rimuoviPreferito(id); }
            @Override protected void done() {
                worker = null; if (closed) return;
                try { get(); busy(false); carica(); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); status.setText("Operazione interrotta. Aggiorna i preferiti."); busy(false); }
                catch (ExecutionException e) { errore(e); busy(false); }
                catch (java.util.concurrent.CancellationException e) { status.setText("Operazione annullata. Aggiorna i preferiti."); busy(false); }
            }
        };
        worker.execute();
    }

    private void errore(ExecutionException e) {
        status.setText(e.getCause() instanceof ErroreServizio error ? error.getMessage()
                : "Operazione non confermata. Verifica la connessione e aggiorna i preferiti.");
    }
    private void busy(boolean busy) {
        aggiorna.setEnabled(!busy && !closed); table.setEnabled(!busy && !closed);
        rimuovi.setEnabled(!busy && !closed && table.getSelectedRow() >= 0);
        apri.setEnabled(!busy && !closed && table.getSelectedRow() >= 0);
    }
    private void selezione() {
        boolean enabled = !closed && worker == null && table.getSelectedRow() >= 0;
        rimuovi.setEnabled(enabled); apri.setEnabled(enabled);
    }
    private void apri() {
        if (closed || worker != null || table.getSelectedRow() < 0) return;
        int id = table.idSelezionato();
        if (dettaglio != null) { dettaglio.close(); remove(dettaglio); }
        dettaglio = new DettaglioServerPanel(session, id, this::attiva, "Torna ai preferiti");
        dettaglio.addPropertyChangeListener("recensioniCambiate", e -> firePropertyChange("recensioniCambiate", false, true));
        add(dettaglio, "dettaglio"); cards.show(this, "dettaglio");
    }
    @Override public void close() {
        closed = true;
        if (worker != null) worker.cancel(true);
        if (dettaglio != null) dettaglio.close();
    }
}
