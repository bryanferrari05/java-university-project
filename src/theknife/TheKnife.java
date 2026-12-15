package theknife;

import javax.swing.SwingUtilities;
import theknife.gui.StartFrame;
import theknife.gui.LoginServerFrame;

/**
 * Application entry point that launches the UI.
 *
 * @author Bryan Ferrari
 * @author Jacopo Fabbri
 */
public class TheKnife {

    /**
     * Creates a new TheKnife instance.
     */
    public TheKnife() {
    }
    /**
     * Starts the Swing UI on the EDT.
     *
     * @param args command-line arguments
     */
    public static void main(String[] args) {
        if (args.length == 1 && args[0].equals("--csv")) {
            SwingUtilities.invokeLater(StartFrame::new);
        } else if (args.length == 0) {
            SwingUtilities.invokeLater(LoginServerFrame::new);
        } else {
            System.err.println("Uso: TheKnife [--csv]");
        }
    }
}
