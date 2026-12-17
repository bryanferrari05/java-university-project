# Registrazione remota e password degli account JDBC

Dal login remoto e possibile creare un account Cliente o Gestore. I dati passano al server Java, che li valida e li salva in PostgreSQL. Il client non apre JDBC, non conosce le credenziali PostgreSQL e non modifica i CSV.

## Avvio e uso

Ricompilare dalla radice con Java 21 o successivo:

```powershell
$sorgenti = (Get-ChildItem src -Recurse -Filter *.java).FullName
javac --release 21 -encoding UTF-8 -d target/rete $sorgenti
```

Riavviare il server aggiornato, senza ricreare o importare il database:

```powershell
$cp = "target/rete;$env:USERPROFILE\.m2\repository\org\postgresql\postgresql\42.7.8\postgresql-42.7.8.jar"
java -cp $cp theknife.server.ServerTK
```

Il server richiede la configurazione PostgreSQL. In un secondo terminale:

```powershell
java -cp target/rete theknife.TheKnife
```

Nel login impostare host e porta del server Java, poi premere **Crea account**. Compilare nome, cognome, domicilio, username, ruolo Cliente/Gestore, password e conferma. La data di nascita e facoltativa, nel formato `gg/mm/aaaa`.

Premere **Crea account** nel modulo. Dopo il successo si torna al login con lo username precompilato: inserire nuovamente la password e premere **Accedi**. La registrazione non autentica automaticamente e non apre la home. Il login restituisce il profilo e il ruolo effettivamente salvati.

In caso di errore i dati non segreti restano nel modulo; password e conferma devono essere reinserite. **Torna al login** e la chiusura della finestra interrompono l'attesa e chiudono la connessione. Se la richiesta era gia stata inviata, la chiusura del socket non annulla un inserimento gia effettuato: in caso di esito incerto provare il login prima di ripetere la registrazione. Non ci sono reinvii automatici.

I vecchi JAR non vengono aggiornati dalla compilazione sopra. Per la prova usare le classi ricompilate. Il comando amministrativo `CreaUtenteTK` resta disponibile e genera anch'esso hash PBKDF2 per i nuovi account; la data facoltativa viene raccolta dalla GUI.

## Dati e validazione

`DatiRegistrazione` contiene nome, cognome, domicilio, username, password, data di nascita e ruolo applicativo. La rappresentazione `toString()` omette la password.

| Campo | Regola |
| --- | --- |
| Nome, cognome | Obbligatori, massimo 100 caratteri ciascuno |
| Domicilio | Obbligatorio, massimo 150 caratteri |
| Username | Obbligatorio, massimo 100 caratteri, univoco senza distinzione di maiuscole |
| Password | Non vuota o composta soltanto da spazi, massimo 1024 caratteri; nessun trim o normalizzazione |
| Conferma | Deve coincidere con la password nella GUI; non viene trasmessa al server |
| Data di nascita | Opzionale; data di calendario valida, anno positivo, non futura |
| Ruolo | Solo CLIENTE oppure RISTORATORE; la GUI mostra Cliente oppure Gestore |

Nome, cognome, domicilio e username non ammettono caratteri di controllo; il servizio elimina gli spazi ai bordi. Le lunghezze seguono `String.length()` di Java. Il server ripete sempre la validazione, anche quando il client non e la GUI. I limiti dei campi permettono di restare entro 8192 byte per la richiesta TK1 anche con caratteri Unicode.

La data e salvata in `utenti.data_nascita` come DATE, o NULL quando omessa. Il ruolo scelto e risolto nella tabella `ruoli`; non si accettano ID o privilegi arbitrari dal client.

## Password e compatibilita

I nuovi account JDBC, creati da GUI o da `ServizioUtenti`, usano PBKDF2-HMAC-SHA256 con 600.000 iterazioni, salt casuale di 16 byte generato da SecureRandom e chiave derivata di 32 byte. L'implementazione usa le API crittografiche del JDK, senza nuove dipendenze. Il parametro di costo segue il riferimento [OWASP Password Storage](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html#pbkdf2).

Formato salvato nella colonna esistente `password_hash`:

```text
pbkdf2-sha256$600000$saltBase64$chiaveBase64
```

Il valore rientra nei 255 caratteri gia previsti dallo schema. Password uguali hanno salt e hash differenti. Il login carica il formato hash sul solo server, chiude la connessione JDBC e verifica la password con confronto dei byte tramite MessageDigest.isEqual. Il modello User autenticato non contiene hash o password; neppure risposte, messaggi di errore e rappresentazioni testuali li espongono.

Gli hash SHA-256 esistenti, compresi quelli importati dai CSV, continuano a essere verificati. Non vengono riscritti implicitamente al login. Una loro migrazione o una funzione di cambio password restano da coordinare come attivita finale: aggiungere PBKDF2 ai nuovi account non modifica la protezione degli account storici. Formati corrotti o sconosciuti non autenticano; il costo massimo accettato per PBKDF2 e limitato a 2.000.000 iterazioni.

Il trasporto resta TCP in chiaro come nelle tappe precedenti. Il nuovo hash protegge la conservazione nel database; la protezione del collegamento su reti non fidate resta un'attivita distinta. La versione CSV conserva il proprio formato SHA-256 e resta separata.

## Contratti e persistenza

```text
LoginServerPanel -> RegisterServerPanel -> SessioneRemota -> ClientTK
  -> TCP / SessioneClient -> ServizioRegistrazione / RegistrazioneJdbc
  -> ServizioUtenti -> UtenteRepository -> PostgreSQL
```

`ServizioRegistrazione.registra(DatiRegistrazione)` restituisce l'ID positivo assegnato. E accessibile senza login; una connessione gia autenticata riceve ACCESSO_NEGATO e conserva il proprio profilo. La GUI usa una connessione dedicata al tentativo, chiusa sempre dopo successo, errore o annullamento. I/O e derivazione della password avvengono fuori dal thread Swing; il pulsante di invio e i campi vengono disabilitati durante il tentativo.

Nessuna modifica allo schema e necessaria: si riutilizzano `utenti`, `ruoli`, `data_nascita` e l'indice univoco `idx_utenti_username_lower`. Il nuovo overload di `salvaUtenteConId` mantiene compatibile la firma precedente. L'inserimento e una sola istruzione parametrizzata:

```sql
INSERT INTO utenti(nome,cognome,username,password_hash,residenza,data_nascita,id_ruolo)
SELECT ?,?,?,?,?,?,id_ruolo FROM ruoli WHERE nome_ruolo=?
RETURNING id_utente;
```

Il timeout della query e quattro secondi. L'istruzione e atomica in autocommit: se fallisce non rimane un account parziale. Non si usa un controllo preventivo dello username per decidere l'inserimento: il vincolo UNIQUE protegge anche due richieste contemporanee con maiuscole diverse. SQLState 23505 diventa CONFLITTO. Un ruolo applicativo assente dal DB produce SERVIZIO_NON_DISPONIBILE senza inserimento. Gli errori SQL non vengono mostrati al client.

## Protocollo TK1

Richiesta, con nove campi separati da TAB:

```text
TK1 REGISTER nomeBase64 cognomeBase64 domicilioBase64 usernameBase64 passwordBase64 dataISO ruolo
```

`dataISO` usa il formato `aaaa-mm-gg`, oppure campo vuoto. Il ruolo e CLIENTE o RISTORATORE. Tutti i testi sono Base64 UTF-8; Base64 non e cifratura. Campi mancanti, aggiuntivi, Base64/UTF-8 malformato, data impossibile o ruolo sconosciuto sono respinti.

Successo: `TK1<TAB>OK<TAB>REGISTER<TAB>id`. Non vengono restituiti password, hash o dati personali. Errore: il formato TK1 esistente con codice e messaggio. DATI_NON_VALIDI, CONFLITTO, ACCESSO_NEGATO, SERVIZIO_NON_DISPONIBILE ed ERRORE_INTERNO sono distinti; una risposta applicativa valida lascia il protocollo utilizzabile. Una risposta malformata o interrotta chiude il client.

## Verifiche

Il runner JDBC include `tests/theknife/RegistrationJdbcChecks.java`:

```powershell
& "$env:LOCALAPPDATA\Python\pythoncore-3.14-64\python.exe" tests/run_login_tests.py
```

Viene creato un cluster PostgreSQL temporaneo su porta libera, arrestato alla fine. Le prove non usano il database personale. Sono coperti registrazione e login dei due ruoli, dati e data di nascita persistiti, data omessa, Unicode e lunghezze limite, password senza normalizzazioni, salt differenti, compatibilita SHA-256, hash corrotti, validazione anche sul server, duplicati simultanei, errori SQL e rollback dopo INSERT, ruolo mancante, registrazione senza autenticazione automatica, preservazione di una sessione gia attiva, modulo Swing, errori correggibili, annullamento e risposte malformate.

I pannelli sono renderizzabili tramite `THEKNIFE_GUI_PREVIEW`. La prova interattiva completa delle finestre e la dimostrazione su due PC rimangono da eseguire.

I [preferiti su PostgreSQL](./PREFERITI_REMOTI.md) e la [scrittura delle proprie recensioni](./RECENSIONI_REMOTE.md) sono disponibili per il cliente autenticato, con identita ricavata dalla sessione del server. La prossima funzione sono le operazioni del gestore.
