package theknife.gui;

import javax.swing.*;
import theknife.client.SessioneRemota;

/** Finestra di ingresso del client grafico remoto. */
public final class LoginServerFrame extends JFrame {
    private final LoginServerPanel panel;
    public LoginServerFrame() { this("127.0.0.1", 5050); }
    public LoginServerFrame(String host, int port) {
        super("TheKnife - Login server");
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        panel = new LoginServerPanel(host, port, this::apriHome, this::dispose);
        setContentPane(panel);
        pack();
        setMinimumSize(new java.awt.Dimension(760, 560));
        setLocationRelativeTo(null);
        setVisible(true);
    }
    private void apriHome(SessioneRemota session) {
        try { new HomeServerFrame(session); dispose(); }
        catch (RuntimeException e) { session.close(); throw e; }
    }
    @Override public void dispose() {
        if (panel != null) panel.close();
        super.dispose();
    }
}
