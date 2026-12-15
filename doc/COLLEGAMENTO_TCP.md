# Primo collegamento TCP

Aggiornamento: disponibile il [login reale TCP/JDBC con sessioni](./LOGIN_TCP_JDBC.md). Per le sole prove PING/PONG senza database avviare il server con `--solo-rete`. Il limite attuale dei messaggi e 8192 byte; il valore 256 descritto sotto riguarda la prima tappa. Per compilare la versione attuale seguire la nuova guida, che include anche i componenti condivisi.

Questa tappa aggiunge un server e un client da terminale, senza servizi fittizi, query o collegamenti alla GUI. PostgreSQL e i CSV non vengono letti o modificati. Non e ancora il server completo del Lab B: login, sessioni, servizi applicativi e richiesta delle credenziali DB arriveranno nelle tappe successive.

## Avvio in PowerShell

Serve JDK 21 o successivo, con `javac` e `java` disponibili. Dalla radice del progetto compilare i tre nuovi componenti:

```powershell
javac --release 21 -encoding UTF-8 -d target/rete src/theknife/network/ProtocolloCollegamento.java src/theknife/server/ServerTK.java src/theknife/client/ClientTK.java
```

Nel primo terminale avviare il server:

```powershell
java -cp target/rete theknife.server.ServerTK
```

Lasciarlo aperto. Nel secondo terminale, sempre dalla radice del progetto:

```powershell
java -cp target/rete theknife.client.ClientTK
```

Compare `PING -> PONG`. Il client rimane collegato: digitare `PING` seguito da Invio per riprovare, oppure `QUIT` per ricevere `BYE` e uscire. Aprire un terzo terminale e avviare lo stesso client per verificare due connessioni contemporanee. Chiudendo un client l'altro deve continuare a rispondere. Il server termina con Ctrl+C.

## Collegamento fra due PC

Sul PC che ospita il server, per ascoltare sulle interfacce di rete:

```powershell
java -cp target/rete theknife.server.ServerTK 5050 0.0.0.0
```

Sul secondo PC, dopo aver compilato i medesimi componenti, indicare l'IPv4 del PC server al posto di `192.168.1.10`:

```powershell
java -cp target/rete theknife.client.ClientTK 192.168.1.10 5050
```

Gli indirizzi sono esempi; `0.0.0.0` serve per l'ascolto, non come destinazione del client. Usare `ipconfig` sul PC server per individuare l'IPv4 dell'interfaccia usata. Le due postazioni devono potersi raggiungere e il firewall deve consentire al processo Java la porta TCP scelta sulla rete privata di prova. Per questo test non occorre aprire la porta PostgreSQL 5432 e non occorrono credenziali DB.

## Protocollo e limiti attuali

| Richiesta | Risposta | Effetto |
| --- | --- | --- |
| `PING` | `PONG` | Controlla il collegamento. |
| `QUIT` | `BYE` | Il server chiude la singola connessione. |
| Altro comando | `ERROR COMANDO_NON_SUPPORTATO` | La connessione resta utilizzabile. |

Ogni messaggio e una riga UTF-8 terminata da LF; e accettato anche CRLF. Il contenuto e limitato a 256 byte, incluso l'eventuale CR. Il limite viene applicato prima di accumulare altri byte in memoria. Comandi maiuscoli, nessuna normalizzazione automatica.

Il [server](../src/theknife/server/ServerTK.java) usa un pool con massimo 16 connessioni attive e senza coda di connessioni in attesa di un worker. A capacita esaurita risponde `ERROR SERVER_OCCUPATO` e chiude il nuovo socket. Un client inattivo per 60 secondi durante una lettura riceve `ERROR TIMEOUT` e viene disconnesso. Un messaggio troppo lungo o incompleto causa chiusura con errore di collegamento, se il peer e ancora raggiungibile. Questi limiti sono scelte iniziali, da rivedere con il protocollo applicativo.

Il [client](../src/theknife/client/ClientTK.java) ha timeout di cinque secondi per connessione e lettura della risposta; invia una richiesta alla volta sulla singola connessione. I client diversi lavorano in parallelo. In caso di errore di trasporto il client chiude il socket, evitando di riutilizzare uno stream con risposte non piu allineate.

## Test automatici

```powershell
python tests/run_network_tests.py
```

Se il comando `python` richiama lo Store, usare l'interprete Python effettivamente installato, come per lo script database. Il runner compila il progetto in una cartella temporanea e usa solo porte libere assegnate automaticamente su localhost. Prova connessioni simultanee, 100 PING concorrenti, messaggi frammentati e multipli, comandi ignoti, saturazione, disconnessioni, timeout e arresto con socket aperti. Tutti i server di test vengono chiusi. Il test locale non sostituisce la prova manuale fra due computer.

## Stato della parte database del compagno

Da quanto presente nel repository e dalla verifica locale riferita dall'utente:

- Schema SQL, procedura di creazione e importazione disponibili; importazione locale confermata con 17.744 ristoranti. Non devono essere riscritti da zero.
- Esistono [repository utenti](../src/theknife/database/UtenteRepository.java) e [servizio utenti](../src/theknife/service/ServizioUtenti.java) JDBC per registrazione/login. Sono una base da verificare su PostgreSQL e adattare al [contratto condiviso](./CONTRATTO_SERVIZI_INIZIALE.md): attualmente restituiscono il vecchio modello e propagano errori SQL.
- Mancano servizi/repository JDBC per ricerca e dettagli, statistiche e recensioni, preferiti, creazione/proprieta dei ristoranti e risposte. La ricerca attuale della GUI usa ancora CSV.
- Vanno completati validazioni, autorizzazioni sui dati, traduzione degli errori e transazioni, verificandoli anche con scritture concorrenti.
- Per importare fedelmente tutti i dati storici, restano da recuperare utenti mancanti o da concordare esplicitamente le esclusioni documentate nella [guida database](../database/README.md).
- ER e schema relazionale devono essere coerenti con SQL e operazioni finali. Non e stato trovato un diagramma ER separato nel repository esaminato; potrebbe essere gia disponibile al compagno fuori dal repository. Va condiviso e documentato insieme alle query e ai test.

Prima consegna utile del compagno: registrazione/login JDBC verificati e login adattato all'interfaccia comune; poi ricerca con filtri. La rete puo avanzare mentre questi servizi vengono completati.
