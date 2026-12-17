package theknife;

import java.awt.Component;
import java.awt.Container;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.*;
import theknife.client.*;
import theknife.common.dto.*;
import theknife.database.*;
import theknife.gui.*;
import theknife.gui.components.SectionPanels;
import theknife.network.*;
import theknife.server.ServerTK;
import theknife.service.*;
import theknife.service.api.ErroreServizio;
import static theknife.service.api.ErroreServizio.Codice.*;

/** Prove reali CRUD, proprieta e concorrenza recensioni sul cluster isolato del runner. */
public final class ReviewsJdbcChecks {
    private static int checks;
    private static final String A = "recensioni_a", B = "recensioni_b", VERSION = "0".repeat(64);
    private static final String LONG = "È buono!\t\n' OR 1=1 -- <html> testo letterale. ".repeat(900);

    public static void run(int port, ConfigurazioneDatabase config, String password) throws Exception {
        var users = new ServizioUtenti(new UtenteRepository(config));
        int userA = users.registraUtente("Anna", "Recensioni", "Como", A, password, "cliente");
        int userB = users.registraUtente("Bruno", "Recensioni", "Como", B, password, "cliente");
        var service = new RecensioniJdbc(config);
        expected(NON_AUTENTICATO, () -> service.mie(null));
        try (var a = client(port, A, password); var b = client(port, B, password); var guest = new ClientTK("127.0.0.1", port)) {
            expected(NON_AUTENTICATO, guest::mieRecensioni);
            expected(NON_AUTENTICATO, () -> guest.inserisciRecensione(2, data(4, LONG)));
            expected(NON_AUTENTICATO, () -> guest.modificaRecensione(1, VERSION, data(4, "test")));
            expected(NON_AUTENTICATO, () -> guest.eliminaRecensione(1, VERSION));
            check(guest.invia("PING").equals("PONG"), "Upload non autorizzato drenato senza desincronizzazione");
            check(a.mieRecensioni().isEmpty() && b.mieRecensioni().isEmpty(), "Liste iniziali vuote e personali");
            int one = a.inserisciRecensione(2, data(4, LONG));
            int two = a.inserisciRecensione(2, data(2, "Seconda visita"));
            int other = b.inserisciRecensione(2, data(5, "Recensione del secondo cliente"));
            check(one != two && a.mieRecensioni().size() == 2, "Piu recensioni dello stesso cliente per ristorante consentite");
            var first = review(a, one);
            check(first.idRistorante() == 2 && first.ristorante().equals("Senza prezzo") && first.testo().equals(LONG), "Testi lunghi Unicode, TAB e newline persistiti senza alterazioni");
            check(b.mieRecensioni().size() == 1 && b.mieRecensioni().get(0).id() == other, "Lettura isolata fra autori");
            stats(a, 2, 3, 11.0 / 3);
            check(guest.dettaglio(2).recensioni().stream().allMatch(r -> r.autore() == null), "Nuove recensioni anonime per gli ospiti");
            expected(ACCESSO_NEGATO, () -> b.modificaRecensione(one, first.versione(), data(1, "Non mia")));
            expected(ACCESSO_NEGATO, () -> b.eliminaRecensione(one, first.versione()));
            response(config, one, "Grazie per la visita");
            a.modificaRecensione(one, first.versione(), data(5, LONG + "Aggiornamento"));
            var changed = review(a, one);
            check(changed.risposta().equals("Grazie per la visita") && changed.stelle() == 5 && changed.testo().equals(LONG + "Aggiornamento"), "Modifica dopo risposta consentita e risposta conservata");
            expected(CONFLITTO, () -> a.modificaRecensione(one, first.versione(), data(1, "Versione vecchia")));
            expected(CONFLITTO, () -> a.eliminaRecensione(one, first.versione()));
            response(config, one, "Risposta aggiornata");
            a.eliminaRecensione(one, changed.versione());
            check(a.mieRecensioni().size() == 1 && count(config, one) == 0, "Eliminazione dopo risposta consentita");
            stats(a, 2, 2, 3.5);
            var second = review(a, two); a.modificaRecensione(two, second.versione(), data(1, "Giudizio aggiornato"));
            stats(a, 2, 2, 3);
            a.eliminaRecensione(two, review(a, two).versione()); stats(a, 2, 1, 5);
            check(b.mieRecensioni().get(0).id() == other, "Le operazioni non alterano la recensione altrui");
            b.eliminaRecensione(other, review(b, other).versione()); stats(a, 2, 0, 0);
            check(a.cerca(new FiltriRicerca("Como", "Senza prezzo", "", null, null, false, false, 1.0)).isEmpty(), "Rimozione ultima recensione aggiorna filtro sulla media");
            expected(NON_TROVATO, () -> a.eliminaRecensione(two, second.versione()));
            expected(NON_TROVATO, () -> a.modificaRecensione(Integer.MAX_VALUE, VERSION, data(4, "Assente")));
            expected(NON_TROVATO, () -> a.inserisciRecensione(Integer.MAX_VALUE, data(4, "Assente")));
            var actor = a.profilo();
            for (DatiRecensione invalid : List.of(data(0, "test"), data(6, "test"), data(3, " \t\n"), data(3, "NUL\0"), data(3, "x".repeat(DatiRecensione.MAX_TESTO_BYTES + 1)))) {
                expected(DATI_NON_VALIDI, () -> service.inserisci(actor, 2, invalid));
            }
            expected(DATI_NON_VALIDI, () -> service.modifica(actor, 1, VERSION, null));
            expected(DATI_NON_VALIDI, () -> a.modificaRecensione(1, null, data(4, "test")));
            expected(DATI_NON_VALIDI, () -> a.eliminaRecensione(1, "versione errata"));
            check(a.invia("TK1\tREVIEW_DELETE\t1\t" + VERSION + "\t" + userB).startsWith("TK1\tERROR\tDATI_NON_VALIDI\t"), "ID autore aggiuntivo rifiutato in eliminazione");
            a.logout(); expected(NON_AUTENTICATO, a::mieRecensioni);
            expected(NON_AUTENTICATO, () -> a.inserisciRecensione(2, data(4, "Dopo logout")));
            a.login(A, password); expected(CREDENZIALI_NON_VALIDE, () -> a.login(A, "errata"));
            expected(NON_AUTENTICATO, a::mieRecensioni);
            var gestore = a.login("gestore_prova", password);
            expected(ACCESSO_NEGATO, a::mieRecensioni);
            expected(ACCESSO_NEGATO, () -> a.inserisciRecensione(2, data(3, "Gestore")));
            expected(ACCESSO_NEGATO, () -> a.modificaRecensione(1, VERSION, data(3, "Gestore")));
            expected(ACCESSO_NEGATO, () -> a.eliminaRecensione(1, VERSION));
            expected(ACCESSO_NEGATO, () -> service.mie(gestore));
        }
        rawValidation(port, config, password, userA);
        largeAndPersistent(port, config, password);
        concurrent(port, password);
        volume(port, config, password, userA);
        databaseFailure(port, config, password);
        clear(config, userA); clear(config, userB);
        gui(port, config, password, userA, userB);
        restrictedGui(port, password);
        malformedResponses();
        unavailable(config, password);
        System.out.println("Scrittura recensioni TCP/JDBC/GUI: " + checks + " verifiche superate.");
    }

    private static void rawValidation(int port, ConfigurazioneDatabase config, String password, int userA) throws Exception {
        for (var invalid : List.of(data(6, "test"), data(0, "test"), data(3, " \t\n"), data(3, "test\0"))) {
            check(raw(port, password, ProtocolloRecensioni.scrittura(ProtocolloRecensioni.AGGIUNGI, 2, null, invalid), false)
                    .startsWith("TK1\tERROR\tDATI_NON_VALIDI\t"), "Validazione del contenuto ripetuta sul server");
        }
        check(raw(port, password, List.of("TK1\tMY_REVIEWS\t2"), false).startsWith("TK1\tERROR\tDATI_NON_VALIDI\t"), "Impossibile richiedere le recensioni di un altro utente");
        for (List<String> lines : List.of(
                List.of("TK1\tREVIEW_ADD\t2\t4\t99999999"),
                List.of("TK1\tREVIEW_ADD\t2\t4\t1\t" + userA),
                List.of("TK1\tREVIEW_ADD\t2\t4\t1", "TK1\tREVIEW_DATA\t/w=="),
                List.of("TK1\tREVIEW_ADD\t2\t4\t2", "TK1\tREVIEW_DATA\tdGVzdA=="))) {
            check(raw(port, password, lines, true).equals("ERROR COLLEGAMENTO"), "Upload malformato o incompleto chiude la connessione");
        }
        check(total(config, userA) == 0, "Nessuna scrittura parziale dopo richieste invalide");
    }
    private static String raw(int port, String password, List<String> lines, boolean framing) throws Exception {
        try (Socket socket = new Socket("127.0.0.1", port)) {
            socket.setSoTimeout(5000); var input = new java.io.BufferedInputStream(socket.getInputStream());
            ProtocolloCollegamento.scrivi(socket.getOutputStream(), ProtocolloAutenticazione.login(A, password));
            ProtocolloAutenticazione.leggiProfilo(ProtocolloCollegamento.leggi(input), "LOGIN");
            for (String line : lines) ProtocolloCollegamento.scrivi(socket.getOutputStream(), line);
            if (framing) socket.shutdownOutput();
            String result = ProtocolloCollegamento.leggi(input);
            if (framing) check(ProtocolloCollegamento.leggi(input) == null, "Connessione malformata terminata");
            else { ProtocolloCollegamento.scrivi(socket.getOutputStream(), "PING"); check(ProtocolloCollegamento.leggi(input).equals("PONG"), "Payload invalido drenato prima della risposta"); }
            return result;
        }
    }

    private static void largeAndPersistent(int port, ConfigurazioneDatabase config, String password) throws Exception {
        String text = "è".repeat(DatiRecensione.MAX_TESTO_BYTES / 2);
        var frames = ProtocolloRecensioni.scrittura(ProtocolloRecensioni.AGGIUNGI, 2, null, data(4, text));
        check(frames.size() > 2 && frames.stream().allMatch(s -> s.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= ProtocolloCollegamento.MAX_BYTES), "Upload di 1 MiB UTF-8 rispetta il limite per messaggio");
        int id;
        try (var a = client(port, A, password)) { id = a.inserisciRecensione(2, data(4, text)); }
        try (var server = new ServerTK("127.0.0.1", 0, 2, 10_000, new AutenticazioneJdbc(config), null, null, null, null, new RecensioniJdbc(config))) {
            var loop = CompletableFuture.runAsync(() -> { try { server.esegui(); } catch (Exception e) { throw new RuntimeException(e); } });
            try (var a = client(server.getPorta(), A, password)) {
                var r = review(a, id); check(r.testo().equals(text), "Recensione lunga persistita anche per una nuova istanza server");
                a.modificaRecensione(id, r.versione(), data(5, LONG));
                check(review(a, id).testo().equals(LONG), "Modifica multipart senza troncamenti");
                a.eliminaRecensione(id, review(a, id).versione());
            } finally { server.close(); }
            loop.get(5, TimeUnit.SECONDS);
        }
    }

    private static void concurrent(int port, String password) throws Exception {
        try (var a = client(port, A, password)) {
            int id = a.inserisciRecensione(2, data(4, "Originale")); String version = review(a, id).versione();
            var first = pair(port, password, id, version, false, false);
            check(first.stream().filter("OK"::equals).count() == 1 && first.contains("CONFLITTO"), "Due modifiche da stessa versione: una sola riesce");
            var current = review(a, id);
            check(current.testo().startsWith("Concorrente"), "Il contenuto vincente non viene sovrascritto");
            var deletes = pair(port, password, id, current.versione(), true, true);
            check(deletes.stream().filter("OK"::equals).count() == 1 && deletes.contains("NON_TROVATO"), "Due eliminazioni simultanee: nessuna seconda cancellazione");
            int other = a.inserisciRecensione(2, data(4, "Originale"));
            var mixed = pair(port, password, other, review(a, other).versione(), false, true);
            check(mixed.stream().filter("OK"::equals).count() == 1 && (mixed.contains("CONFLITTO") || mixed.contains("NON_TROVATO")), "Modifica ed eliminazione concorrenti non perdono aggiornamenti");
            var remaining = a.mieRecensioni().stream().filter(r -> r.id() == other).findFirst();
            check(remaining.isPresent() == mixed.get(0).equals("OK"), "Stato finale coerente con operazione vincente");
            if (remaining.isPresent()) a.eliminaRecensione(other, remaining.get().versione());
        }
    }
    private static List<String> pair(int port, String password, int id, String version, boolean deleteOne, boolean deleteTwo) throws Exception {
        CountDownLatch ready = new CountDownLatch(2), gate = new CountDownLatch(1);
        var first = CompletableFuture.supplyAsync(() -> race(port, password, id, version, deleteOne, "Concorrente 1", ready, gate));
        var second = CompletableFuture.supplyAsync(() -> race(port, password, id, version, deleteTwo, "Concorrente 2", ready, gate));
        check(ready.await(8, TimeUnit.SECONDS), "Due sessioni pronte sullo stesso contenuto"); gate.countDown();
        return List.of(first.get(8, TimeUnit.SECONDS), second.get(8, TimeUnit.SECONDS));
    }
    private static String race(int port, String password, int id, String version, boolean delete, String text, CountDownLatch ready, CountDownLatch gate) {
        try (var a = client(port, A, password)) {
            ready.countDown(); if (!gate.await(8, TimeUnit.SECONDS)) throw new AssertionError("Timeout barriera");
            try { if (delete) a.eliminaRecensione(id, version); else a.modificaRecensione(id, version, data(3, text)); return "OK"; }
            catch (ErroreServizio e) { return e.getCodice().name(); }
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    private static void volume(int port, ConfigurazioneDatabase config, String password, int userA) throws Exception {
        try (var conn = config.apriConnessione(); var stmt = conn.prepareStatement("INSERT INTO recensioni(id_utente,id_ristorante,stelle,testo) SELECT ?,2,4,repeat('Testo volume ',40) FROM generate_series(1,700)")) { stmt.setInt(1, userA); stmt.executeUpdate(); }
        try (var a = client(port, A, password)) {
            var list = CompletableFuture.supplyAsync(() -> { try { return a.mieRecensioni(); } catch (Exception e) { throw new RuntimeException(e); } });
            var profile = CompletableFuture.supplyAsync(() -> { try { return a.profilo(); } catch (Exception e) { throw new RuntimeException(e); } });
            check(list.get(8, TimeUnit.SECONDS).size() == 700 && profile.get(8, TimeUnit.SECONDS).id() == userA, "700 recensioni e ME condividono la connessione atomicamente");
            check(a.invia("PING").equals("PONG"), "Framing allineato dopo elenco personale lungo");
            try { a.invia("TK1\tMY_REVIEWS"); throw new AssertionError("Invio generico non ammesso"); }
            catch (IllegalArgumentException e) { check(true, "Elenco personale richiede API dedicata"); }
        }
        clear(config, userA);
    }

    private static void databaseFailure(int port, ConfigurazioneDatabase config, String password) throws Exception {
        try (var a = client(port, A, password); var conn = config.apriConnessione(); var stmt = conn.createStatement()) {
            int id = a.inserisciRecensione(2, data(4, "Originale")); var original = review(a, id);
            stmt.execute("ALTER TABLE recensioni RENAME TO recensioni_indisponibili");
            try {
                expected(ERRORE_INTERNO, a::mieRecensioni); expected(ERRORE_INTERNO, () -> a.inserisciRecensione(2, data(3, "Guasto")));
                expected(ERRORE_INTERNO, () -> a.modificaRecensione(id, original.versione(), data(3, "Guasto")));
                expected(ERRORE_INTERNO, () -> a.eliminaRecensione(id, original.versione()));
            } finally { stmt.execute("ALTER TABLE recensioni_indisponibili RENAME TO recensioni"); }
            check(review(a, id).testo().equals("Originale"), "Guasto SQL non appare come successo o elenco vuoto");
            stmt.execute("CREATE FUNCTION guasto_recensioni_test() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'SQL riservato'; END $$");
            stmt.execute("CREATE TRIGGER guasto_recensioni_test AFTER INSERT OR UPDATE OR DELETE ON recensioni FOR EACH ROW EXECUTE FUNCTION guasto_recensioni_test()");
            try {
                expected(ERRORE_INTERNO, () -> a.inserisciRecensione(2, data(3, "Guasto")));
                expected(ERRORE_INTERNO, () -> a.modificaRecensione(id, original.versione(), data(3, "Guasto")));
                expected(ERRORE_INTERNO, () -> a.eliminaRecensione(id, original.versione()));
                check(a.mieRecensioni().size() == 1 && review(a, id).versione().equals(original.versione()), "Rollback di INSERT, UPDATE e DELETE falliti");
            } finally { stmt.execute("DROP TRIGGER guasto_recensioni_test ON recensioni"); stmt.execute("DROP FUNCTION guasto_recensioni_test()"); }
            a.modificaRecensione(id, original.versione(), data(5, "Ripristinata")); a.eliminaRecensione(id, review(a, id).versione());
            check(a.mieRecensioni().isEmpty(), "Lock rilasciati e scritture funzionanti dopo rollback");
        }
    }

    private static void gui(int port, ConfigurazioneDatabase config, String password, int userA, int userB) throws Exception {
        SessioneRemota session = new SessioneRemota("127.0.0.1", port); session.login(A, password);
        AtomicReference<HomeServerPanel> home = new AtomicReference<>(); Object legacy = SectionPanels.CURRENT_USER;
        CountDownLatch searched = new CountDownLatch(1);
        try {
            SwingUtilities.invokeAndWait(() -> { home.set(new HomeServerPanel(session, () -> { })); watch(home.get(), "searchStatus", "Ristoranti trovati: 4", searched); });
            check(searched.await(8, TimeUnit.SECONDS), "Ricerca pronta nella GUI recensioni");
            guiCreate(home.get(), 2, 4, "Prima recensione GUI\nÈ buona.", true);
            CountDownLatch searchUpdated = new CountDownLatch(1);
            SwingUtilities.invokeAndWait(() -> {
                var search = find(home.get(), "searchPanel", RicercaServerPanel.class);
                check(find(search, "detailInfo", JTextArea.class).getText().contains("Numero recensioni: 1"), "Dettaglio aggiorna conteggio dopo inserimento");
                watch(home.get(), "searchStatus", "Ristoranti trovati: 4", searchUpdated);
                find(search, "detailBack", JButton.class).doClick();
            });
            check(searchUpdated.await(8, TimeUnit.SECONDS), "Ritorno alla ricerca rilegge le statistiche");
            SwingUtilities.invokeAndWait(() -> {
                JTable table = find(home.get(), "searchResults", JTable.class);
                check(table.getValueAt(table.getSelectedRow(), 10).equals(2) && table.getValueAt(table.getSelectedRow(), 6).equals(4.0)
                        && table.getValueAt(table.getSelectedRow(), 7).equals(1), "Statistiche aggiornate e selezione preservata nella ricerca");
            });
            guiCreate(home.get(), 3, 2, "Seconda recensione GUI", false);
            var own = session.mieRecensioni().stream().filter(r -> r.idRistorante() == 2).findFirst().orElseThrow();
            response(config, own.id(), "Risposta del gestore alla GUI");
            try (var b = client(port, B, password)) { b.inserisciRecensione(2, data(5, "Altra persona")); }
            CountDownLatch loaded = new CountDownLatch(1);
            SwingUtilities.invokeAndWait(() -> {
                watch(home.get(), "myReviewStatus", "Le tue recensioni: 2", loaded); tab(home.get(), "Le mie recensioni");
            });
            check(loaded.await(8, TimeUnit.SECONDS), "Scheda personale caricata all'ingresso");
            var panel = find(home.get(), "myReviewsPanel", MieRecensioniServerPanel.class);
            SwingUtilities.invokeAndWait(() -> {
                var table = find(panel, "myReviewResults", JTable.class); table.getRowSorter().toggleSortOrder(0); table.getRowSorter().toggleSortOrder(0); selectReview(table, own.id());
                check(table.getRowCount() == 2 && table.convertRowIndexToModel(table.getSelectedRow()) != table.getSelectedRow(), "Elenco personale ordinabile e isolato");
                check(find(panel, "myReviewText", JTextArea.class).getText().contains("Risposta del gestore alla GUI"), "Testo e risposta completi per la riga selezionata");
                preview(home.get(), "my-reviews.png"); find(panel, "myReviewEdit", JButton.class).doClick();
                find(panel, "reviewStars", JSpinner.class).setValue(5); find(panel, "reviewText", JTextArea.class).setText("Modifica dalla GUI");
                preview(home.get(), "review-edit.png");
            });
            CountDownLatch edited = new CountDownLatch(1);
            SwingUtilities.invokeAndWait(() -> { watch(panel, "myReviewStatus", "Le tue recensioni: 2", edited); find(panel, "reviewEditorSubmit", JButton.class).doClick(); });
            check(edited.await(8, TimeUnit.SECONDS), "Modifica GUI ritorna all'elenco");
            var changed = session.mieRecensioni().stream().filter(r -> r.id() == own.id()).findFirst().orElseThrow();
            check(changed.stelle() == 5 && changed.testo().equals("Modifica dalla GUI") && changed.risposta().contains("Risposta del gestore"), "Modifica con risposta preservata");
            SwingUtilities.invokeAndWait(() -> {
                selectReview(find(panel, "myReviewResults", JTable.class), own.id()); find(panel, "myReviewEdit", JButton.class).doClick();
                find(panel, "reviewText", JTextArea.class).setText("Bozza da conservare"); tab(home.get(), "Profilo"); tab(home.get(), "Le mie recensioni");
                check(find(panel, "reviewText", JTextArea.class).getText().equals("Bozza da conservare"), "Cambio scheda conserva la bozza aperta");
            });
            try (var another = client(port, A, password)) { another.modificaRecensione(own.id(), changed.versione(), data(3, "Modificata da altra finestra")); }
            CountDownLatch conflict = new CountDownLatch(1);
            SwingUtilities.invokeAndWait(() -> {
                watchText(find(panel, "reviewEditorStatus", JTextArea.class), "Recensione cambiata.", conflict); find(panel, "reviewEditorSubmit", JButton.class).doClick();
            });
            check(conflict.await(8, TimeUnit.SECONDS), "Conflitto concorrente mostrato nella GUI");
            CountDownLatch refreshed = new CountDownLatch(1);
            SwingUtilities.invokeAndWait(() -> {
                check(find(panel, "reviewText", JTextArea.class).getText().equals("Bozza da conservare"), "Conflitto non cancella la bozza");
                watch(panel, "myReviewStatus", "Le tue recensioni: 2", refreshed); find(panel, "reviewEditorCancel", JButton.class).doClick();
            });
            check(refreshed.await(8, TimeUnit.SECONDS), "Annullamento rilegge versione corrente");
            CountDownLatch removed = new CountDownLatch(1);
            SwingUtilities.invokeAndWait(() -> {
                selectReview(find(panel, "myReviewResults", JTable.class), own.id()); find(panel, "myReviewDelete", JButton.class).doClick();
                check(!find(panel, "reviewText", JTextArea.class).isEditable() && find(panel, "reviewEditorSubmit", JButton.class).getText().equals("Conferma eliminazione"), "Eliminazione richiede conferma del contenuto mostrato");
                preview(home.get(), "review-delete.png"); watch(panel, "myReviewStatus", "Le tue recensioni: 1", removed); find(panel, "reviewEditorSubmit", JButton.class).doClick();
            });
            check(removed.await(8, TimeUnit.SECONDS) && count(config, own.id()) == 0 && total(config, userB) == 1, "Eliminazione GUI dopo risposta isolata dall'altro autore");
            int last = session.mieRecensioni().get(0).id(); CountDownLatch detail = new CountDownLatch(1);
            SwingUtilities.invokeAndWait(() -> {
                selectReview(find(panel, "myReviewResults", JTable.class), last); find(panel, "myReviewDetail", JButton.class).doClick();
                watch(panel, "detailStatus", "Dettaglio caricato.", detail);
            });
            check(detail.await(8, TimeUnit.SECONDS), "Apertura ristorante dalla recensione personale");
            CountDownLatch back = new CountDownLatch(1);
            SwingUtilities.invokeAndWait(() -> { watch(panel, "myReviewStatus", "Le tue recensioni: 1", back); find(panel, "detailBack", JButton.class).doClick(); });
            check(back.await(8, TimeUnit.SECONDS), "Ritorno alle proprie recensioni");
            CountDownLatch empty = new CountDownLatch(1);
            SwingUtilities.invokeAndWait(() -> {
                selectReview(find(panel, "myReviewResults", JTable.class), last); find(panel, "myReviewDelete", JButton.class).doClick();
                watch(panel, "myReviewStatus", "Non hai ancora scritto recensioni.", empty); find(panel, "reviewEditorSubmit", JButton.class).doClick();
            });
            check(empty.await(8, TimeUnit.SECONDS) && total(config, userA) == 0, "Ultima recensione rimossa e stato vuoto esplicito");
            SwingUtilities.invokeAndWait(() -> {
                check(!find(panel, "myReviewEdit", JButton.class).isEnabled() && !find(panel, "myReviewDelete", JButton.class).isEnabled(), "Nessuna scrittura abilitata senza selezione");
                check(SectionPanels.CURRENT_USER == legacy, "Scritture remote non toccano stato CSV");
            });
        } finally { SwingUtilities.invokeAndWait(() -> { if (home.get() != null) home.get().close(); }); session.close(); }
    }
    private static void guiCreate(HomeServerPanel home, int restaurant, int stars, String text, boolean validate) throws Exception {
        var search = find(home, "searchPanel", RicercaServerPanel.class); CountDownLatch detail = new CountDownLatch(1);
        SwingUtilities.invokeAndWait(() -> {
            JTable table = find(search, "searchResults", JTable.class);
            for (int i = 0; i < table.getRowCount(); i++) if (table.getValueAt(i, 10).equals(restaurant)) { table.setRowSelectionInterval(i, i); break; }
            find(search, "searchDetail", JButton.class).doClick(); watch(search, "detailStatus", "Dettaglio caricato.", detail);
        });
        check(detail.await(8, TimeUnit.SECONDS), "Dettaglio pronto per nuova recensione");
        CountDownLatch saved = new CountDownLatch(1);
        SwingUtilities.invokeAndWait(() -> {
            find(search, "detailReviewAdd", JButton.class).doClick();
            if (validate) {
                find(search, "reviewText", JTextArea.class).setText(" "); find(search, "reviewEditorSubmit", JButton.class).doClick();
                check(find(search, "reviewEditorStatus", JTextArea.class).getText().contains("Scrivi il testo"), "Testo obbligatorio nella GUI");
            }
            find(search, "reviewStars", JSpinner.class).setValue(stars); find(search, "reviewText", JTextArea.class).setText(text);
            preview(home, "review-create.png"); watch(search, "detailStatus", "Dettaglio caricato.", saved); find(search, "reviewEditorSubmit", JButton.class).doClick();
            check(!find(search, "reviewEditorSubmit", JButton.class).isEnabled(), "Doppio invio recensione disabilitato");
        });
        CountDownLatch responsive = new CountDownLatch(1); SwingUtilities.invokeLater(responsive::countDown);
        check(responsive.await(1, TimeUnit.SECONDS) && saved.await(8, TimeUnit.SECONDS), "Inserimento GUI in background e dettaglio ricaricato");
    }

    private static void restrictedGui(int port, String password) throws Exception {
        for (boolean guest : new boolean[] {true, false}) {
            SessioneRemota session = new SessioneRemota("127.0.0.1", port);
            if (guest) session.ospite("Como"); else session.login("gestore_prova", password);
            AtomicReference<HomeServerPanel> home = new AtomicReference<>(); AtomicReference<DettaglioServerPanel> detail = new AtomicReference<>();
            try {
                SwingUtilities.invokeAndWait(() -> {
                    home.set(new HomeServerPanel(session, () -> { })); detail.set(new DettaglioServerPanel(session, 2, () -> { }));
                    check(find(home.get(), "homeTabs", JTabbedPane.class).indexOfTab("Le mie recensioni") < 0 && !contains(detail.get(), "detailReviewAdd"), "Scrittura non proposta a ospiti e gestori");
                });
            } finally { SwingUtilities.invokeAndWait(() -> { if (home.get() != null) home.get().close(); if (detail.get() != null) detail.get().close(); }); session.close(); }
        }
    }

    private static void malformedResponses() throws Exception {
        for (String response : new String[] {"TK1\tOK\tMY_REVIEWS\t-1", "TK1\tOK\tMY_REVIEWS\t100001", "TK1\tOK\tMY_REVIEWS\t1", "TK1\tOK\tREVIEW_ADD\t0", "TK1\tOK\tREVIEW_DELETE"}) {
            try (ServerSocket server = new ServerSocket(0)) {
                var task = CompletableFuture.runAsync(() -> {
                    try (var socket = server.accept()) {
                        String header = ProtocolloCollegamento.leggi(socket.getInputStream());
                        if (ProtocolloRecensioni.eScrittura(header)) ProtocolloRecensioni.leggiScrittura(header, socket.getInputStream());
                        ProtocolloCollegamento.scrivi(socket.getOutputStream(), response);
                    } catch (Exception e) { throw new RuntimeException(e); }
                });
                try (var client = new ClientTK("127.0.0.1", server.getLocalPort())) {
                    try {
                        if (response.contains("REVIEW_ADD")) client.inserisciRecensione(2, data(4, "test"));
                        else if (response.equals("TK1\tOK\tREVIEW_DELETE")) client.modificaRecensione(1, VERSION, data(4, "test"));
                        else client.mieRecensioni();
                        throw new AssertionError("Risposta non valida accettata");
                    } catch (java.io.IOException e) { check(true, "Risposta recensioni malformata rifiutata"); }
                    try { client.invia("PING"); throw new AssertionError("Connessione corrotta riusata"); }
                    catch (java.io.IOException e) { check(true, "Connessione chiusa dopo risposta non valida"); }
                }
                task.get(5, TimeUnit.SECONDS);
            }
        }
    }
    private static void unavailable(ConfigurazioneDatabase config, String password) throws Exception {
        try (var server = new ServerTK("127.0.0.1", 0, 2, 10_000, new AutenticazioneJdbc(config))) {
            var loop = CompletableFuture.runAsync(() -> { try { server.esegui(); } catch (Exception e) { throw new RuntimeException(e); } });
            try (var a = client(server.getPorta(), A, password)) {
                expected(SERVIZIO_NON_DISPONIBILE, a::mieRecensioni);
                expected(SERVIZIO_NON_DISPONIBILE, () -> a.inserisciRecensione(2, data(4, "test")));
            } finally { server.close(); }
            loop.get(5, TimeUnit.SECONDS);
        }
    }
    private static ClientTK client(int port, String user, String password) throws Exception {
        ClientTK result = new ClientTK("127.0.0.1", port);
        try { result.login(user, password); return result; } catch (Exception e) { result.close(); throw e; }
    }
    private static DatiRecensione data(int stars, String text) { return new DatiRecensione(stars, text); }
    private static RecensionePersonale review(ClientTK client, int id) throws Exception { return client.mieRecensioni().stream().filter(r -> r.id() == id).findFirst().orElseThrow(); }
    private static void stats(ClientTK client, int id, int count, double average) throws Exception {
        var d = client.dettaglio(id).sintesi(); check(d.numeroRecensioni() == count && Math.abs(d.mediaRecensioni() - average) < 1e-10, "Statistiche dettaglio aggiornate dopo scrittura");
        var r = client.cerca(new FiltriRicerca("Como", "Senza prezzo", "", null, null, false, false, null)).get(0);
        check(r.numeroRecensioni() == count && Math.abs(r.mediaRecensioni() - average) < 1e-10, "Statistiche ricerca aggiornate dopo scrittura");
    }
    private static void response(ConfigurazioneDatabase config, int id, String text) throws Exception {
        try (var conn = config.apriConnessione(); var stmt = conn.prepareStatement("UPDATE recensioni SET risposta_ristoratore=? WHERE id_recensione=?")) { stmt.setString(1, text); stmt.setInt(2, id); stmt.executeUpdate(); }
    }
    private static int count(ConfigurazioneDatabase config, int id) throws Exception {
        try (var conn = config.apriConnessione(); var stmt = conn.prepareStatement("SELECT COUNT(*) FROM recensioni WHERE id_recensione=?")) { stmt.setInt(1, id); try (var rs = stmt.executeQuery()) { rs.next(); return rs.getInt(1); } }
    }
    private static int total(ConfigurazioneDatabase config, int user) throws Exception {
        try (var conn = config.apriConnessione(); var stmt = conn.prepareStatement("SELECT COUNT(*) FROM recensioni WHERE id_utente=?")) { stmt.setInt(1, user); try (var rs = stmt.executeQuery()) { rs.next(); return rs.getInt(1); } }
    }
    private static void clear(ConfigurazioneDatabase config, int user) throws Exception {
        try (var conn = config.apriConnessione(); var stmt = conn.prepareStatement("DELETE FROM recensioni WHERE id_utente=?")) { stmt.setInt(1, user); stmt.executeUpdate(); }
    }
    private static void tab(Component home, String name) { var tabs = find(home, "homeTabs", JTabbedPane.class); tabs.setSelectedIndex(tabs.indexOfTab(name)); }
    private static void selectReview(JTable table, int id) {
        for (int i = 0; i < table.getRowCount(); i++) if (table.getValueAt(i, 5).equals(id)) { table.setRowSelectionInterval(i, i); return; }
        throw new AssertionError("Recensione assente: " + id);
    }
    private static void watch(Component root, String name, String expected, CountDownLatch latch) { find(root, name, JLabel.class).addPropertyChangeListener("text", e -> { if (expected.equals(e.getNewValue())) latch.countDown(); }); }
    private static void watchText(JTextArea area, String prefix, CountDownLatch latch) {
        area.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            private void changed() { if (area.getText().startsWith(prefix)) latch.countDown(); }
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { changed(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { changed(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { changed(); }
        });
    }
    @FunctionalInterface interface Operation { void run() throws Exception; }
    private static void expected(ErroreServizio.Codice code, Operation op) throws Exception {
        try { op.run(); } catch (ErroreServizio e) { check(e.getCodice() == code, "Codice errore " + code); return; }
        throw new AssertionError("Atteso errore " + code);
    }
    private static <T extends Component> T find(Component root, String name, Class<T> type) {
        if (name.equals(root.getName()) && type.isInstance(root)) return type.cast(root);
        if (root instanceof Container parent) for (Component child : parent.getComponents()) { try { return find(child, name, type); } catch (IllegalArgumentException ignored) { } }
        throw new IllegalArgumentException("Componente assente: " + name);
    }
    private static boolean contains(Component root, String name) {
        if (name.equals(root.getName())) return true;
        if (root instanceof Container parent) for (Component child : parent.getComponents()) if (contains(child, name)) return true;
        return false;
    }
    private static void preview(JPanel panel, String file) {
        panel.setSize(1050, 670); layout(panel); String path = System.getenv("THEKNIFE_GUI_PREVIEW"); if (path == null) return;
        try {
            var image = new java.awt.image.BufferedImage(1050, 670, java.awt.image.BufferedImage.TYPE_INT_RGB);
            var graphics = image.createGraphics(); panel.printAll(graphics); graphics.dispose(); javax.imageio.ImageIO.write(image, "png", new java.io.File(path, file));
        } catch (Exception e) { throw new RuntimeException(e); }
    }
    private static void layout(Container parent) { parent.doLayout(); for (Component child : parent.getComponents()) if (child instanceof Container container) layout(container); }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); checks++; }
}
