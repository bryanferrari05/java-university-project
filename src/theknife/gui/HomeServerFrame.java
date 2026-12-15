package theknife.gui;

import javax.swing.*;
import theknife.client.SessioneRemota;

/** La finestra possiede la connessione fino a logout o chiusura. */
public final class HomeServerFrame extends JFrame {
    private final HomeServerPanel panel;
    public HomeServerFrame(SessioneRemota session) {
        super("TheKnife - Home");
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        panel = new HomeServerPanel(session, () -> {
            dispose();
            new LoginServerFrame(session.getHost(), session.getPorta());
        });
        setContentPane(panel);
        pack();
        setMinimumSize(new java.awt.Dimension(1000, 660));
        setLocationRelativeTo(null);
        setVisible(true);
    }
    @Override public void dispose() {
        if (panel != null) panel.close();
        super.dispose();
    }
}
