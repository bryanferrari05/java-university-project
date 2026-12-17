# Scrittura delle recensioni via server e PostgreSQL

Il cliente autenticato puo inserire recensioni dal dettaglio di un ristorante e gestire le proprie nella scheda **Le mie recensioni**. Il server ricava autore e ruolo dalla sessione, controlla proprieta e dati, e salva su PostgreSQL. La modalita CSV resta separata.

## Avvio e uso

Ricompilare dalla radice con Java 21 o successivo:

```powershell
$sorgenti = (Get-ChildItem src -Recurse -Filter *.java).FullName
javac --release 21 -encoding UTF-8 -d target/rete $sorgenti
```

Riavviare il server aggiornato senza ricreare il database:

```powershell
$cp = "target/rete;$env:USERPROFILE\.m2\repository\org\postgresql\postgresql\42.7.8\postgresql-42.7.8.jar"
java -cp $cp theknife.server.ServerTK
```

Inserire la configurazione PostgreSQL richiesta dal server. In un secondo terminale:

```powershell
java -cp target/rete theknife.TheKnife
```

Accedere come **Cliente**, creando un account dalla [registrazione remota](./REGISTRAZIONE_REMOTA.md) se necessario.

1. Cercare un ristorante e aprirne il dettaglio, anche dalla scheda Preferiti.
2. Premere **Scrivi recensione**, scegliere da 1 a 5 stelle e inserire il testo.
3. Premere **Salva recensione**. Il dettaglio viene riletto e mostra recensioni, media e conteggio aggiornati. Tornando alla ricerca, anche la tabella viene aggiornata; ordinamento e selezione vengono conservati quando il locale soddisfa ancora i filtri.
4. Aprire **Le mie recensioni**: la tabella elenca i locali recensiti, stelle, anteprima del testo, risposta e ID. Selezionare una riga per leggere il contenuto completo nel riquadro sottostante. Le anteprime sono abbreviate soltanto nella tabella: il testo completo rimane disponibile.
5. **Modifica** apre il contenuto della recensione selezionata. Dopo il salvataggio si rilegge l'elenco. Una risposta del gestore non impedisce la modifica e viene mantenuta.
6. **Elimina** mostra il contenuto da cancellare in sola lettura. **Conferma eliminazione** cancella quella recensione, compresa l'eventuale risposta; **Annulla** ritorna all'elenco.
7. **Apri ristorante** apre il dettaglio del locale associato alla recensione. **Aggiorna** rilegge le modifiche effettuate da altre finestre o postazioni.

Sono ammesse piu recensioni dello stesso cliente per lo stesso ristorante. L'elenco personale e ordinabile e le operazioni seguono l'ID corretto anche dopo l'ordinamento. Cambiare scheda nella home conserva una bozza personale gia aperta. Un conflitto di modifica conserva il testo digitato; tornare all'elenco e aggiornarlo prima di riprovare.

Ospiti e gestori non vedono i comandi di scrittura o la scheda personale. Gli ospiti continuano a leggere le recensioni anonime nel dettaglio: l'identita dell'autore viene omessa dal server anche per le recensioni appena inserite.

I vecchi JAR non vengono aggiornati dalla compilazione sopra: per provare questa tappa usare le classi ricompilate. La compilazione non modifica il database personale.

## Dati e autorizzazioni

`DatiRecensione` contiene soltanto stelle e testo. Il voto deve essere un intero da 1 a 5; il testo e obbligatorio e non puo essere composto soltanto da spazi. Sono ammessi accenti, Unicode, apostrofi, TAB e nuove righe, conservati senza trim o normalizzazione. Il limite per un nuovo testo e 1 MiB UTF-8; NUL e sequenze Unicode non valide vengono respinti. La validazione e ripetuta sul server.

`RecensionePersonale` contiene ID recensione, ID ristorante, nome del locale, citta, stelle, testo completo, risposta e versione del contenuto. Non contiene ID autore, password o hash di credenziali.

`ServizioRecensioni` espone elenco personale, inserimento, modifica ed eliminazione. Ogni operazione richiede il ruolo CLIENTE. Autore e ruolo provengono dal profilo della sessione TCP; il protocollo non accetta un ID autore. Il servizio JDBC ripete i controlli sul profilo ricevuto. Login fallito, logout e nuova connessione lasciano l'utente non autenticato.

Nessun vincolo di unicita cliente/ristorante e stato aggiunto. Non sono necessarie migrazioni: si usano le tabelle attuali `recensioni`, `ristoranti` e i relativi vincoli.

## SQL, transazioni e concorrenza

L'inserimento e una singola istruzione parametrizzata atomica con autore ricavato dalla sessione:

```sql
INSERT INTO recensioni(id_utente,id_ristorante,stelle,testo)
VALUES (?,?,?,?) RETURNING id_recensione;
```

L'elenco personale esegue JOIN con i ristoranti e filtro `WHERE v.id_utente=?`, ordinando per nome del locale, ID ristorante e ID recensione. Non sono inventate date di pubblicazione: lo schema attuale non le memorizza.

Modifica ed eliminazione aprono una transazione e leggono la riga con `SELECT id_utente,stelle,testo FROM recensioni WHERE id_recensione=? FOR UPDATE`. Il server controlla l'autore e confronta l'impronta del contenuto attuale con quella letta dal client. Solo allora esegue UPDATE o DELETE con ulteriori condizioni su ID recensione e ID utente, controlla il numero di righe aggiornate e fa commit. Errori o conflitti causano rollback e rilascio del lock.

La versione e SHA-256 di `stelle + nuovaRiga + testo`, calcolato sul server. E un'impronta del contenuto, non un contatore storico o un hash di password. Due modifiche differenti della stessa versione non si sovrascrivono: la seconda riceve CONFLITTO. Una cancellazione basata su contenuto cambiato viene ugualmente respinta. Due cancellazioni simultanee producono un successo e un NON_TROVATO.

La risposta del gestore non fa parte dell'impronta e non viene riscritta dall'UPDATE del cliente: rispondere non impedisce la modifica o l'eliminazione dell'autore. Modifiche che ripristinano esattamente lo stesso voto e testo hanno la stessa impronta; non e mantenuto un registro di revisioni.

Ogni richiesta usa una connessione JDBC propria, query parametrizzate con timeout di quattro secondi e risorse chiuse anche sui percorsi di errore. Medie e conteggi vengono letti dalla tabella recensioni da dettaglio, ricerca e preferiti; non ci sono statistiche duplicate da riallineare. Dopo le scritture confermate la GUI rilegge dettaglio/elenco e invalida le statistiche della ricerca corrente.

Errori applicativi: NON_AUTENTICATO senza login, ACCESSO_NEGATO per ruolo non ammesso o recensione altrui, DATI_NON_VALIDI per contenuto/ID/versione non validi, NON_TROVATO per riga assente, CONFLITTO per contenuto cambiato, SERVIZIO_NON_DISPONIBILE per indisponibilita/timeout, ERRORE_INTERNO per altri guasti SQL. Nessun errore viene interpretato come successo o elenco vuoto, e i messaggi non espongono dettagli SQL o segreti.

## Protocollo TK1 e testi lunghi

Campi separati da TAB; i testi sono Base64 UTF-8. Richieste:

```text
TK1 REVIEW_ADD idRistorante stelle numeroParti
TK1 REVIEW_DATA parteBase64
... altre parti del testo

TK1 REVIEW_EDIT idRecensione stelle versione numeroParti
TK1 REVIEW_DATA parteBase64
... altre parti del testo

TK1 REVIEW_DELETE idRecensione versione
TK1 MY_REVIEWS
```

Ogni parte contiene al massimo 6000 caratteri ASCII, rispettando il limite di 8192 byte per messaggio. Il server ricostruisce e decodifica l'intero testo senza troncamenti. Drena il payload completo prima di rispondere anche se l'utente non e autorizzato, per lasciare allineata la connessione. Un envelope malformato, troppo ampio o interrotto produce errore di collegamento e chiusura del socket senza chiamare il servizio di scrittura. Un envelope valido con dati applicativi non validi riceve invece un errore TK1 e lascia utilizzabile la connessione.

Successi: `TK1 OK REVIEW_ADD id`, `TK1 OK REVIEW_EDIT`, `TK1 OK REVIEW_DELETE`.

L'elenco risponde con `TK1 OK MY_REVIEWS conteggio`, poi per ogni recensione `TK1 MY_REVIEW numeroParti` e le righe `TK1 REVIEW_DATA parte`. Concatenando le parti si ottiene un record con otto campi: ID recensione, ID ristorante, nome Base64, citta Base64, stelle, testo Base64, risposta Base64, versione. Sono ammessi al massimo 100.000 recensioni e 16 MiB complessivi di payload codificato per elenco, con errore esplicito oltre il limite.

Il client mantiene il lock della connessione durante tutte le righe di una richiesta di scrittura e la relativa risposta, e durante la lettura dell'intero elenco personale. Heartbeat, ricerca e altre operazioni non possono mescolare i messaggi. `invia()` rifiuta upload e MY_REVIEWS generici, richiedendo i metodi dedicati. Una risposta malformata o incompleta chiude il client.

Non ci sono reinvii automatici delle scritture. Se il collegamento cade prima della conferma o si chiude un modulo durante il salvataggio, l'operazione potrebbe essere gia stata eseguita: aggiornare **Le mie recensioni** prima di riprovare, per evitare inserimenti doppi. Chiudere il socket non annulla un commit gia effettuato.

Il trasporto resta TCP in chiaro come nelle tappe precedenti; localhost/rete privata di prova restano l'ambiente previsto fino alla protezione del trasporto.

## Verifiche e prossima tappa

Il [runner JDBC](../tests/run_login_tests.py) include [ReviewsJdbcChecks](../tests/theknife/ReviewsJdbcChecks.java):

```powershell
& "$env:LOCALAPPDATA\Python\pythoncore-3.14-64\python.exe" tests/run_login_tests.py
```

Le prove usano un cluster PostgreSQL temporaneo su porta libera, arrestato alla fine; non accedono al DB personale. Coprono CRUD reale, proprieta e ruoli, piu recensioni sullo stesso locale, anonimato degli ospiti, statistiche e filtri aggiornati, risposta preservata, modifica/eliminazione dopo risposta, testi Unicode fino a 1 MiB, upload incompleti, nuova istanza del server, 700 recensioni insieme a ME, errori SQL, rollback, conflitti tra scritture simultanee e flussi Swing completi con bozze e conferma di eliminazione.

I pannelli sono renderizzabili tramite `THEKNIFE_GUI_PREVIEW`. Il collaudo interattivo delle finestre complete e la dimostrazione su due PC rimangono da eseguire. La prossima tappa funzionale sono le operazioni del gestore: inserimento dei locali, elenco dei propri ristoranti, riepiloghi e risposte alle recensioni.
