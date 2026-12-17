# Ricerca ristoranti da GUI, via server e PostgreSQL

La consultazione dei ristoranti e ora disponibile nella GUI remota, sia dopo il login sia come ospite. Il client invia i filtri al server, il servizio JDBC interroga PostgreSQL e i risultati vengono mostrati in una tabella ordinabile. Questo percorso non legge o scrive CSV e non richiede al client driver o credenziali PostgreSQL.

## Avvio

Ricompilare dalla radice del progetto:

```powershell
$sorgenti = (Get-ChildItem src -Recurse -Filter *.java).FullName
javac --release 21 -encoding UTF-8 -d target/rete $sorgenti
```

Arrestare il server precedente con Ctrl+C e riavviare la versione aggiornata in modalita JDBC:

```powershell
$cp = "target/rete;$env:USERPROFILE\.m2\repository\org\postgresql\postgresql\42.7.8\postgresql-42.7.8.jar"
java -cp $cp theknife.server.ServerTK
```

Inserire la configurazione PostgreSQL del proprio database, normalmente localhost, 5432, dbTK e l'utente amministrativo scelto. Il nome utente e la password PostgreSQL rimangono sul server. L'account applicativo non e necessario per la consultazione guest.

Nel secondo terminale:

```powershell
java -cp target/rete theknife.TheKnife
```

Per il primo test non serve ricreare il database o reimportare i ristoranti. I JAR precedenti non vengono aggiornati da questi comandi.

## Consultazione

- **Ospite:** indicare server/porta e compilare Luogo (per ospite), poi premere Continua come ospite; username e password possono rimanere vuoti.
- **Utente autenticato:** effettuare il login come nella [guida grafica](./LOGIN_GRAFICO.md). La ricerca iniziale usa il domicilio del profilo.
- All'apertura della home viene caricata automaticamente la ricerca per il luogo iniziale, se presente. Luogo e filtri possono essere modificati nella scheda Ristoranti; il profilo resta nella scheda Profilo.
- Luogo e obbligatorio. Nome e cucina sono filtri testuali facoltativi, senza distinzione di maiuscole e minuscole. Il luogo viene cercato nel testo citta/nazione; non viene calcolato un raggio geografico.
- I limiti del prezzo sono inclusivi e possono essere specificati indipendentemente. Sono ammessi importi non negativi con al massimo due decimali, usando punto o virgola nella GUI. Il minimo non puo superare il massimo.
- Le caselle Delivery e Prenotazione richiedono il servizio quando selezionate; non selezionate significano qualsiasi disponibilita.
- La media minima e facoltativa, anche decimale, da 1 a 5. Tutti i filtri attivi si combinano in AND.
- La tabella riporta nome, citta, cucina, prezzo medio in euro, servizi, media/conteggio, indirizzo, nazione e ID PostgreSQL. Scorrere orizzontalmente per le colonne aggiuntive; cliccare le intestazioni per ordinare.
- Selezionare un risultato e premere **Apri dettaglio**, oppure usare doppio clic/Invio: la [consultazione completa](./DETTAGLIO_REMOTO.md) mostra caratteristiche, recensioni e risposte. Gli autori sono anonimi per gli ospiti direttamente sul server. Tornando ai risultati si conservano filtri, ordinamento e selezione.
- Il cliente autenticato puo premere **Aggiungi ai preferiti** sul risultato selezionato; la nuova [scheda Preferiti](./PREFERITI_REMOTI.md) permette elenco personale, dettaglio e rimozione.

Un prezzo sconosciuto o una media senza recensioni sono indicati come N/D. Un locale senza prezzo medio noto non soddisfa filtri numerici sul prezzo; un locale senza recensioni non soddisfa un filtro sulla media. Il confronto usa la media esatta; la tabella ne arrotonda soltanto la visualizzazione. I riconoscimenti Michelin non partecipano al filtro.

Nel dataset originale molti prezzi sono fasce simboliche: se tutti i locali di una ricerca hanno prezzo medio NULL, attivare un filtro sul prezzo puo quindi dare zero risultati. Non vengono inventati importi a partire da simboli di valuta.

## Errori, concorrenza e ciclo di vita

Ricerca e aggiornamento della sessione usano SwingWorker. Durante la ricerca i filtri vengono disabilitati per evitare invii duplicati; i risultati precedenti sono cancellati quando parte una nuova richiesta valida. Nessun risultato viene distinto da errore del servizio o guasto della connessione.

La stessa connessione legge atomicamente intestazione e righe di una risposta prima di inviare altre operazioni: ricerca, login e verifica della sessione non possono mescolare i messaggi. Connessioni diverse continuano a essere servite in parallelo.

La home dell'ospite mantiene la connessione tramite PING; quella autenticata verifica la propria sessione con ME. La chiusura della home ferma timer/worker e chiude il socket, interrompendo anche una lettura in corso. Logout/Torna al login termina la connessione. Una ricerca guest non autentica l'utente e non abilita operazioni personali.

Il protocollo TK1 aggiunge SEARCH con i filtri, un'intestazione con conteggio e una riga per ristorante, codificando i testi in Base64 UTF-8. Il limite di 8192 byte si applica al singolo messaggio, non all'intero elenco: non vengono troncati silenziosamente i risultati. E previsto un limite di protezione di 100.000 risultati per risposta; oltre tale dimensione viene richiesto di restringere la ricerca. Il trasporto resta TCP in chiaro come nella tappa precedente.

Le query sono parametrizzate; percentuali, underscore, apostrofi e frammenti SQL inseriti nei filtri sono trattati come testo e non come codice o wildcard. Ogni ricerca apre e chiude una connessione JDBC e ha timeout della query. Le medie/conteggi sono aggregati dalla tabella recensioni, con LEFT JOIN per includere anche i locali non recensiti.

## Prove e stato successivo

Il [runner JDBC](../tests/run_login_tests.py) comprende le [prove di ricerca](../tests/theknife/SearchJdbcChecks.java) su un cluster PostgreSQL temporaneo isolato: tutti i filtri, prezzi NULL, ristoranti senza recensioni, media esatta, input non validi, messaggi oltre la dimensione di una riga, 700 risultati, ricerca insieme a ME sulla stessa connessione, errore SQL e ripristino, accesso ospite dalla GUI e caricamento della tabella. Non modifica il database di sviluppo.

La [versione CSV](./CORREZIONI_CSV.md) resta separata e avviabile con `--csv`. Il [dettaglio completo](./DETTAGLIO_REMOTO.md), la [registrazione](./REGISTRAZIONE_REMOTA.md), i [preferiti](./PREFERITI_REMOTI.md) e la [gestione delle proprie recensioni](./RECENSIONI_REMOTE.md) sono disponibili. Dopo scritture confermate, la ricerca viene riletta al ritorno per aggiornare medie e conteggi, mantenendo la selezione se il locale soddisfa ancora i filtri. Le funzioni del gestore rimangono da integrare; non sono aggiunti ordini o prenotazioni effettive.
