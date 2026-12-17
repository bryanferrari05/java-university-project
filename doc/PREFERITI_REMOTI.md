# Preferiti del cliente via server e PostgreSQL

Il cliente autenticato puo aggiungere, rimuovere e visualizzare i propri ristoranti preferiti. Identita e ruolo sono ricavati dalla sessione del server; il client invia soltanto l'ID del ristorante. Ospiti e gestori non hanno accesso a queste operazioni.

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

Il server richiede la configurazione PostgreSQL. In un secondo terminale:

```powershell
java -cp target/rete theknife.TheKnife
```

Accedere come **Cliente**, creando prima un account con la [registrazione remota](./REGISTRAZIONE_REMOTA.md) se necessario.

- Nella scheda **Ristoranti**, selezionare un risultato e premere **Aggiungi ai preferiti**. Il pulsante e disponibile anche nel dettaglio del locale. Se il ristorante e gia salvato, un messaggio lo segnala senza creare un duplicato.
- Aprire la scheda **Preferiti** per caricare automaticamente l'elenco personale. I locali salvati possono trovarsi in citta diverse dal domicilio o dalla ricerca corrente.
- Selezionare un locale e premere **Rimuovi dai preferiti**: dopo la risposta del server l'elenco viene riletto. La rimozione non modifica il ristorante o le recensioni.
- **Apri dettaglio**, doppio clic e Invio aprono caratteristiche e recensioni del locale selezionato. **Torna ai preferiti** rilegge l'elenco.
- Le intestazioni della tabella permettono l'ordinamento; aggiunta, rimozione e dettaglio usano sempre l'ID del locale corretto dopo l'ordinamento.
- **Aggiorna** recepisce modifiche effettuate da un'altra finestra o postazione dello stesso cliente. Non e previsto un aggiornamento automatico continuo fra client diversi.

La tabella usa gli stessi dati e formati della ricerca: nome, citta, cucina, prezzo, delivery, prenotazione, media, numero di recensioni, indirizzo, nazione e ID. Prezzo sconosciuto e media senza recensioni appaiono come N/D. Un elenco vuoto viene distinto da un guasto del servizio.

Tutte le operazioni usano SwingWorker. Durante una richiesta i pulsanti coinvolti sono disabilitati; chiudere la home chiude il socket e annulla i worker. Una scrittura gia eseguita sul server non viene annullata chiudendo la finestra: se l'esito non e confermato, riconnettersi e aggiornare l'elenco. Non ci sono reinvii automatici.

Le classi compilate sono aggiornate dai comandi sopra; i vecchi JAR restano da rigenerare nel lavoro finale Maven. La modalita CSV, avviabile con `--csv`, mantiene i propri preferiti indipendenti.

## Architettura e autorizzazioni

```text
RicercaServerPanel / DettaglioServerPanel / PreferitiServerPanel
  -> SessioneRemota -> ClientTK -> TCP / SessioneClient
  -> ServizioPreferiti / PreferitiJdbc -> PostgreSQL
```

`ServizioPreferiti` espone `elenca(profilo)`, `aggiungi(profilo,idRistorante)` e `rimuovi(profilo,idRistorante)`. Le scritture restituiscono true se modificano una riga, false se lo stato richiesto era gia presente. Il profilo e un dato interno passato dal server, non un parametro del protocollo.

`SessioneClient` richiede un login e il ruolo CLIENTE all'ingresso di ciascuna operazione. `PreferitiJdbc` ripete i controlli sul profilo ricevuto. Un ospite, una connessione nuova, una sessione dopo logout o dopo login fallito ricevono NON_AUTENTICATO; il gestore riceve ACCESSO_NEGATO. L'aggiunta di un campo ID utente alle richieste viene respinta. I rifiuti applicativi non cambiano l'identita della sessione.

La GUI propone scheda e pulsanti soltanto ai clienti. Non legge o scrive JDBC, credenziali PostgreSQL, controller o identificatori CSV. L'elenco usa il DTO esistente `RistoranteSintesi`: nessun ID del proprietario, password o hash entra nella risposta.

## SQL, concorrenza e persistenza

Non serve una migrazione: lo schema contiene gia `preferiti(id_utente,id_ristorante)`, chiave primaria composta e chiavi esterne verso `utenti` e `ristoranti`.

Aggiunta atomica e idempotente:

```sql
INSERT INTO preferiti(id_utente,id_ristorante) VALUES (?,?)
ON CONFLICT (id_utente,id_ristorante) DO NOTHING;
```

Rimozione atomica e limitata al proprietario:

```sql
DELETE FROM preferiti WHERE id_utente=? AND id_ristorante=?;
```

Due aggiunte simultanee dello stesso cliente sullo stesso locale producono una sola riga; la seconda richiesta conferma lo stato gia presente. Due rimozioni simultanee cancellano al massimo una riga. Clienti diversi possono salvare indipendentemente lo stesso ristorante. Una rimozione gia effettuata, anche su un ID non piu presente, restituisce false senza errore.

L'elenco effettua JOIN con `ristoranti`, LEFT JOIN con media e conteggio aggregati da `recensioni`, filtro `WHERE p.id_utente=?` e ordinamento `LOWER(r.nome),r.id_ristorante`. Il luogo non e un filtro. Medie e conteggi sono calcolati nella lettura corrente, senza copie persistite nei preferiti; Michelin e fasce simboliche non sostituiscono valutazioni o prezzi in euro.

Ogni richiesta apre e chiude una connessione JDBC propria e usa query parametrizzate con timeout di quattro secondi. Ogni scrittura consiste in una sola istruzione atomica in autocommit: un errore, anche dopo INSERT/DELETE, causa il rollback della relativa istruzione. Non sono presenti controlli preliminari soggetti a race condition.

ID non positivo o richiesta malformata: DATI_NON_VALIDI. Violazione di chiave esterna durante l'aggiunta: NON_TROVATO, con messaggio generico su ristorante/account non piu disponibile. Timeout o indisponibilita: SERVIZIO_NON_DISPONIBILE. Altri errori SQL: ERRORE_INTERNO. Non vengono restituiti dettagli SQL o segreti. Un errore non viene rappresentato come elenco vuoto o scrittura riuscita.

## Protocollo TK1

| Richiesta, campi separati da TAB | Risposta riuscita |
| --- | --- |
| `TK1 FAVORITES` | `TK1 OK FAVORITES conteggio`, poi una riga RISTORANTE per risultato |
| `TK1 FAVORITE_ADD idRistorante` | `TK1 OK FAVORITE_ADD modificato` |
| `TK1 FAVORITE_REMOVE idRistorante` | `TK1 OK FAVORITE_REMOVE modificato` |

`modificato` e 1 se e stata modificata una riga, 0 se lo stato richiesto era gia presente. Ogni richiesta ha esattamente i campi indicati. Gli errori usano il formato TK1 esistente.

Il formato RISTORANTE e condiviso con SEARCH, con testi Base64 UTF-8 e massimo 8192 byte per singola riga. Il limite complessivo e 100.000 ristoranti: un elenco oltre il limite o con una riga troppo lunga viene rifiutato esplicitamente, senza troncamento silenzioso. `ClientTK.preferiti()` legge tutta la risposta mentre mantiene il lock della connessione, impedendo interleaving con ME, ricerca, dettaglio e scritture. L'invio generico `invia()` rifiuta FAVORITES per evitare letture incomplete. Una risposta interrotta o malformata chiude il socket.

Il trasporto resta TCP in chiaro come nelle tappe precedenti, destinato per ora a localhost o rete privata di prova.

## Verifiche e prossima tappa

Il [runner JDBC](../tests/run_login_tests.py) include [FavoritesJdbcChecks](../tests/theknife/FavoritesJdbcChecks.java):

```powershell
& "$env:LOCALAPPDATA\Python\pythoncore-3.14-64\python.exe" tests/run_login_tests.py
```

Le prove usano un cluster PostgreSQL temporaneo su porta libera, arrestato alla fine; non accedono al DB personale. Coprono autorizzazioni, isolamento tra utenti, parametri utente forgiati, ID errati, idempotenza, aggiunte e rimozioni simultanee, nuova istanza del server, 701 risultati, letture insieme a ME e ricerca, guasti SQL, rollback, protocolli malformati e navigazione Swing ordinata. I pannelli sono renderizzabili tramite `THEKNIFE_GUI_PREVIEW`.

La [scrittura delle proprie recensioni](./RECENSIONI_REMOTE.md) e ora disponibile anche aprendo un locale dai preferiti. Il collaudo interattivo delle finestre complete e la dimostrazione su due PC rimangono da eseguire. La prossima tappa funzionale sono le operazioni del gestore.
