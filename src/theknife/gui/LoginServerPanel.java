package theknife.gui;

import java.awt.*;
import java.util.Arrays;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import javax.swing.*;
import theknife.client.SessioneRemota;
import theknife.service.api.ErroreServizio;
import theknife.utils.Theme;

/** Form del login remoto. Nessun accesso a CSV/JDBC e nessuna richiesta di rete sul thread Swing. */
public final class LoginServerPanel extends JPanel implements AutoCloseable {
    private final JTextField host = new JTextField(18);
    private final JTextField port = new JTextField("5050", 6);
    private final JTextField username = new JTextField(18);
    private final JPasswordField password = new JPasswordField(18);
    private final JButton login = Theme.styledButton("Accedi");
    private final JButton cancel = Theme.styledButton("Annulla");
    private final JButton guest = Theme.styledButton("Continua come ospite");
    private final JButton register = Theme.styledButton("Crea account");
    private final CardLayout cards = new CardLayout();
    private final JPanel contenuto = new JPanel(new BorderLayout(0, 12));
    private RegisterServerPanel registrazione;
    private final JTextField luogo = new JTextField(18);
    private final JLabel status = new JLabel("Accedi oppure indica un luogo per continuare come ospite.");
    private final Consumer<SessioneRemota> onLogin;
    private final Runnable onCancel;
    private SessioneRemota attempt;
    private SwingWorker<Void, Void> worker;
    private boolean closed;

    public LoginServerPanel(String serverHost, int serverPort, Consumer<SessioneRemota> onLogin, Runnable onCancel) {
        this.onLogin = onLogin;
        this.onCancel = onCancel;
        setLayout(cards);
        contenuto.setOpaque(false);
        add(contenuto, "login");
        setBackground(Theme.BACKGROUND);
        setBorder(BorderFactory.createEmptyBorder(20, 24, 20, 24));
        JLabel title = new JLabel("TheKnife - Accedi", SwingConstants.CENTER);
        title.setFont(Theme.TITLE_FONT);
        title.setForeground(Theme.ACCENT);
        contenuto.add(title, BorderLayout.NORTH);
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        host.setText(serverHost);
        port.setText(Integer.toString(serverPort));
        JTextField[] fields = {host, port, username, password, luogo};
        String[] names = {"serverHost", "serverPort", "username", "password", "guestLuogo"};
        String[] labels = {"Indirizzo server:", "Porta server:", "Username:", "Password:", "Luogo (per ospite):"};
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(8, 8, 8, 8);
        c.fill = GridBagConstraints.HORIZONTAL;
        for (int i = 0; i < fields.length; i++) {
            fields[i].setName(names[i]);
            c.gridy = i;
            c.gridx = 0;
            c.weightx = 0;
            JLabel label = new JLabel(labels[i]);
            label.setLabelFor(fields[i]);
            form.add(label, c);
            c.gridx = 1;
            c.weightx = 1;
            form.add(fields[i], c);
        }
        contenuto.add(form, BorderLayout.CENTER);
        JPanel footer = new JPanel(new BorderLayout(0, 12));
        footer.setOpaque(false);
        status.setName("status");
        footer.add(status, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new GridLayout(2, 2, 8, 8));
        buttons.setOpaque(false);
        login.setName("login");
        cancel.setName("cancel");
        guest.setName("guest");
        register.setName("register");
        buttons.add(cancel);
        buttons.add(register);
        buttons.add(guest);
        buttons.add(login);
        footer.add(buttons, BorderLayout.SOUTH);
        contenuto.add(footer, BorderLayout.SOUTH);
        login.addActionListener(e -> accedi());
        password.addActionListener(e -> accedi());
        cancel.addActionListener(e -> { close(); onCancel.run(); });
        guest.addActionListener(e -> entra(true));
        register.addActionListener(e -> apriRegistrazione());
    }

    private void apriRegistrazione() {
        if (closed || worker != null) return;
        int serverPort;
        try {
            serverPort = Integer.parseInt(port.getText().strip());
            if (host.getText().isBlank() || serverPort < 1 || serverPort > 65535) throw new IllegalArgumentException();
        } catch (IllegalArgumentException e) { status.setText("Inserisci un indirizzo e una porta valida (1-65535)."); return; }
        password.setText("");
        if (registrazione != null) { registrazione.close(); remove(registrazione); }
        registrazione = new RegisterServerPanel(host.getText().strip(), serverPort, value -> {
            registrazione.close();
            username.setText(value);
            cards.show(this, "login");
            status.setText("Account creato. Inserisci la password per accedere.");
        }, pending -> {
            cards.show(this, "login");
            status.setText(pending ? "Registrazione interrotta. Verifica l'account con il login." : "Accedi oppure crea un account.");
        });
        add(registrazione, "registrazione");
        cards.show(this, "registrazione");
    }

    private void accedi() {
        entra(false);
    }
    private void entra(boolean ospite) {
        if (closed || worker != null) return;
        char[] chars = password.getPassword();
        String secret = new String(chars);
        Arrays.fill(chars, '\0');
        password.setText("");
        if (!ospite && (username.getText().isBlank() || secret.isBlank())) {
            status.setText("Inserisci username e password.");
            return;
        }
        if (ospite && (luogo.getText().isBlank() || luogo.getText().trim().length() > 255)) {
            status.setText("Indica un luogo valido per continuare come ospite.");
            return;
        }
        SessioneRemota pending;
        try {
            pending = new SessioneRemota(host.getText(), Integer.parseInt(port.getText().trim()));
        } catch (IllegalArgumentException ex) {
            status.setText("Inserisci un indirizzo e una porta valida (1-65535).");
            return;
        }
        attempt = pending;
        String user = username.getText().trim();
        String place = luogo.getText().trim();
        busy(true);
        status.setText("Accesso in corso...");
        worker = new SwingWorker<>() {
            @Override protected Void doInBackground() throws Exception {
                if (ospite) pending.ospite(place); else pending.login(user, secret);
                return null;
            }
            @Override protected void done() {
                worker = null;
                if (closed || isCancelled()) { pending.close(); return; }
                try {
                    get();
                    status.setText("Accesso riuscito.");
                    attempt = null; // trasferisce la connessione alla home, senza chiuderla
                    onLogin.accept(pending);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    errore(pending, "Accesso interrotto.");
                } catch (CancellationException ex) {
                    errore(pending, "Accesso annullato.");
                } catch (ExecutionException ex) {
                    Throwable cause = ex.getCause();
                    errore(pending, cause instanceof ErroreServizio service ? service.getMessage()
                            : "Connessione non riuscita. Verifica server, indirizzo e porta.");
                } catch (RuntimeException ex) {
                    errore(pending, "Impossibile aprire la home.");
                }
            }
        };
        worker.execute();
    }

    private void errore(SessioneRemota pending, String message) {
        pending.close();
        attempt = null;
        status.setText(message);
        busy(false);
    }

    private void busy(boolean busy) {
        host.setEnabled(!busy);
        port.setEnabled(!busy);
        username.setEnabled(!busy);
        password.setEnabled(!busy);
        luogo.setEnabled(!busy);
        guest.setEnabled(!busy);
        register.setEnabled(!busy);
        login.setEnabled(!busy);
    }

    /** Chiudere sul thread Swing insieme alla finestra. */
    @Override public void close() {
        closed = true;
        password.setText("");
        if (registrazione != null) registrazione.close();
        if (attempt != null) attempt.close();
        if (worker != null) worker.cancel(true);
    }
}
