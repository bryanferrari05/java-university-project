package theknife.gui;

import java.awt.*;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import javax.swing.*;
import theknife.client.SessioneRemota;
import theknife.common.dto.*;
import theknife.service.api.ErroreServizio;
import theknife.utils.Theme;

/** Dettaglio remoto e aggiunta ai preferiti; nessun modello o controller CSV. */
public final class DettaglioServerPanel extends JPanel implements AutoCloseable {
    private final SessioneRemota session;
    private final int id;
    private final JTextField titolo = new JTextField(20);
    private final JTextArea informazioni = area("detailInfo"), recensioni = area("detailReviews");
    private final JLabel status = new JLabel("Caricamento del dettaglio...");
    private final JButton aggiorna = Theme.styledButton("Aggiorna");
    private final JButton salva = Theme.styledButton("Aggiungi ai preferiti");
    private final JButton scrivi = Theme.styledButton("Scrivi recensione");
    private final CardLayout cards = new CardLayout();
    private final JPanel contenuto = new JPanel(new BorderLayout(8, 12));
    private EditorRecensionePanel editor;
    private final JTabbedPane tabs = new JTabbedPane();
    private SwingWorker<?, Void> worker;
    private boolean caricato;
    private boolean closed;

    public DettaglioServerPanel(SessioneRemota session, int id, Runnable torna) {
        this(session, id, torna, "Torna ai risultati");
    }

    public DettaglioServerPanel(SessioneRemota session, int id, Runnable torna, String labelRitorno) {
        this.session = session;
        this.id = id;
        setLayout(cards); contenuto.setOpaque(false); add(contenuto, "dettaglio");
        setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        setBackground(Theme.BACKGROUND);
        titolo.setText("Dettaglio ristorante");
        titolo.setName("detailTitle");
        titolo.setEditable(false);
        titolo.setBorder(BorderFactory.createEmptyBorder(8, 14, 8, 14));
        titolo.setFont(Theme.TITLE_FONT);
        titolo.setOpaque(false);
        contenuto.add(titolo, BorderLayout.NORTH);
        tabs.addTab("Informazioni", new JScrollPane(informazioni));
        tabs.addTab("Recensioni", new JScrollPane(recensioni));
        contenuto.add(tabs, BorderLayout.CENTER);
        JPanel footer = new JPanel(new BorderLayout(8, 8));
        footer.setOpaque(false);
        status.setName("detailStatus");
        footer.add(status, BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        actions.setOpaque(false);
        JButton back = Theme.styledButton(labelRitorno);
        back.setName("detailBack"); aggiorna.setName("detailRefresh");
        salva.setName("detailFavoriteAdd"); salva.setEnabled(false);
        scrivi.setName("detailReviewAdd"); scrivi.setEnabled(false);
        if (session.getProfilo() != null && session.getProfilo().ruolo() == ProfiloUtente.Ruolo.CLIENTE) { actions.add(scrivi); actions.add(salva); }
        actions.add(aggiorna); actions.add(back);
        footer.add(actions, BorderLayout.SOUTH);
        contenuto.add(footer, BorderLayout.SOUTH);
        back.addActionListener(e -> { close(); torna.run(); });
        aggiorna.addActionListener(e -> carica());
        salva.addActionListener(e -> salvaPreferito());
        scrivi.addActionListener(e -> nuovaRecensione());
        SwingUtilities.invokeLater(this::carica);
    }

    private static JTextArea area(String name) {
        JTextArea area = new JTextArea(12, 50);
        area.setName(name);
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 15));
        area.setMargin(new Insets(12, 14, 12, 14));
        return area;
    }

    private void carica() {
        if (closed || worker != null) return;
        aggiorna.setEnabled(false);
        salva.setEnabled(false); scrivi.setEnabled(false); caricato = false;
        titolo.setText("Dettaglio ristorante");
        informazioni.setText(""); recensioni.setText("");
        tabs.setTitleAt(1, "Recensioni");
        status.setText("Caricamento del dettaglio...");
        worker = new SwingWorker<RistoranteDettaglio, Void>() {
            @Override protected RistoranteDettaglio doInBackground() throws Exception { return session.dettaglio(id); }
            @Override protected void done() {
                worker = null;
                if (closed) return;
                try {
                    mostra(get());
                    caricato = true;
                    status.setText("Dettaglio caricato.");
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt(); status.setText("Caricamento interrotto.");
                } catch (ExecutionException e) {
                    status.setText(e.getCause() instanceof ErroreServizio error ? error.getMessage() : "Caricamento non riuscito. Verifica la connessione al server.");
                } catch (java.util.concurrent.CancellationException e) { status.setText("Caricamento annullato."); }
                aggiorna.setEnabled(!session.isChiusa());
                salva.setEnabled(caricato && !session.isChiusa());
                scrivi.setEnabled(caricato && !session.isChiusa());
            }
        };
        worker.execute();
    }

    private void salvaPreferito() {
        if (closed || worker != null || !caricato) return;
        salva.setEnabled(false); scrivi.setEnabled(false); aggiorna.setEnabled(false); status.setText("Salvataggio del preferito...");
        worker = new SwingWorker<Boolean, Void>() {
            @Override protected Boolean doInBackground() throws Exception { return session.aggiungiPreferito(id); }
            @Override protected void done() {
                worker = null; if (closed) return;
                try { status.setText(get() ? "Ristorante aggiunto ai preferiti." : "Ristorante gia presente nei preferiti."); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); status.setText("Operazione interrotta. Aggiorna i preferiti."); }
                catch (ExecutionException e) { status.setText(e.getCause() instanceof ErroreServizio error ? error.getMessage() : "Operazione non confermata. Verifica la connessione e aggiorna i preferiti."); }
                catch (java.util.concurrent.CancellationException e) { status.setText("Operazione annullata. Aggiorna i preferiti."); }
                salva.setEnabled(!session.isChiusa()); aggiorna.setEnabled(!session.isChiusa());
                scrivi.setEnabled(!session.isChiusa());
            }
        };
        worker.execute();
    }

    private void nuovaRecensione() {
        if (closed || worker != null || !caricato) return;
        if (editor != null) { editor.close(); remove(editor); }
        editor = new EditorRecensionePanel(session, id, titolo.getText(), null, false,
                () -> { firePropertyChange("recensioniCambiate", false, true); tornaDaEditor(true); }, pending -> tornaDaEditor(pending));
        add(editor, "editor"); cards.show(this, "editor");
    }
    private void tornaDaEditor(boolean aggiorna) {
        if (editor != null) { editor.close(); remove(editor); editor = null; }
        cards.show(this, "dettaglio");
        if (aggiorna) { tabs.setSelectedIndex(1); carica(); }
    }

    private void mostra(RistoranteDettaglio d) {
        var r = d.sintesi();
        titolo.setText(r.nome());
        titolo.setCaretPosition(0);
        StringBuilder text = new StringBuilder();
        campo(text, "Indirizzo", r.indirizzo()); campo(text, "Citta", r.citta()); campo(text, "Nazione", r.nazione());
        campo(text, "Cucina", r.cucina());
        campo(text, "Prezzo medio", r.prezzoMedioEuro() == null ? null : r.prezzoMedioEuro().toPlainString() + " EUR");
        campo(text, "Fascia prezzo", d.fasciaPrezzo());
        campo(text, "Delivery", r.delivery() ? "Si" : "No"); campo(text, "Prenotazione online", r.prenotazione() ? "Si" : "No");
        campo(text, "Latitudine", d.latitudine()); campo(text, "Longitudine", d.longitudine());
        campo(text, "Telefono", d.telefono()); campo(text, "Sito web", d.sitoWeb()); campo(text, "Pagina del locale", d.url());
        campo(text, "Riconoscimento", d.riconoscimento()); campo(text, "Green Star", d.greenStar());
        campo(text, "Servizi", d.servizi());
        campo(text, "Media recensioni", r.numeroRecensioni() == 0 ? null : String.format(Locale.ITALY, "%.1f / 5", r.mediaRecensioni()));
        campo(text, "Numero recensioni", r.numeroRecensioni());
        text.append("\nDescrizione\n").append(disponibile(d.descrizione()));
        informazioni.setText(text.toString()); informazioni.setCaretPosition(0);
        StringBuilder reviews = new StringBuilder();
        reviews.append("Media: ").append(r.numeroRecensioni() == 0 ? "N/D" : String.format(Locale.ITALY, "%.1f / 5", r.mediaRecensioni()))
                .append(" - Recensioni: ").append(r.numeroRecensioni()).append("\n\n");
        for (var v : d.recensioni()) {
            reviews.append(v.stelle()).append(" / 5 - ").append(v.autore() == null ? "Autore anonimo" : v.autore()).append('\n');
            reviews.append(v.testo()).append('\n');
            if (v.risposta() != null && !v.risposta().isBlank()) reviews.append("\nRisposta del gestore:\n").append(v.risposta()).append('\n');
            reviews.append("\n----------------------------------------\n\n");
        }
        if (d.recensioni().isEmpty()) reviews.append("Nessuna recensione disponibile.");
        recensioni.setText(reviews.toString());
        recensioni.setCaretPosition(0);
        tabs.setTitleAt(1, "Recensioni (" + r.numeroRecensioni() + ")");
    }

    private static String disponibile(Object value) { return value == null || value.toString().isBlank() ? "N/D" : value.toString(); }
    private static void campo(StringBuilder text, String label, Object value) { text.append(label).append(": ").append(disponibile(value)).append('\n'); }

    /** Non chiude la connessione condivisa: una risposta iniziata viene comunque drenata dal client. */
    @Override public void close() {
        closed = true;
        if (editor != null) editor.close();
        if (worker != null) worker.cancel(true);
    }
}
