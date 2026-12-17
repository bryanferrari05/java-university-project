package theknife.gui;

import java.awt.*;
import javax.swing.*;
import theknife.client.SessioneRemota;
import theknife.common.dto.ProfiloUtente;
import theknife.utils.Theme;

/** Home remota con ricerca e preferiti personali; non importa controller o modelli CSV. */
public final class HomeServerPanel extends JPanel implements AutoCloseable {
    private final SessioneRemota session;
    private final Runnable onLogout;
    private final JLabel status = new JLabel("Sessione attiva");
    private final JButton verify = Theme.styledButton("Verifica connessione");
    private final JButton logout = Theme.styledButton("Logout");
    private final Timer heartbeat;
    private SwingWorker<Void, Void> worker;
    private boolean closed;
    private final ProfiloUtente profile;
    private final RicercaServerPanel search;
    private final PreferitiServerPanel favorites;
    private final MieRecensioniServerPanel reviews;

    public HomeServerPanel(SessioneRemota session, Runnable onLogout) {
        this.session = session;
        this.onLogout = onLogout;
        profile = session.getProfilo();
        setLayout(new BorderLayout(0, 20));
        setBackground(Theme.BACKGROUND);
        setBorder(BorderFactory.createEmptyBorder(24, 28, 24, 28));
        JLabel title = new JLabel("TheKnife - Benvenuto", SwingConstants.CENTER);
        title.setFont(Theme.TITLE_FONT);
        title.setForeground(Theme.ACCENT);
        add(title, BorderLayout.NORTH);
        JPanel data = new JPanel(new GridLayout(0, 1, 0, 12));
        data.setOpaque(false);
        aggiungi(data, "Username", profile == null ? "Ospite" : profile.username(), "profileUsername");
        aggiungi(data, "Nome", profile == null ? "" : profile.nome(), "profileNome");
        aggiungi(data, "Cognome", profile == null ? "" : profile.cognome(), "profileCognome");
        aggiungi(data, "Ruolo", profile == null ? "Ospite" : profile.ruolo() == ProfiloUtente.Ruolo.CLIENTE ? "Cliente" : "Ristoratore", "profileRuolo");
        aggiungi(data, "Domicilio", session.getLuogoIniziale(), "profileDomicilio");
        data.add(new JLabel(profile == null ? "Accedi come cliente per scrivere recensioni e salvare preferiti."
                : profile.ruolo() == ProfiloUtente.Ruolo.CLIENTE ? "Gestisci le tue recensioni nella scheda Le mie recensioni."
                : "Le funzioni di gestione dei ristoranti saranno disponibili nel prossimo aggiornamento."));
        search = new RicercaServerPanel(session);
        JTabbedPane tabs = new JTabbedPane();
        tabs.setName("homeTabs");
        tabs.addTab("Ristoranti", search);
        favorites = profile != null && profile.ruolo() == ProfiloUtente.Ruolo.CLIENTE ? new PreferitiServerPanel(session) : null;
        if (favorites != null) {
            tabs.addTab("Preferiti", favorites);
            tabs.addChangeListener(e -> { if (tabs.getSelectedComponent() == favorites) favorites.attiva(); });
            favorites.addPropertyChangeListener("recensioniCambiate", e -> search.segnalaRecensioniCambiate());
        }
        reviews = profile != null && profile.ruolo() == ProfiloUtente.Ruolo.CLIENTE ? new MieRecensioniServerPanel(session) : null;
        if (reviews != null) {
            tabs.addTab("Le mie recensioni", reviews);
            tabs.addChangeListener(e -> { if (tabs.getSelectedComponent() == reviews) reviews.ingresso(); });
            reviews.addPropertyChangeListener("recensioniCambiate", e -> search.segnalaRecensioniCambiate());
        }
        tabs.addChangeListener(e -> { if (tabs.getSelectedComponent() == search) search.aggiornaSeNecessario(); });
        tabs.addTab("Profilo", data);
        add(tabs, BorderLayout.CENTER);
        if (profile == null) logout.setText("Torna al login");
        JPanel footer = new JPanel(new BorderLayout(8, 8));
        footer.setOpaque(false);
        status.setName("status");
        footer.add(status, BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        actions.setOpaque(false);
        verify.setName("verify");
        logout.setName("logout");
        actions.add(verify);
        actions.add(logout);
        footer.add(actions, BorderLayout.SOUTH);
        add(footer, BorderLayout.SOUTH);
        verify.addActionListener(e -> verifica());
        logout.addActionListener(e -> termina());
        // ME mantiene attiva e controlla la stessa sessione; mai I/O sul thread del Timer.
        heartbeat = new Timer(20_000, e -> verifica());
    }

    private static void aggiungi(JPanel panel, String label, String value, String name) {
        JPanel row = new JPanel(new BorderLayout(16, 0));
        row.setOpaque(false);
        row.add(new JLabel(label + ":"), BorderLayout.WEST);
        JTextField field = new JTextField(value == null ? "" : value);
        field.setEditable(false);
        field.setName(name);
        row.add(field, BorderLayout.CENTER);
        panel.add(row);
    }

    private void verifica() {
        if (closed || worker != null || session.isChiusa()) return;
        verify.setEnabled(false);
        logout.setEnabled(false);
        status.setText("Verifica sessione...");
        worker = new SwingWorker<>() {
            @Override protected Void doInBackground() throws Exception {
                if (profile == null) session.ping();
                else {
                    ProfiloUtente current = session.verifica();
                    if (current.id() != profile.id() || current.ruolo() != profile.ruolo()) {
                        throw new java.io.IOException("Sessione diversa da quella aperta");
                    }
                }
                return null;
            }
            @Override protected void done() {
                worker = null;
                if (closed) return;
                try {
                    get();
                    status.setText("Sessione attiva");
                    verify.setEnabled(true);
                } catch (Exception e) {
                    if (e instanceof InterruptedException) Thread.currentThread().interrupt();
                    session.close();
                    heartbeat.stop();
                    status.setText("Connessione o sessione terminata. Accedi nuovamente.");
                    logout.setText("Torna al login");
                }
                logout.setEnabled(true);
            }
        };
        worker.execute();
    }

    private void termina() {
        if (closed || worker != null) return;
        heartbeat.stop();
        verify.setEnabled(false);
        logout.setEnabled(false);
        status.setText("Chiusura sessione...");
        worker = new SwingWorker<>() {
            @Override protected Void doInBackground() {
                try { session.logout(); } catch (Exception ignored) { session.close(); }
                return null;
            }
            @Override protected void done() {
                worker = null;
                if (closed) return;
                close();
                onLogout.run();
            }
        };
        worker.execute();
    }

    @Override public void addNotify() { super.addNotify(); if (!closed) heartbeat.start(); }
    @Override public void removeNotify() { heartbeat.stop(); super.removeNotify(); }
    @Override public void close() {
        closed = true;
        heartbeat.stop();
        session.close();
        search.close();
        if (favorites != null) favorites.close();
        if (reviews != null) reviews.close();
        if (worker != null) worker.cancel(true);
    }
}
