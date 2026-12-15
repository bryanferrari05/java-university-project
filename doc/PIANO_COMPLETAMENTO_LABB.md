# TheKnife — Piano di completamento del Laboratorio B

Data: 10 dicembre 2026. Stato: piano operativo da attuare.

Avanzamento ricerca: disponibile [ricerca GUI-TCP-JDBC e ingresso ospite](./RICERCA_REMOTA.md), con filtri combinabili, caricamento iniziale per luogo/domicilio e tabella risultati. Verificata su PostgreSQL temporaneo; dettaglio completo e funzioni personali via server restano successivi.

Avanzamento GUI: disponibile [login grafico remoto e home con profilo](./LOGIN_GRAFICO.md), con I/O in background, logout e ciclo di vita della connessione. La home remota non usa i dati CSV; ricerca e funzioni personali via server restano da integrare. La versione locale e avviabile con `--csv`.

Avanzamento autenticazione: realizzato [login TCP/JDBC con sessioni separate](./LOGIN_TCP_JDBC.md), configurazione DB all'avvio, logout e comando esplicito di creazione account. Verificato su PostgreSQL isolato; la GUI e la ricerca non sono ancora collegate al server.

Avanzamento rete: realizzato il [primo collegamento TCP](./COLLEGAMENTO_TCP.md), con client/server da terminale, PING/PONG, connessioni concorrenti limitate e test locali. Non include ancora autenticazione, sessioni o chiamate JDBC. Per scelta dell'utente questa tappa non usa servizi fittizi.

Avanzamento database: disponibili [procedura di creazione e importazione CSV](../database/README.md), validazione dei riferimenti e popolamento completo per dataset coerenti. Verificati anche i dati recuperabili del dataset attuale su PostgreSQL temporaneo; restano da recuperare gli utenti storici mancanti per un'importazione completa fedele e da integrare i servizi JDBC con il futuro server.

Per la divisione concordata fra rete/concorrenza e database/query, seguire il [piano di lavoro per due persone](./PIANO_LAVORO_DUE_PERSONE.md), che dettaglia ordine, attività parallele e consegne reciproche.

Aggiornamento di ambito: su richiesta dell'utente, il primo intervento riguarda le discrepanze funzionali mantenendo i CSV. Le correzioni e le verifiche di questa tappa sono descritte nelle [note CSV](./CORREZIONI_CSV.md). Le fasi PostgreSQL e client/server restano successive; la tabella iniziale sotto descrive la baseline precedente alle correzioni.

Obiettivo: completare il progetto richiesto dal Lab B conservando la GUI Swing e le funzionalità riutilizzabili del Lab A, introducendo un server Java concorrente e PostgreSQL come archivio condiviso. Questo documento non avvia l'implementazione e non certifica le funzionalità non ancora collaudate.

## 1. Punto di partenza verificato

| Area | Evidenza attuale | Lavoro residuo |
| --- | --- | --- |
| Sorgenti e GUI | 42 file Java; compilazione diretta riuscita con `javac --release 21`. Schermate e flussi principali presenti nel codice. | Collaudo dei flussi e adattamento ai servizi remoti. |
| Maven | [pom.xml](../pom.xml) con Java 21, compilatore e driver PostgreSQL. | Verificare Maven nell'ambiente; risorse, test, due JAR eseguibili, setup DB e JavaDoc. |
| Database | [schema SQL](../database/schema.sql) con sei tabelle e diversi vincoli; script iniziale dei ruoli. | Confrontare con DB effettivo, documentare ER/relazionale, import riproducibile, completare vincoli e query. |
| Utenti JDBC | Connessione, repository, servizio e programmi di prova presenti. | Verifica su PostgreSQL e integrazione nel server. La GUI usa ancora il controller CSV. |
| Altri dati | Ristoranti, recensioni e preferiti gestiti tramite CSV e memoria locale. | Repository e servizi PostgreSQL; migrazione degli identificatori e delle relazioni. |
| Rete | Nessun server applicativo o client remoto individuato. | Protocollo, connessioni, sessioni, autorizzazioni e concorrenza. |
| Documentazione | Manuali del Lab A e JavaDoc generata presenti. | Aggiornamento completo al Lab B, UML, ER, istruzioni e materiali di consegna. |

Il [piano precedente](../TheKnife_LabB_Piano_di_lavoro.pdf) riporta anche avanzamenti provenienti da conversazioni precedenti, tra cui dati già importati e operazioni JDBC sui ristoranti. Questi punti non sono stati verificati nel repository esaminato: vanno controllati nella fase 0 prima di considerarli acquisiti. Non è stato eseguito alcun test sul database reale.

## 2. Architettura e decisioni iniziali

Flusso da ottenere:

```text
GUI Swing → servizi client → rete → serverTK → servizi applicativi → repository JDBC → PostgreSQL
```

Decisioni proposte per contenere la complessità:

- Conservare inizialmente un solo progetto Maven e l'attuale directory dei sorgenti, con package separati `theknife.common`, `theknife.client` e `theknife.server`. Non serve una conversione multi-modulo per rispettare il requisito dei due eseguibili.
- Produrre `clientTK.jar` e `serverTK.jar` con entry point distinti e dipendenze/risorse necessarie all'esecuzione.
- Usare socket TCP e messaggi JSON con framing esplicito, per esempio prefisso di lunghezza e limite massimo del messaggio. Dichiarare tramite Maven l'eventuale libreria JSON usata. TCP/JSON sono scelte del gruppo, non vincoli imposti dalle slide.
- Per la prima versione, una connessione persistente per client, una richiesta alla volta sulla singola connessione e sessione associata al relativo handler. Client diversi vengono serviti in parallelo.
- Usare un executor con capacità limitata, timeout e chiusura ordinata delle connessioni; evitare thread illimitati e accesso JDBC sul thread grafico.
- Tenere credenziali DB e JDBC sul server. L'identità delle operazioni protette deriva dalla sessione autenticata; il server verifica ruolo e proprietà dei dati.
- Usare identificatori PostgreSQL stabili per utenti, ristoranti e recensioni. Eliminare la dipendenza dal numero di riga dei CSV.
- Preservare la GUI durante la migrazione: sostituire progressivamente le chiamate ai controller locali attraverso servizi client, senza riscrivere tutte le schermate insieme.

Prima di implementare i servizi, fissare campi dei DTO, prezzi, valori mancanti, semantica dei filtri, codici di errore e contratti delle operazioni. Non aggiungere un limite di una recensione per utente/ristorante come se fosse richiesto: le specifiche non lo impongono esplicitamente.

## 3. Fasi operative

### Fase 0 — Baseline e ambiente riproducibile

Dipendenze: nessuna. Priorità: iniziare qui.

- [ ] Conservare una baseline Git del Lab A, includendo consapevolmente solo i file destinati al progetto; lavorare poi sul completamento Lab B con modifiche piccole.
- [ ] Verificare JDK scelto, Maven e PostgreSQL. Il JDK presente durante l'analisi è 23; il progetto imposta Java 21. Maven non era disponibile nel `PATH` della sessione.
- [ ] Provare una build Maven pulita e annotare i problemi di classpath e risorse, comprese le icone.
- [ ] Provare i flussi attuali con dati di test separati: guest, login, registrazione, ricerca, preferiti, recensioni e gestore.
- [ ] Inventariare il DB effettivamente disponibile, i dati importati e l'eventuale codice del compagno non ancora presente qui. Confrontare il DB con gli script versionati senza sovrascrivere dati di sviluppo.
- [ ] Creare una matrice requisito → componente → verifica e un elenco dei difetti confermati.

**Uscita:** baseline riconoscibile, ambiente descritto e stato reale del DB noto. Non ripetere lavoro già disponibile altrove prima di averlo confrontato.

### Fase 1 — Contratto dei servizi e progettazione

Dipendenze: fase 0.

- [ ] Definire operazioni, input, output e permessi per autenticazione, ricerca/dettagli, preferiti, recensioni, ristoranti del gestore, riepiloghi e risposte.
- [ ] Definire DTO condivisi privi di dettagli Swing/JDBC; evitare di inviare password hash o credenziali DB nelle risposte.
- [ ] Definire codici di errore almeno per validazione, autenticazione, accesso negato, dato assente, conflitto e servizio indisponibile.
- [ ] Fissare il comportamento di città/vicinanza, intervalli di prezzo in euro, media delle recensioni e ristoranti senza recensioni. Per la prima versione usare una selezione per località coerente e documentata; un raggio geografico non è imposto dalle slide.
- [ ] Disegnare architettura, primo UML delle classi e sequenze di login/ricerca/scrittura.
- [ ] Produrre analisi dei requisiti DB, ER iniziale, ER ristrutturato e schema relazionale; motivare cardinalità, vincoli e trasformazioni.

**Uscita:** client e server possono essere sviluppati contro lo stesso contratto; schema e diagrammi spiegano le decisioni prima dell'integrazione.

### Fase 2 — PostgreSQL completo e migrazione dati

Dipendenze: fase 1. Può procedere in parallelo con la fase 3.

- [ ] Allineare nomi e campi alle specifiche, compresa la tabella `RistorantiTheKnife`, e aggiornare coerentemente SQL e query.
- [ ] Preparare creazione del database/schema, ruoli applicativi iniziali e import del dataset con istruzioni ripetibili su DB vuoto.
- [ ] Definire il trattamento dei prezzi del dataset: i simboli di fascia non rappresentano automaticamente un importo medio in euro. Usare dati verificabili o dati dimostrativi esplicitamente dichiarati; documentare valori mancanti e limiti.
- [ ] Se si conservano utenti, preferiti, recensioni e proprietà dei CSV, creare mapping tra vecchie righe e nuovi ID. Non assumere che gli ID generati coincidano con gli indici dei file.
- [ ] Verificare e completare il servizio utenti esistente: validazioni, unicità username, autenticazione, ruolo e domicilio. Valutare un hash dedicato con salt e la compatibilità con gli hash precedenti.
- [ ] Realizzare repository e servizi di ristoranti, recensioni, preferiti e risposte, indipendenti dalla GUI.
- [ ] Implementare ricerca con luogo obbligatorio e filtri combinabili per cucina, prezzo, delivery, prenotazione e media delle recensioni.
- [ ] Definire transazioni per operazioni composte: per esempio inserimento ristorante e collegamento al gestore devono riuscire o fallire insieme.
- [ ] Garantire con vincoli/query atomiche unicità dei preferiti e massimo una risposta per recensione. Per una risposta memorizzata sulla recensione, un aggiornamento condizionale e il controllo delle righe aggiornate devono gestire due richieste concorrenti.
- [ ] Gestire connessioni JDBC per operazione/transazione o tramite pool, senza condividere una singola `Connection` fra thread; usare query parametrizzate e rilascio delle risorse.

**Uscita:** DB ricreabile e servizi verificati su dati controllati, con autorizzazioni, persistenza e rollback corretti. Documentare già qui query, vincoli ed ER.

### Fase 3 — Server e client di rete

Dipendenze: fase 1; per iniziare non serve attendere tutti i repository.

- [ ] Implementare avvio di `serverTK`, richiesta di host e credenziali DB, configurazione della porta e verifica di connessione.
- [ ] Implementare accept loop, handler dei client, executor, timeout, limiti dei messaggi e arresto ordinato.
- [ ] Implementare codifica/decodifica, dispatcher delle operazioni e risposte di errore.
- [ ] Implementare login, logout e sessione separata per ogni connessione. Alla disconnessione invalidare la sessione; una riconnessione richiede nuova autenticazione.
- [ ] Verificare permessi sul server, compresa la proprietà di recensioni e ristoranti. Rifiutare richieste che tentano di agire come un altro utente.
- [ ] Realizzare il componente di connessione client con host/porta del server e gestione di server assente, timeout e connessione persa.
- [ ] Usare temporaneamente servizi fittizi per verificare trasporto e dispatcher; sostituirli con i servizi reali durante l'integrazione.
- [ ] Verificare isolamento delle sessioni e servizio contemporaneo di almeno due client.

**Uscita:** due client comunicano con il server con identità separate; una richiesta malformata o una disconnessione non arresta il processo server.

### Fase 4 — Primo percorso completo: avvio, login e ricerca

Dipendenze: fase 3 e servizi utenti/ristoranti della fase 2.

- [ ] Collegare il server ai servizi JDBC reali e uniformare la traduzione degli errori.
- [ ] Collegare accesso guest, registrazione e login della GUI al client remoto.
- [ ] Collegare elenco iniziale, ricerca, dettagli, recensioni pubbliche e statistiche.
- [ ] Eseguire richieste remote fuori dall'Event Dispatch Thread, per esempio con `SwingWorker`, aggiornando i componenti Swing sul thread grafico.
- [ ] Aggiungere stato di caricamento e gestione degli errori; evitare invii duplicati durante le operazioni.
- [ ] Applicare anonimato delle recensioni guest nel servizio/DTO restituito, non soltanto nascondendo l'autore nell'interfaccia.
- [ ] Provare il percorso senza leggere CSV in esecuzione: guest → località → ricerca → dettagli; registrazione → login → elenco del domicilio.

**Uscita / primo traguardo dimostrabile:** due GUI usano lo stesso server e lo stesso PostgreSQL per consultazione e autenticazione. Il client non apre JDBC e l'interfaccia resta reattiva.

### Fase 5 — Tutte le scritture e completamento funzionale

Dipendenze: fase 4 e relativi servizi della fase 2.

Migrare una funzionalità alla volta, verificandone subito la persistenza e la visibilità dall'altro client:

1. Preferiti: aggiunta, rimozione, elenco personale e assenza di duplicati.
2. Recensioni: inserimento, elenco personale, modifica e cancellazione da parte dell'autore; aggiornamento di media e conteggio.
3. Ristoranti: inserimento con gestore autenticato, elenco dei propri locali e riepiloghi.
4. Risposte: visualizzazione delle recensioni dei propri locali e singola risposta del proprietario.

Difetti già individuati da correggere durante questi passaggi:

- [ ] Il filtro stelle deve usare la media delle recensioni, non il riconoscimento Michelin.
- [ ] I filtri prezzo devono usare importi medi in euro e intervalli coerenti, non il conteggio dei simboli di valuta.
- [ ] Il modulo nuovo ristorante deve gestire nazione, coordinate e prezzo secondo il modello concordato, oltre ai campi già presenti.
- [ ] La risposta del gestore non deve far scomparire le azioni di modifica/eliminazione della recensione per il suo autore.
- [ ] L'elenco dei ristoranti del gestore deve mostrare la valutazione media richiesta; rendere disponibile anche il conteggio nel riepilogo.
- [ ] Sostituire tutti i riferimenti agli ID-riga con ID persistenti e usare un ID recensione specifico anche per le risposte.
- [ ] Rimuovere dai percorsi applicativi letture/scritture CSV e vecchi controller non più necessari. Conservare il CSV solo dove serve come sorgente di import documentata.
- [ ] Se si verifica un errore di persistenza, mostrare l'errore senza confermare erroneamente il salvataggio.

**Uscita:** tutti i flussi richiesti funzionano tramite server; scritture e relazioni rimangono corrette dopo riavvio di client e server.

### Fase 6 — Collaudo distribuito e correzioni

Dipendenze: fase 5. I controlli delle singole funzionalità iniziano già nelle fasi precedenti.

Usare un piccolo dataset di test con risultati attesi espliciti. JUnit è ammesso ma non obbligatorio: scegliere verifiche ripetibili che controllino il risultato, non semplici stampe a video.

| Prova | Risultato atteso |
| --- | --- |
| Guest, cliente e gestore | Ogni ruolo vede e può eseguire le azioni previste; richieste dirette non autorizzate respinte dal server. |
| Filtri singoli e combinati | Luogo obbligatorio; prezzi, servizi, cucina, media e casi senza risultati coerenti. |
| Media e conteggio | Un caso noto, ad esempio voti 2 e 4, produce media 3 e conteggio 2; modifica/eliminazione aggiornano i risultati. |
| Più client | Sessioni distinte; una scrittura completata è visibile alla lettura successiva dell'altro client. |
| Registrazioni concorrenti | Per lo stesso username viene creato un solo account; maiuscole/minuscole trattate secondo la regola documentata. |
| Preferiti concorrenti | Nessun duplicato della coppia utente/ristorante. |
| Risposte concorrenti | Per la stessa recensione una sola risposta accettata; l'altra richiesta riceve un esito di conflitto. |
| Operazione composta interrotta | Rollback senza ristorante orfano o relazioni parziali. |
| Rete e DB indisponibili | Errori comprensibili, nessun falso messaggio di successo, risorse rilasciate; server operativo quando il guasto lo consente. |
| Riavvio e due postazioni | Dati persistenti e funzionamento su due computer in rete con configurazione documentata. |

**Uscita:** esiti annotati, difetti bloccanti risolti e comportamento spiegabile all'orale.

### Fase 7 — Consegna riproducibile e documentazione finale

Dipendenze: aggiornamenti documentali continui dalla fase 1; chiusura dopo la fase 6.

- [ ] Configurare e verificare la produzione Maven di due JAR eseguibili, con entry point, dipendenze e risorse corrette. Inserire gli eseguibili nella directory prevista dalla consegna.
- [ ] Definire un comando/profilo Maven per predisporre DB e dati con configurazione esterna; non riusare comandi distruttivi sul DB di sviluppo. Descrivere prerequisiti e comportamento su DB già popolato.
- [ ] Configurare generazione JavaDoc e consegnarla dentro la documentazione richiesta.
- [ ] Separare correttamente sorgenti applicativi e prove: le attuali classi `Test...` dentro il percorso principale non costituiscono automaticamente una suite eseguita da Maven.
- [ ] Aggiornare manuale utente PDF con frontespizio, autori, data/versione, indice, requisiti, installazione, avvio di server/client, uso e screenshot, dataset di test, limiti e fonti.
- [ ] Aggiornare manuale tecnico PDF con gli stessi elementi editoriali, architettura, protocollo, sessioni, concorrenza, errori, strutture dati, algoritmi, pattern e librerie motivati, UML statico/dinamico, progettazione DB e SQL. Eliminare le descrizioni del solo Lab A ormai superate.
- [ ] Consegnare ER iniziale/ristrutturato, schema relazionale e diagrammi UML leggibili, mantenendo anche gli originali modificabili.
- [ ] Completare intestazioni di tutti i file Java e [autori.txt](../autori.txt) con nomi, matricole, sede e link richiesto.
- [ ] Riscrivere [README.txt](../README.txt) con comandi effettivamente provati per ambiente, DB, build, JavaDoc e avvio dei due JAR. Allineare anche l'altro README per evitare istruzioni discordanti.
- [ ] Verificare da clone pulito su un'altra macchina o ambiente: predisposizione DB, `mvn clean verify`, generazione documentazione e avvio dei due JAR. I comandi aggiuntivi di setup DB/JavaDoc saranno quelli configurati e verificati durante l'implementazione.
- [ ] Controllare organizzazione finale: sorgenti, eseguibili, eventuali librerie esterne, manuali PDF, diagrammi, JavaDoc, POM, README e autori.
- [ ] Preparare una dimostrazione breve e ripetibile: guest e ricerca, cliente e recensione, gestore e risposta, due client simultanei. Entrambi i membri devono saper spiegare il sistema completo.
- [ ] Verificare su E-learning la scadenza effettiva dell'appello e la procedura di consegna. Le slide non sostituiscono l'avviso specifico dell'appello.

**Uscita:** un valutatore può clonare il repository, predisporre l'ambiente e usare entrambi gli eseguibili seguendo soltanto le istruzioni consegnate.

## 4. Ripartizione proposta per due persone

Riprende la divisione contenuta nel piano precedente; è una proposta organizzativa, non la certificazione di incarichi già svolti.

| Responsabile | Ambito principale | Risultati da consegnare all'altro |
| --- | --- | --- |
| Tu | Protocollo, rete, server concorrente, sessioni, client e adattamento Swing. | Contratti condivisi, server/client funzionanti, UML, prove rete e integrazione GUI. |
| Compagno | Audit PostgreSQL, ER/relazionale, SQL/import, JDBC, servizi e transazioni. | Setup DB riproducibile, servizi Java senza dipendenze dalla GUI, prove dati e documentazione DB. |
| Entrambi | Contratti, modelli, autorizzazioni, Maven, integrazione, test finali e manuali. | Versione unica funzionante e comprensibile a entrambi. |

Le autorizzazioni di ingresso e l'identità di sessione spettano al server; le operazioni sui dati devono verificare anche la proprietà delle risorse e garantirne atomicità. Concordare questi controlli nel contratto, evitando due interpretazioni diverse.

Lavorare in parallelo dopo la fase 1: uno realizza trasporto/sessioni contro servizi fittizi, l'altro realizza SQL/JDBC contro lo stesso contratto. Integrare appena disponibili utenti e ricerca, senza attendere la fine di tutti i servizi. Coordinare modifiche a modelli condivisi e POM prima di unirle.

## 5. Ordine immediato e regola di avanzamento

Prossime cinque attività, nell'ordine:

1. Verificare Maven e DB reale, recuperando l'eventuale lavoro già svolto dal compagno.
2. Fissare contratto utenti/ricerca, DTO e regole di prezzo/ID.
3. Preparare schema/import riproducibile e uno scheletro client/server.
4. Collegare autenticazione e ricerca JDBC al server.
5. Collegare questi due flussi alla GUI e provarli da due client.

Passare al gruppo successivo di funzionalità dopo aver dimostrato il traguardo corrente. Una voce si chiude con codice, risultato verificato e documentazione pertinente aggiornata; la sola presenza di classi o tabelle non basta.

Non assegnare date rigide prima di conoscere disponibilità di entrambi e appello scelto. La sequenza e i criteri di uscita restano validi anche se il calendario cambia. La prima pianificazione temporale si potrà basare sull'esito delle fasi 0 e 1.

## 6. Fonti e pagine utili

- [01 — Introduzione al corso](../01_LabB_IntroduzioneCorso%20%281%29.pdf): pp. 6, 10, 25–28 per obiettivi, valutazione, GUI, Maven e discussione.
- [02 — Specifiche TheKnife](../02_LabB_Specifiche_Progetto_TheKnife%20%281%29.pdf): pp. 5–15 per dati/funzionalità; 16–17 per distribuzione/concorrenza; 19–21 per progettazione e sorgenti; 23–26 per consegna/valutazione.
- [03 — Documentazione di progetto](../03_LabB_DocumentazioneProgetto%20%281%29.pdf): pp. 3–7 e 11–14 per manuali, UML, ER e JavaDoc.
- [04 — Maven quickstart](../04_LabB_Maven%20quickstart%20%281%29.pdf): pp. 2–10 per ambiente, struttura e ciclo di build.

I documenti riportano riferimenti ad anni accademici differenti: questo piano usa i requisiti tecnici TheKnife forniti, mentre ammissibilità e scadenze vanno riferite agli avvisi del proprio corso/appello.
