package theknife.gui;

import java.awt.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.Arrays;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import javax.swing.*;
import theknife.client.SessioneRemota;
import theknife.common.dto.*;
import theknife.service.api.ErroreServizio;
import theknife.utils.Theme;

/** Registrazione remota: solo I/O in background, nessun accesso a JDBC o CSV dalla GUI. */
public final class RegisterServerPanel extends JPanel implements AutoCloseable {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(ResolverStyle.STRICT);
    private final String host;
    private final int port;
    private final Consumer<String> onRegistered;
    private final Consumer<Boolean> onBack;
    private final JTextField nome = new JTextField(20), cognome = new JTextField(20), domicilio = new JTextField(20),
            username = new JTextField(20), nascita = new JTextField(20);
    private final JPasswordField password = new JPasswordField(20), conferma = new JPasswordField(20);
    private final JComboBox<String> ruolo = new JComboBox<>(new String[] {"Cliente", "Gestore"});
    private final JButton invia = Theme.styledButton("Crea account"), back = Theme.styledButton("Torna al login");
    private final JTextArea status = new JTextArea();
    private SwingWorker<Integer, Void> worker;
    private SessioneRemota attempt;
    private boolean closed;

    public RegisterServerPanel(String host, int port, Consumer<String> onRegistered, Consumer<Boolean> onBack) {
        this.host = host; this.port = port; this.onRegistered = onRegistered; this.onBack = onBack;
        setLayout(new BorderLayout(8, 12));
        setBackground(Theme.BACKGROUND);
        JPanel header = new JPanel(new BorderLayout(0, 6));
        header.setOpaque(false);
        JLabel title = new JLabel("TheKnife - Crea account", SwingConstants.CENTER);
        title.setFont(Theme.TITLE_FONT); title.setForeground(Theme.ACCENT);
        header.add(title, BorderLayout.NORTH);
        JTextField server = new JTextField("Server: " + host + ":" + port);
        server.setEditable(false); server.setBorder(BorderFactory.createEmptyBorder()); server.setOpaque(false);
        header.add(server, BorderLayout.SOUTH);
        add(header, BorderLayout.NORTH);
        JComponent[] fields = {nome, cognome, domicilio, username, nascita, ruolo, password, conferma};
        String[] names = {"registerNome", "registerCognome", "registerDomicilio", "registerUsername", "registerBirth", "registerRole", "registerPassword", "registerConfirm"};
        String[] labels = {"Nome*", "Cognome*", "Domicilio*", "Username*", "Nascita (gg/mm/aaaa, facoltativa)", "Ruolo*", "Password*", "Conferma password*"};
        JPanel form = new JPanel(new GridBagLayout()); form.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.fill = GridBagConstraints.HORIZONTAL; c.weightx = 0.5;
        for (int i = 0; i < fields.length; i++) {
            fields[i].setName(names[i]);
            c.gridx = i % 2; c.gridy = (i / 2) * 2;
            c.insets = new Insets(3, 8, 2, 8);
            JLabel label = new JLabel(labels[i]); label.setLabelFor(fields[i]); form.add(label, c);
            c.gridy++; c.insets = new Insets(0, 8, 8, 8); form.add(fields[i], c);
        }
        c.gridx = 0; c.gridy = 8; c.gridwidth = 2; c.weighty = 1;
        form.add(Box.createVerticalGlue(), c);
        JScrollPane scroll = new JScrollPane(form, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createEmptyBorder()); scroll.getViewport().setBackground(Theme.BACKGROUND);
        scroll.setPreferredSize(new Dimension(640, 280));
        add(scroll, BorderLayout.CENTER);
        JPanel footer = new JPanel(new BorderLayout(0, 6)); footer.setOpaque(false);
        status.setName("registerStatus"); status.setEditable(false); status.setLineWrap(true); status.setWrapStyleWord(true);
        status.setOpaque(false); status.setFont(Theme.NORMAL_FONT); status.setPreferredSize(new Dimension(100, 48));
        status.setText("I campi con * sono obbligatori. Dopo la creazione potrai effettuare il login.");
        footer.add(status, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT)); buttons.setOpaque(false);
        invia.setName("registerSubmit"); back.setName("registerBack"); buttons.add(back); buttons.add(invia);
        footer.add(buttons, BorderLayout.SOUTH); add(footer, BorderLayout.SOUTH);
        invia.addActionListener(e -> registra()); conferma.addActionListener(e -> registra());
        back.addActionListener(e -> { boolean pending = worker != null; close(); onBack.accept(pending); });
    }

    private void registra() {
        if (closed || worker != null) return;
        char[] chars = password.getPassword(), confirmation = conferma.getPassword();
        DatiRegistrazione dati;
        try {
            if (!Arrays.equals(chars, confirmation)) throw new IllegalArgumentException("Le password non coincidono.");
            LocalDate birth;
            try { birth = nascita.getText().isBlank() ? null : LocalDate.parse(nascita.getText().strip(), DATE); }
            catch (java.time.DateTimeException e) { throw new IllegalArgumentException("Data di nascita non valida: usa gg/mm/aaaa."); }
            dati = new DatiRegistrazione(nome.getText().strip(), cognome.getText().strip(), domicilio.getText().strip(),
                    username.getText().strip(), new String(chars), birth,
                    ruolo.getSelectedIndex() == 0 ? ProfiloUtente.Ruolo.CLIENTE : ruolo.getSelectedIndex() == 1 ? ProfiloUtente.Ruolo.RISTORATORE : null);
            dati.valida();
        } catch (IllegalArgumentException e) { status.setText(e.getMessage()); return; }
        finally {
            Arrays.fill(chars, '\0'); Arrays.fill(confirmation, '\0'); password.setText(""); conferma.setText("");
        }
        SessioneRemota pending = new SessioneRemota(host, port);
        attempt = pending;
        busy(true);
        status.setText("Registrazione in corso...");
        worker = new SwingWorker<>() {
            @Override protected Integer doInBackground() throws Exception { return pending.registra(dati); }
            @Override protected void done() {
                worker = null; attempt = null; pending.close();
                if (closed || isCancelled()) return;
                try {
                    get();
                    status.setText("Account creato.");
                    onRegistered.accept(dati.username());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt(); status.setText("Registrazione interrotta. Verifica l'account con il login."); busy(false);
                } catch (ExecutionException e) {
                    status.setText(e.getCause() instanceof ErroreServizio error ? error.getMessage()
                            : "Registrazione non confermata. Verifica il server o prova ad accedere prima di ripetere.");
                    busy(false);
                } catch (java.util.concurrent.CancellationException e) {
                    status.setText("Registrazione interrotta. Verifica l'account con il login."); busy(false);
                }
            }
        };
        worker.execute();
    }

    private void busy(boolean busy) {
        for (JComponent field : new JComponent[] {nome, cognome, domicilio, username, nascita, ruolo, password, conferma, invia}) field.setEnabled(!busy);
    }

    /** Interrompe l'attesa; una scrittura gia confermata dal DB non viene annullata chiudendo il socket. */
    @Override public void close() {
        closed = true; password.setText(""); conferma.setText("");
        if (attempt != null) attempt.close();
        if (worker != null) worker.cancel(true);
    }
}
