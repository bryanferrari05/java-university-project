# Dettaglio del ristorante e lettura delle recensioni via server

La GUI remota permette di aprire un risultato della ricerca e consultarne le caratteristiche complete, le recensioni e le risposte dei gestori. Il percorso usa soltanto TCP e PostgreSQL, anche come ospite.

## Come provarlo

Ricompilare dalla radice con Java 21 o successivo:

```powershell
$sorgenti = (Get-ChildItem src -Recurse -Filter *.java).FullName
javac --release 21 -encoding UTF-8 -d target/rete $sorgenti
```

Riavviare il server aggiornato; non occorre ricreare o importare il database:

```powershell
$cp = "target/rete;$env:USERPROFILE\.m2\repository\org\postgresql\postgresql\42.7.8\postgresql-42.7.8.jar"
java -cp $cp theknife.server.ServerTK
```

Inserire la configurazione PostgreSQL richiesta dal server. In un secondo terminale:

```powershell
java -cp target/rete theknife.TheKnife
```

Entrare come ospite indicando un luogo, oppure effettuare il login. Nella tabella selezionare un ristorante e premere **Apri dettaglio**; funzionano anche doppio clic e Invio. La selezione usa l'ID PostgreSQL corretto anche dopo l'ordinamento delle colonne.

- **Informazioni:** indirizzo, citta, nazione, cucina, prezzo medio in euro e fascia originale, delivery, prenotazione online, coordinate, telefono, sito web, pagina del locale, riconoscimenti, Green Star, servizi, descrizione, media e conteggio delle recensioni.
- **Recensioni:** stelle da 1 a 5, testo completo e risposta del gestore quando presente; riepilogo di media e conteggio. Le recensioni sono ordinate per ID crescente; lo schema attuale non contiene una data di pubblicazione.
- **Aggiorna:** rilegge il dettaglio dal server. **Torna ai risultati:** conserva filtri, risultati, ordinamento e selezione.
- Per il cliente autenticato, **Aggiungi ai preferiti** salva il locale su PostgreSQL; dal dettaglio aperto nella scheda Preferiti, il pulsante di ritorno riapre e aggiorna l'elenco personale.
- **Scrivi recensione** apre il modulo del cliente con stelle e testo. Dopo il salvataggio, dettaglio e statistiche vengono riletti. Modifica ed eliminazione sono nella [scheda Le mie recensioni](./RECENSIONI_REMOTE.md).

I dati mancanti sono indicati come N/D. Un prezzo simbolico come `€€` non viene convertito in un importo. Un locale senza recensioni mostra conteggio zero, media N/D e un messaggio esplicito nella scheda Recensioni. Gli URL sono consultabili e copiabili come testo. Non vengono avviati ordini o prenotazioni.

## Contratti e responsabilita

Percorso implementato:

```text
RicercaServerPanel -> DettaglioServerPanel -> SessioneRemota -> ClientTK
  -> TCP / SessioneClient -> ServizioDettaglio / DettaglioJdbc -> PostgreSQL
```

`RistoranteDettaglio` contiene `RistoranteSintesi`, gli ulteriori campi del locale e una lista immutabile di `RecensioneDettaglio`. La recensione espone ID recensione, stelle, username pubblico dell'autore quando autorizzato, testo e risposta. Non contiene ID utente, nome, cognome, password o hash.

La richiesta del client contiene soltanto l'ID del ristorante. `SessioneClient` decide se mostrare gli autori in base alla propria sessione autenticata. Per un ospite, `DettaglioJdbc` non interroga la tabella utenti e restituisce autore null: l'identita non viene caricata nel DTO e non passa sul socket. Login fallito e logout ripristinano l'anonimato; una nuova connessione e sempre ospite. Un campo aggiuntivo per chiedere gli autori rende la richiesta non valida.

La GUI usa SwingWorker. La lettura dell'intera risposta e sincronizzata sulla connessione anche rispetto a ricerca, login, logout e heartbeat. Tornare ai risultati disattiva il pannello; un trasferimento gia iniziato viene comunque letto interamente per mantenere allineato il protocollo. La chiusura della home chiude il socket condiviso e interrompe la lettura.

## Query e integrazione con il database

Non sono stati aggiunti vincoli, tabelle o migrazioni. Il servizio legge lo schema attuale `ristoranti`, `recensioni` e, solo per gli autenticati, `utenti`. Questi riferimenti vanno coordinati con il compagno qualora si rinomini `ristoranti` in `RistorantiTheKnife`.

- Ristorante: selezione esplicita dei campi con `WHERE id_ristorante=?`.
- Recensioni ospite: `SELECT v.id_recensione,v.stelle,v.testo,v.risposta_ristoratore,NULL::text AS autore FROM recensioni v WHERE v.id_ristorante=? ORDER BY v.id_recensione`.
- Recensioni autenticato: stessi dati con `JOIN utenti u ON u.id_utente=v.id_utente` e `u.username AS autore`.

Ogni operazione apre una connessione propria, con transazione di sola lettura REPEATABLE READ. Ristorante e recensioni appartengono allo stesso snapshot; media non arrotondata e conteggio sono ricavati dalle recensioni lette. L'arrotondamento avviene solo nella GUI. Commit in caso di successo, rollback in caso di errore, timeout di quattro secondi per query e risorse chiuse anche sui percorsi di errore.

ID non positivo o richiesta malformata: DATI_NON_VALIDI. ID assente: NON_TROVATO. Guasto SQL: ERRORE_INTERNO oppure SERVIZIO_NON_DISPONIBILE per indisponibilita/timeout, con messaggi privi di dettagli SQL o credenziali. Il client non interpreta questi errori come un ristorante senza recensioni.

## Estensione del protocollo TK1

Richiesta: `TK1<TAB>DETAIL<TAB>id`.

Risposta riuscita:

```text
TK1<TAB>OK<TAB>DETAIL<TAB>numeroRecensioni
TK1<TAB>DETAIL_INFO<TAB>numeroParti
TK1<TAB>DATA<TAB>parte
... altre parti di DETAIL_INFO
TK1<TAB>REVIEW<TAB>numeroParti
TK1<TAB>DATA<TAB>parte
... altre parti della recensione, poi i successivi record REVIEW
```

Ogni record logico e una sequenza di campi separati da TAB. I testi sono Base64 UTF-8. DETAIL_INFO contiene, nell'ordine: ID, nome, citta, nazione, indirizzo, cucina, prezzo medio, delivery, prenotazione, media, conteggio, latitudine, longitudine, fascia, telefono, URL, sito web, riconoscimento, Green Star, servizi, descrizione. REVIEW contiene ID recensione, stelle, flag presenza autore, autore, testo, risposta. Gli interruttori sono 0/1; numeri mancanti e testi assenti usano un campo vuoto. Un autore assente ha flag 0 e campo autore vuoto.

Prima della decodifica, il ricevente concatena le parti del record. Ciascuna parte contiene al massimo 6000 caratteri ASCII, per rispettare il limite di 8192 byte del singolo messaggio anche con testi molto lunghi. Non si tagliano descrizioni, recensioni o risposte. Sono ammessi al massimo 100.000 recensioni e 16 MiB complessivi di payload codificato per dettaglio: oltre i limiti si restituisce un errore esplicito prima di inviare la risposta. Il trasporto resta TCP in chiaro come nelle tappe precedenti.

`ClientTK.dettaglio(id)` legge atomicamente intestazione e tutti i record. L'invio generico `invia()` rifiuta DETAIL per evitare risposte parzialmente consumate. Una risposta interrotta o malformata chiude la connessione; un errore applicativo valido la lascia utilizzabile.

## Verifiche e limiti

Il runner esistente include `tests/theknife/DetailJdbcChecks.java`:

```powershell
& "$env:LOCALAPPDATA\Python\pythoncore-3.14-64\python.exe" tests/run_login_tests.py
```

Le prove usano un cluster PostgreSQL temporaneo su porta libera, arrestato alla fine; non accedono al database personale. Coprono dati completi/NULL, assenza di recensioni, testi Unicode con TAB e nuove righe oltre 8192 byte, risposte, anonimato sul DTO e sul traffico, login/logout/login fallito, dati invalidi, ID inesistente, guasto SQL e ripristino, interleaving con ME, risposte malformate e navigazione Swing dopo ordinamento. Sono controllati anche gli ingombri principali dei pannelli, con rendering ispezionabili tramite `THEKNIFE_GUI_PREVIEW`.

Il collaudo automatizzato non sostituisce una prova interattiva completa delle finestre e la dimostrazione su due PC. I vecchi JAR non vengono aggiornati dalla compilazione sopra. La modalita CSV resta separata e avviabile con `--csv`.

La [registrazione remota dalla GUI](./REGISTRAZIONE_REMOTA.md), i [preferiti personali](./PREFERITI_REMOTI.md) e la [scrittura delle proprie recensioni](./RECENSIONI_REMOTE.md) sono disponibili. La prossima tappa sono le funzioni del gestore.
