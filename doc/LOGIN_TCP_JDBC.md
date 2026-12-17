# Login reale TCP e sessioni per connessione

Aggiornamento: disponibili il [login grafico remoto](./LOGIN_GRAFICO.md), la ricerca e la [registrazione dalla GUI](./REGISTRAZIONE_REMOTA.md). I nuovi account JDBC usano PBKDF2 con salt; il login resta compatibile con gli hash SHA-256 precedenti. La GUI CSV rimane esplicitamente disponibile con `--csv`; i comandi da terminale sotto continuano a funzionare.

Il client da terminale ora esegue il login attraverso il server usando PostgreSQL. Il server conserva il profilo nella sola sessione della connessione e gestisce logout e disconnessione. Nessun servizio fittizio. La GUI e i CSV restano separati: questa tappa non collega ancora le schermate grafiche o la ricerca al server.

## 1. Compilare i sorgenti aggiornati

In PowerShell, dalla radice del progetto:

```powershell
$sorgenti = (Get-ChildItem src -Recurse -Filter *.java).FullName
javac --release 21 -encoding UTF-8 -d target/rete $sorgenti
```

Serve il driver PostgreSQL gia dichiarato nel POM. Su questo PC e stato trovato nella cache Maven; nello stesso terminale impostare:

```powershell
$jdbc = "$env:USERPROFILE\.m2\repository\org\postgresql\postgresql\42.7.8\postgresql-42.7.8.jar"
Test-Path $jdbc
$cp = "target/rete;$jdbc"
```

`Test-Path` deve restituire `True`. Su un altro PC il driver va risolto tramite Maven o reso disponibile specificandone il percorso nel classpath. Non e necessario installare driver aggiuntivi con Stack Builder.

## 2. Creare un account applicativo

Se il database contiene solo ristoranti e ruoli, non esiste ancora un utente per il login dell'applicazione. Eseguire esplicitamente:

```powershell
java -cp $cp theknife.database.CreaUtenteTK
```

Il comando chiede prima host, porta, nome database e credenziali PostgreSQL (valori predefiniti: localhost, 5432, dbTK, postgres). Poi chiede nome, cognome, domicilio, username, ruolo e password applicativi. Le due password sono distinte e non sono mostrate nel terminale. Nessuna password viene scritta negli argomenti, nei log o nel repository.

L'account viene inserito nel DB scelto soltanto se i dati sono validi; nessun account dimostrativo viene creato automaticamente all'avvio del server. Per provare identita e ruoli separati, ripetere scegliendo un secondo username e il ruolo ristoratore. I nuovi hash sono PBKDF2-HMAC-SHA256 con salt casuale; gli SHA-256 precedenti continuano a funzionare senza riscrittura automatica. Dettagli nella [guida della registrazione](./REGISTRAZIONE_REMOTA.md).

## 3. Avviare il server JDBC

Nel primo terminale, mantenendo `$cp` impostato:

```powershell
java -cp $cp theknife.server.ServerTK
```

Inserire la configurazione PostgreSQL richiesta. Il server verifica connessione e presenza della tabella utenti prima di aprire la porta TCP. Credenziali errate, database mancante, schema mancante o driver assente impediscono l'avvio con un messaggio generico che non espone segreti. La configurazione JDBC usa timeout e una nuova connessione per ogni operazione.

La porta del server Java rimane 5050, distinta dalla porta PostgreSQL 5432. Per ascoltare anche su altre interfacce usare gli argomenti `5050 0.0.0.0`; le credenziali DB restano richieste soltanto dal server.

## 4. Avviare uno o piu client

Nel secondo terminale:

```powershell
java -cp target/rete theknife.client.ClientTK
```

Il client non ha bisogno del driver JDBC o delle credenziali PostgreSQL. Per raggiungere un altro PC usare `ClientTK IP_DEL_SERVER 5050`.

Comandi, seguiti da Invio:

| Comando | Comportamento |
| --- | --- |
| `PING` | Verifica collegamento, risponde PONG anche come guest. |
| `LOGIN` | Chiede username/password applicativi, con password nascosta. |
| `ME` | Mostra username, ID e ruolo della sessione corrente; prima del login restituisce NON_AUTENTICATO. |
| `LOGOUT` | Elimina la sessione, lasciando la connessione aperta; e idempotente. |
| `QUIT` | Chiude la connessione e quindi la sua sessione. |

Aprire un terzo terminale e accedere con un altro account. Il logout del primo non deve modificare il profilo del secondo. Un tentativo di login sostituisce la precedente identita: se fallisce, la connessione rimane guest. Una nuova connessione richiede sempre un nuovo login. Username confrontati senza distinzione di maiuscole; la password non viene modificata, normalizzata o privata degli spazi.

Usare un terminale PowerShell interattivo per i comandi che chiedono password. In console Debug o con input rediretto Java potrebbe non disporre di una console sicura: il comando si ferma, senza ripiegare su password visibili.

## Protocollo e limiti

Le richieste di autenticazione hanno versione `TK1`, tipo operazione e campi separati da TAB. I testi sono codificati Base64 UTF-8 per gestire spazi, accenti, TAB e ritorni a capo senza rompere il framing a righe. Le risposte distinguono esito, operazione o codice errore e profilo. Nessuna risposta profilo comprende password o hash.

Base64 non e cifratura: il trasporto TCP di questa tappa e ancora in chiaro. Usarlo su localhost o nella rete privata di prova; prima di esporre credenziali su reti non fidate occorre proteggere il trasporto, per esempio con TLS.

Il limite di messaggio passa da 256 a 8192 byte; i vecchi comandi PING e QUIT rimangono compatibili. Il login limita username a 100 caratteri e password a 1024. Restano massimo 16 client, timeout di inattivita del server di 60 secondi e timeout del client di 5 secondi. Attendere piu di 60 secondi al prompt client puo quindi richiedere una nuova connessione.

Il server in modalita ordinaria ora richiede PostgreSQL. La modalita diagnostica senza accesso ai dati resta disponibile:

```powershell
java -cp target/rete theknife.server.ServerTK --solo-rete
```

In questa modalita il login restituisce SERVIZIO_NON_DISPONIBILE: non viene simulata alcuna autenticazione.

## Verifiche

```powershell
python tests/run_network_tests.py
python tests/run_login_tests.py
```

Se `python` richiama lo Store, usare l'eseguibile Python gia installato con il suo percorso completo. Il test JDBC cerca gli eseguibili PostgreSQL in `C:/Program Files/PostgreSQL/17/bin` e il driver nella cache Maven. Sono configurabili con `--pg-bin` e `--jdbc`.

Il runner JDBC crea un cluster temporaneo su una porta libera localhost, prepara un DB dedicato e due account di prova, esegue richieste vere TCP/JDBC, poi arresta il cluster ed elimina i file temporanei. Non usa le credenziali personali, non si collega al servizio PostgreSQL di sviluppo e non modifica il dbTK con i ristoranti.

Verificati login concorrenti, ruoli e profili distinti, credenziali errate e input non validi, messaggi malformati, logout, nuova connessione, guasto SQL e successivo ripristino. La prova fra due PC e l'integrazione con la GUI restano successive.
