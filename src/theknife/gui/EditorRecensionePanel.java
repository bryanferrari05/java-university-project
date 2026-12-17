package theknife.gui;

import java.awt.*;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import javax.swing.*;
import theknife.client.SessioneRemota;
import theknife.common.dto.*;
import theknife.service.api.ErroreServizio;
import theknife.utils.Theme;

/** Modulo condiviso per nuova recensione, modifica e conferma esplicita dell'eliminazione. */
public final class EditorRecensionePanel extends JPanel implements AutoCloseable {
    private final SessioneRemota session;
    private final int idRistorante;
    private final RecensionePersonale originale;
    private final boolean elimina;
    private final Runnable onDone;
    private final Consumer<Boolean> onCancel;
    private final JSpinner stelle = new JSpinner(new SpinnerNumberModel(5, 1, 5, 1));
    private final JTextArea testo = new JTextArea(10, 55), status = new JTextArea();
    private final JButton invia;
    private SwingWorker<Integer, Void> worker;
    private boolean closed;

    public EditorRecensionePanel(SessioneRemota session, int idRistorante, String ristorante,
            RecensionePersonale originale, boolean elimina, Runnable onDone, Consumer<Boolean> onCancel) {
        if (elimina && originale == null) throw new IllegalArgumentException();
        this.session = session; this.idRistorante = idRistorante; this.originale = originale;
        this.elimina = elimina; this.onDone = onDone; this.onCancel = onCancel;
        setName("reviewEditor"); setLayout(new BorderLayout(8, 10)); setBackground(Theme.BACKGROUND);
        setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        JPanel header = new JPanel(new BorderLayout(0, 6)); header.setOpaque(false);
        JLabel title = new JLabel(elimina ? "Elimina recensione" : originale == null ? "Nuova recensione" : "Modifica recensione");
        title.setFont(Theme.TITLE_FONT); title.setForeground(Theme.ACCENT); header.add(title, BorderLayout.NORTH);
        JTextField name = new JTextField(ristorante); name.setEditable(false); name.setName("reviewRestaurant");
        header.add(name, BorderLayout.CENTER);
        JPanel rating = new JPanel(new FlowLayout(FlowLayout.LEFT)); rating.setOpaque(false);
        stelle.setName("reviewStars"); rating.add(new JLabel("Stelle (1-5):")); rating.add(stelle);
        rating.add(new JLabel(elimina ? "Conferma per eliminare anche l'eventuale risposta del gestore." : "Racconta la tua esperienza."));
        header.add(rating, BorderLayout.SOUTH); add(header, BorderLayout.NORTH);
        testo.setName("reviewText"); testo.setLineWrap(true); testo.setWrapStyleWord(true); testo.setFont(Theme.NORMAL_FONT);
        testo.setMargin(new Insets(10, 12, 10, 12));
        if (originale != null) { stelle.setValue(originale.stelle()); testo.setText(originale.testo()); testo.setCaretPosition(0); }
        testo.setEditable(!elimina); stelle.setEnabled(!elimina);
        JTabbedPane content = new JTabbedPane(); content.addTab("Recensione", new JScrollPane(testo));
        if (originale != null && originale.risposta() != null && !originale.risposta().isBlank()) {
            JTextArea response = new JTextArea(originale.risposta()); response.setEditable(false); response.setLineWrap(true);
            response.setWrapStyleWord(true); response.setFont(Theme.NORMAL_FONT); response.setMargin(new Insets(10, 12, 10, 12));
            content.addTab("Risposta del gestore", new JScrollPane(response));
        }
        add(content, BorderLayout.CENTER);
        JPanel footer = new JPanel(new BorderLayout(0, 6)); footer.setOpaque(false);
        status.setName("reviewEditorStatus"); status.setEditable(false); status.setLineWrap(true); status.setWrapStyleWord(true);
        status.setOpaque(false); status.setFont(Theme.NORMAL_FONT); status.setPreferredSize(new Dimension(100, 48));
        status.setText(elimina ? "Stai per eliminare la recensione mostrata. Premi Conferma eliminazione oppure Annulla."
                : "Testo obbligatorio. Il salvataggio riguarda solo la tua recensione.");
        footer.add(status, BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT)); actions.setOpaque(false);
        JButton cancel = Theme.styledButton("Annulla"); cancel.setName("reviewEditorCancel");
        invia = Theme.styledButton(elimina ? "Conferma eliminazione" : "Salva recensione"); invia.setName("reviewEditorSubmit");
        actions.add(cancel); actions.add(invia); footer.add(actions, BorderLayout.SOUTH); add(footer, BorderLayout.SOUTH);
        invia.addActionListener(e -> invia());
        cancel.addActionListener(e -> { boolean pending = worker != null; close(); onCancel.accept(pending); });
    }

    private void invia() {
        if (closed || worker != null) return;
        DatiRecensione dati;
        try {
            if (elimina) dati = null;
            else {
                try { stelle.commitEdit(); } catch (java.text.ParseException e) { throw new IllegalArgumentException("Scegli un voto da 1 a 5 stelle."); }
                dati = new DatiRecensione((Integer) stelle.getValue(), testo.getText()); dati.valida();
            }
        } catch (IllegalArgumentException e) { status.setText(e.getMessage()); return; }
        busy(true); status.setText(elimina ? "Eliminazione in corso..." : "Salvataggio in corso...");
        worker = new SwingWorker<>() {
            @Override protected Integer doInBackground() throws Exception {
                if (elimina) session.eliminaRecensione(originale.id(), originale.versione());
                else if (originale != null) session.modificaRecensione(originale.id(), originale.versione(), dati);
                else return session.inserisciRecensione(idRistorante, dati);
                return originale.id();
            }
            @Override protected void done() {
                worker = null; if (closed || isCancelled()) return;
                try { get(); onDone.run(); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); status.setText("Operazione interrotta. Aggiorna Le mie recensioni prima di riprovare."); busy(false); }
                catch (ExecutionException e) {
                    status.setText(e.getCause() instanceof ErroreServizio error ? error.getMessage()
                            : "Esito non confermato. Aggiorna Le mie recensioni prima di riprovare."); busy(false);
                } catch (java.util.concurrent.CancellationException e) { status.setText("Operazione interrotta. Aggiorna Le mie recensioni."); busy(false); }
            }
        };
        worker.execute();
    }
    private void busy(boolean busy) { invia.setEnabled(!busy); testo.setEditable(!busy && !elimina); stelle.setEnabled(!busy && !elimina); }
    @Override public void close() { closed = true; if (worker != null) worker.cancel(true); }
}
