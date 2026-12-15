package theknife;

import java.awt.Component;
import java.awt.Container;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.*;
import theknife.client.SessioneRemota;
import theknife.gui.LoginServerPanel;
import theknife.gui.HomeServerPanel;
import theknife.gui.components.SectionPanels;
import theknife.network.ProtocolloCollegamento;

/** Prove Swing senza finestre, con login JDBC reale e controlli del ciclo di vita. */
public final class GuiLoginChecks {
    private static int checks;
    public static void run(int port, String password) throws Exception {
        AtomicReference<SessioneRemota> first = new AtomicReference<>(), second = new AtomicReference<>();
        CountDownLatch logged = new CountDownLatch(2);
        AtomicReference<Throwable> callbackError = new AtomicReference<>();
        AtomicReference<LoginServerPanel> a = new AtomicReference<>(), b = new AtomicReference<>();
        Object legacyUser = SectionPanels.CURRENT_USER;
        try {
            SwingUtilities.invokeAndWait(() -> {
                a.set(panel(port, first, logged, callbackError));
                b.set(panel(port, second, logged, callbackError));
                fill(a.get(), "cliente_prova", password);
                fill(b.get(), "gestore_prova", password);
                check(!find(a.get(), "login", JButton.class).isEnabled(), "Invio duplicato disabilitato");
                check(find(a.get(), "password", JPasswordField.class).getPassword().length == 0, "Password rimossa dal form");
            });
            CountDownLatch responsive = new CountDownLatch(1);
            SwingUtilities.invokeLater(responsive::countDown);
            check(responsive.await(1, TimeUnit.SECONDS), "EDT disponibile durante login");
            check(logged.await(8, TimeUnit.SECONDS), "Due login grafici completati");
            if (callbackError.get() != null) throw new AssertionError(callbackError.get());
            check(first.get().getProfilo().username().equals("cliente_prova"), "Profilo cliente grafico");
            check(second.get().getProfilo().username().equals("gestore_prova"), "Profilo gestore grafico");
            SwingUtilities.invokeAndWait(() -> { a.get().close(); b.get().close(); });
            check(!first.get().isChiusa(), "Login trasferisce la connessione alla home");
            check(first.get().verifica().username().equals("cliente_prova"), "Sessione trasferita valida sul server");
            AtomicReference<HomeServerPanel> home = new AtomicReference<>();
            CountDownLatch logout = new CountDownLatch(1);
            SwingUtilities.invokeAndWait(() -> {
                home.set(new HomeServerPanel(first.get(), logout::countDown));
                check(find(home.get(), "profileUsername", JTextField.class).getText().equals("cliente_prova"), "Home mostra username remoto");
                check(find(home.get(), "profileRuolo", JTextField.class).getText().equals("Cliente"), "Home mostra ruolo remoto");
                check(SectionPanels.CURRENT_USER == legacyUser, "Sessione remota non modifica stato CSV");
                check(!hasButton(home.get(), "Preferiti") && !hasButton(home.get(), "Recensioni"), "Nessuna azione CSV nella home remota");
                preview(a.get(), "login.png", 650, 400);
                preview(home.get(), "home.png", 800, 480);
                find(home.get(), "logout", JButton.class).doClick();
            });
            check(logout.await(5, TimeUnit.SECONDS), "Logout GUI completa in background");
            check(first.get().isChiusa(), "Logout chiude socket e profilo");
            check(second.get().verifica().username().equals("gestore_prova"), "Logout GUI non influenza altra GUI");
            SwingUtilities.invokeAndWait(() -> home.get().close());

            AtomicReference<LoginServerPanel> failed = new AtomicReference<>();
            CountDownLatch rejected = new CountDownLatch(1);
            SwingUtilities.invokeAndWait(() -> {
                failed.set(new LoginServerPanel("127.0.0.1", port, session -> {
                    session.close(); callbackError.set(new AssertionError("Password errata accettata"));
                }, () -> { }));
                find(failed.get(), "status", JLabel.class).addPropertyChangeListener("text", e -> {
                    if ("Credenziali non valide".equals(e.getNewValue())) rejected.countDown();
                });
                fill(failed.get(), "cliente_prova", "errata");
            });
            check(rejected.await(5, TimeUnit.SECONDS), "Errore credenziali mostrato nella GUI");
            SwingUtilities.invokeAndWait(() -> {
                check(find(failed.get(), "login", JButton.class).isEnabled(), "Form riutilizzabile dopo errore");
                failed.get().close();
            });
            if (callbackError.get() != null) throw new AssertionError(callbackError.get());
        } finally {
            SwingUtilities.invokeAndWait(() -> { if (a.get() != null) a.get().close(); if (b.get() != null) b.get().close(); });
            if (first.get() != null) first.get().close();
            if (second.get() != null) second.get().close();
        }
        cancellation();
        System.out.println("GUI login: " + checks + " verifiche superate.");
    }

    private static LoginServerPanel panel(int port, AtomicReference<SessioneRemota> result,
            CountDownLatch done, AtomicReference<Throwable> failure) {
        return new LoginServerPanel("127.0.0.1", port, session -> {
            if (!SwingUtilities.isEventDispatchThread()) failure.set(new AssertionError("Callback fuori EDT"));
            result.set(session);
            done.countDown();
        }, () -> { });
    }

    private static void cancellation() throws Exception {
        try (ServerSocket stalled = new ServerSocket(0)) {
            stalled.setSoTimeout(5_000);
            CountDownLatch received = new CountDownLatch(1);
            CompletableFuture<Boolean> closed = CompletableFuture.supplyAsync(() -> {
                try (Socket socket = stalled.accept()) {
                    socket.setSoTimeout(5_000);
                    ProtocolloCollegamento.leggi(socket.getInputStream());
                    received.countDown();
                    return socket.getInputStream().read() == -1;
                } catch (Exception e) { throw new RuntimeException(e); }
            });
            AtomicReference<LoginServerPanel> panel = new AtomicReference<>();
            SwingUtilities.invokeAndWait(() -> {
                panel.set(new LoginServerPanel("127.0.0.1", stalled.getLocalPort(), SessioneRemota::close, () -> { }));
                fill(panel.get(), "cliente", "password di prova");
            });
            try {
                check(received.await(3, TimeUnit.SECONDS), "Login in attesa di risposta");
                SwingUtilities.invokeAndWait(() -> panel.get().close());
                check(closed.get(3, TimeUnit.SECONDS), "Chiusura durante login interrompe il socket");
            } finally { SwingUtilities.invokeAndWait(() -> panel.get().close()); }
        }
    }

    private static void fill(LoginServerPanel panel, String username, String password) {
        find(panel, "username", JTextField.class).setText(username);
        find(panel, "password", JPasswordField.class).setText(password);
        find(panel, "login", JButton.class).doClick();
    }

    private static <T extends Component> T find(Component root, String name, Class<T> type) {
        if (name.equals(root.getName()) && type.isInstance(root)) return type.cast(root);
        if (root instanceof Container parent) {
            for (Component child : parent.getComponents()) {
                try { return find(child, name, type); } catch (IllegalArgumentException ignored) { }
            }
        }
        throw new IllegalArgumentException("Componente assente: " + name);
    }

    private static boolean hasButton(Component root, String text) {
        if (root instanceof JButton button && button.getText().contains(text)) return true;
        if (root instanceof Container parent) for (Component child : parent.getComponents()) if (hasButton(child, text)) return true;
        return false;
    }

    private static void preview(JPanel panel, String name, int width, int height) {
        String path = System.getenv("THEKNIFE_GUI_PREVIEW");
        if (path == null) return;
        try {
            panel.setSize(width, height);
            layout(panel);
            var image = new java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_RGB);
            var graphics = image.createGraphics();
            panel.printAll(graphics);
            graphics.dispose();
            javax.imageio.ImageIO.write(image, "png", new java.io.File(path, name));
        } catch (java.io.IOException e) { throw new RuntimeException(e); }
    }
    private static void layout(Container parent) {
        parent.doLayout();
        for (Component child : parent.getComponents()) if (child instanceof Container container) layout(container);
    }
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
        checks++;
    }
}
