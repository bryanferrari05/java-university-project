# Login grafico attraverso il server

Aggiornamento: disponibili la [ricerca remota con accesso ospite](./RICERCA_REMOTA.md), il [dettaglio con recensioni](./DETTAGLIO_REMOTO.md), la [registrazione remota](./REGISTRAZIONE_REMOTA.md), i [preferiti dei clienti](./PREFERITI_REMOTI.md) e la [scrittura delle recensioni](./RECENSIONI_REMOTE.md). Dal login si puo creare un account Cliente o Gestore e tornare ad accedere. La home include Ristoranti, Profilo e, per il cliente, Preferiti e Le mie recensioni.

L'avvio ordinario di TheKnife apre ora il login remoto. La finestra chiede indirizzo e porta del server Java (predefiniti 127.0.0.1 e 5050), username e password applicativi. Il client grafico non apre JDBC, non richiede la password PostgreSQL e non consulta i CSV per autenticarsi.

## Avvio

Ricompilare i sorgenti dalla radice del progetto, in PowerShell:

```powershell
$sorgenti = (Get-ChildItem src -Recurse -Filter *.java).FullName
javac --release 21 -encoding UTF-8 -d target/rete $sorgenti
```

Nel terminale che ospita il server, seguire la [guida JDBC](./LOGIN_TCP_JDBC.md) per preparare il driver e un account, se non esiste ancora, quindi avviare:

```powershell
$cp = "target/rete;$env:USERPROFILE\.m2\repository\org\postgresql\postgresql\42.7.8\postgresql-42.7.8.jar"
java -cp $cp theknife.server.ServerTK
```

Il server chiede host, porta, nome database e credenziali PostgreSQL. Gli account applicativi esistenti restano validi; nuovi account si creano esplicitamente con **Crea account** nel login oppure con il comando CreaUtenteTK. Non vengono aggiunti utenti automaticamente all'avvio.

In un secondo terminale avviare il client grafico:

```powershell
java -cp target/rete theknife.TheKnife
```

Su un altro computer usare il medesimo comando, poi inserire nel form l'indirizzo del PC server e la porta del server Java. Il server deve ascoltare sull'interfaccia di rete appropriata, come descritto nella [guida TCP](./COLLEGAMENTO_TCP.md). Il client non ha bisogno del driver PostgreSQL.

I vecchi JAR non vengono aggiornati da questi comandi: eseguire le classi ricompilate per provare le modifiche.

## Flusso e confini di questa tappa

1. Compilare il form e premere Accedi. La password non viene privata degli spazi e viene subito rimossa dal campo dopo l'invio.
2. Durante il login i campi e il pulsante Accedi sono disabilitati, evitando invii duplicati; Annulla e la chiusura della finestra restano disponibili. Connessione e autenticazione vengono eseguite da un SwingWorker.
3. In caso di errore il messaggio viene mostrato nel form e i campi vengono riabilitati. Non si apre la home con credenziali errate, server assente o login incompleto.
4. Dopo il successo, la stessa connessione autenticata passa alla home. Vengono mostrati username, nome, cognome, ruolo e domicilio restituiti dal server, senza password o hash.
5. La home permette verifica della connessione e logout. Un controllo della sessione ogni 20 secondi mantiene attiva la connessione e rileva perdita della sessione, senza bloccare Swing.
6. Il logout viene richiesto al server in background, poi il socket viene chiuso e si riapre il login con indirizzo e porta precedenti. Se il server non risponde, il socket viene comunque chiuso.
7. Chiudendo la finestra si arrestano timer e operazioni pendenti e si chiude la connessione. Il server invalida la sessione alla disconnessione. Annullando un login in corso non deve comparire successivamente una home inattesa.

La home remota espone ricerca, consultazione del dettaglio, preferiti e gestione delle proprie recensioni; la registrazione e disponibile dal login. Le funzioni del gestore restano da integrare. La GUI remota non riutilizza lo stato globale CSV e non mescola gli identificatori PostgreSQL con gli indici dei CSV.

La versione CSV rimane esplicitamente accessibile:

```powershell
java -cp target/rete theknife.TheKnife --csv
```

In questa modalita rimangono il menu e il login locali precedenti. Gli account creati nei CSV e quelli PostgreSQL sono indipendenti. Non e un ripiego automatico quando il server non e disponibile.

Il trasporto eredita i limiti della tappa TCP/JDBC, incluso TCP in chiaro; per le prove usare localhost o una rete privata di test.

## Verifiche eseguite

Il [runner JDBC](../tests/run_login_tests.py) verifica ora anche i [componenti del login grafico](../tests/theknife/GuiLoginChecks.java), senza aprire finestre e usando un cluster PostgreSQL temporaneo separato. Non richiede o usa le credenziali del DB di sviluppo.

Verificati due login grafici simultanei, callback sul thread Swing, reattivita dell'EDT, prevenzione di invii duplicati, password cancellata dal form, profili e ruoli, trasferimento della connessione alla home, logout indipendente, credenziali errate con possibilita di riprovare, annullamento mentre il server non risponde e assenza di collegamento allo stato CSV. Sono stati renderizzati e ispezionati i pannelli di login e home.

Restano da provare interattivamente le finestre complete e la rete fra due computer. Le prove automatiche e il rendering dei pannelli non sostituiscono questo collaudo.
