# TheKnife Lab B — Divisione del lavoro e ordine di integrazione

## Obiettivo e punto di partenza

Tu sviluppi rete, server, concorrenza, sessioni e collegamento della GUI. Il compagno sviluppa progettazione del database, PostgreSQL, importazione, query, repository JDBC e servizi sui dati. Concordate insieme i contratti e integrate una funzionalità alla volta.

Il progetto attuale rimane basato sui CSV, con le [correzioni funzionali già realizzate](./CORREZIONI_CSV.md). Questo documento pianifica il lavoro successivo: non avvia la migrazione né certifica che i componenti futuri siano già pronti. Il [piano generale](./PIANO_COMPLETAMENTO_LABB.md) contiene i requisiti e la checklist completa.

Architettura di arrivo:

```text
GUI → client Java → rete → server Java → servizi applicativi → repository JDBC → PostgreSQL
         tua parte             tua parte       parte del compagno
```

Il confine da concordare è fra server e servizi applicativi. I servizi non devono dipendere da Swing o dai socket: ricevono dati Java e restituiscono risultati Java. Il server converte questi risultati in risposte di rete.

## 1. Prima attività: decidere insieme il contratto

Non serve aspettare il database per questo passaggio. Fate un inventario di tutte le operazioni, poi definite in dettaglio prima login/registrazione e ricerca/dettagli.

- [ ] Fissare le operazioni e il ruolo che può richiederle.
- [ ] Definire parametri, risultati e dati condivisi: ID di utenti/ristoranti/recensioni, profilo utente, ristorante, recensione e filtri di ricerca.
- [ ] Definire cosa accade in caso di input errato, login fallito, accesso negato, dato assente, conflitto ed errore del database.
- [ ] Concordare prezzo medio in euro, valori mancanti, media delle recensioni, luogo obbligatorio e anonimato per guest, conservando il comportamento corretto della versione CSV.
- [ ] Concordare come i servizi ricevono l'identità autenticata: il server la ricava dalla sessione, senza fidarsi di un ID autore/gestore scelto liberamente dal client.
- [ ] Preparare pochi dati di prova condivisi: due clienti, due gestori, alcuni ristoranti, recensioni e collegamenti di proprietà con risultati attesi noti.

**Consegna comune:** interfacce Java dei servizi e modelli/DTO condivisi, inizialmente almeno per autenticazione e consultazione. Descrivere anche i risultati attesi dei casi di errore.

Esempio: entrambi concordate cosa riceve e restituisce una ricerca. Tu realizzi un servizio fittizio che restituisce tre ristoranti di prova; il compagno realizza il servizio JDBC con lo stesso contratto. Il server deve poter cambiare implementazione del servizio senza riscrivere il protocollo o la GUI.

## 2. Sequenza di lavoro coordinata

I passaggi indicano un ordine di integrazione, non giornate obbligatorie. Chi completa prima una consegna può iniziare il proprio lavoro della fase successiva, rispettando le dipendenze.

| Passo | Tu | Il compagno | Cosa vi sblocca |
| --- | --- | --- | --- |
| 0 — Contratto | Definisci con lui richieste, risposte, identità di sessione e dati condivisi. | Definisce con te operazioni dei servizi e regole dei dati. | Avete lo stesso punto di collegamento; potete partire in parallelo. |
| 1 — Fondazioni, in parallelo | Crei server e client minimi: connessione, messaggi, risposta di prova, gestione disconnessione. | Verifica il lavoro DB già esistente; prepara ER, schema relazionale, SQL e dati iniziali ricreabili. | Tu puoi provare la rete senza DB; lui può provare il DB senza rete. |
| 2 — Autenticazione, in parallelo | Implementi login fittizio, sessione distinta per client, logout e prime richieste contemporanee. | Completa connessione JDBC e servizi reali di registrazione/login, con ruoli, unicità username e password protette. | Lui ti consegna il primo servizio reale utilizzabile dal server. |
| 3 — Primo collegamento reale | Colleghi il servizio utenti al server e login/registrazione della GUI al client remoto. Completi thread pool e gestione errori. | Prepara ricerca con tutti i filtri, dettagli, lettura recensioni pubbliche, media/conteggio e dati iniziali di proprietà. | Avete autenticazione reale; nel frattempo è pronta la consultazione JDBC. |
| 4 — Consultazione reale | Colleghi ricerca, elenco iniziale e dettagli alla GUI attraverso il server; gestisci caricamento e I/O fuori dal thread grafico. | Realizza preferiti e CRUD delle recensioni, comprese proprietà dell'autore, vincoli e transazioni necessarie. | Primo traguardo: login e ricerca funzionano su due client collegati allo stesso DB. |
| 5 — Funzioni del cliente | Colleghi preferiti e inserimento/modifica/eliminazione delle recensioni; verifichi che l'altro client veda i cambiamenti alla lettura successiva. | Realizza inserimento ristorante e collegamento al gestore, elenco propri locali, riepiloghi e risposte alle recensioni. | Le azioni del cliente sono complete; lui ti consegna le azioni del gestore. |
| 6 — Funzioni del gestore | Colleghi locali del gestore, statistiche e risposte; completi permessi, timeout, chiusura risorse e arresto del server. | Verifica i conflitti di scrittura concorrenti, rollback, gestione degli errori SQL e correttezza dell'importazione. | Tutte le funzioni passano da client a server a DB; potete chiudere l'uso dei CSV durante l'esecuzione. |
| 7 — Collaudo e consegna, insieme | Guidi prove di rete, sessioni separate, reattività della GUI e dimostrazione su due PC. Completi UML di architettura e interazioni. | Guida prove dei dati, concorrenza SQL e installazione DB da zero; completa ER, schema relazionale e documentazione query. | Build riproducibile, due JAR eseguibili, manuali aggiornati e dimostrazione completa. |

**Non aspettare tutte le query:** integra il servizio utenti appena è pronto, poi ricerca, poi ogni gruppo di scritture. Allo stesso modo, il compagno può continuare sui servizi successivi mentre tu colleghi quelli già consegnati.

## 3. Cosa devi realizzare tu, nell'ordine

- [ ] Dopo il contratto, definire protocollo, formato dei messaggi e delimitazione/framing. TCP e JSON sono una proposta tecnica, non un vincolo delle specifiche.
- [ ] Realizzare un collegamento client/server minimo e un servizio fittizio di consultazione.
- [ ] Servire più client tramite un executor con capacità limitata; gestire connessioni, timeout, saturazione e rilascio delle risorse.
- [ ] Associare a ogni connessione/sessione il proprio utente; gestire login, logout e disconnessione senza usare un utente corrente globale sul server.
- [ ] Smistare richieste ai servizi fittizi o reali attraverso lo stesso contratto.
- [ ] Verificare autenticazione e ruolo prima delle operazioni protette; trasmettere al servizio l'identità affidabile della sessione.
- [ ] Integrare utenti JDBC e poi ricerca/dettagli, seguendo i passi 3 e 4.
- [ ] Collegare le scritture cliente e gestore quando il compagno le consegna.
- [ ] Eseguire la comunicazione remota fuori dall'Event Dispatch Thread di Swing, aggiornando i componenti sul thread grafico.
- [ ] Configurare il client con host/porta del server. Nell'avvio reale del server raccogliere host e credenziali DB; la verifica JDBC effettiva usa il componente del compagno quando disponibile. Le credenziali DB non devono arrivare ai client.
- [ ] Documentare protocollo, sessioni e concorrenza, con UML statico e sequenze significative; provare guasti e più client anche prima che tutto il DB sia pronto.

**Puoi iniziare ora:** contratto, trasporto, dispatcher, thread, sessioni e GUI contro servizi fittizi. Il collegamento JDBC reale dipende dalla consegna del compagno; il lavoro sulla rete non deve dipenderne.

## 4. Cosa deve realizzare il compagno, nell'ordine

- [ ] Inventariare schema, dati e codice JDBC già presenti, recuperando eventuale lavoro non ancora nel repository.
- [ ] Documentare requisiti DB, ER iniziale, ER ristrutturato e schema relazionale, coordinandoli con i dati concordati.
- [ ] Preparare script ripetibili per DB/tabelle/vincoli, ruoli e dati iniziali; importare il dataset CSV e spiegare prezzi mancanti e altre limitazioni.
- [ ] Definire ID persistenti. Se si conservano i dati della versione CSV, mappare i vecchi riferimenti per mantenere coerenti preferiti, recensioni e proprietà.
- [ ] Completare accesso JDBC, query parametrizzate e rilascio delle risorse; evitare una singola connessione condivisa fra thread concorrenti.
- [ ] Consegnare registrazione e login, con profilo e ruolo senza restituire password/hash.
- [ ] Consegnare ricerca combinata, dettagli, recensioni pubbliche e statistiche, con un insieme di dati riproducibile per provarli.
- [ ] Consegnare preferiti e gestione recensioni, verificando che modifica/eliminazione appartengano all'autore autenticato.
- [ ] Consegnare creazione ristoranti con proprietario, elenchi e riepiloghi dei gestori, risposta singola alla recensione del proprio locale.
- [ ] Integrare vincoli e transazioni man mano che implementa le scritture, poi verificarne la correttezza sotto richieste simultanee. Non rimandare l'integrità dei dati a fine progetto.
- [ ] Documentare script, query e motivazioni delle scelte; verificare installazione e import su un database nuovo.

La sua consegna non deve essere soltanto una lista di query SQL: deve includere metodi Java di servizio/repository che il server possa chiamare. Così la tua parte non deve contenere SQL.

## 5. Regola per ogni consegna fra voi

Un servizio è pronto da integrare quando il compagno consegna:

1. Implementazione Java coerente con interfacce e modelli concordati.
2. Script/dati di prova e istruzioni necessarie.
3. Esempio verificato di successo e dei principali errori, con risultati attesi.
4. Vincoli e transazioni pertinenti, senza una connessione JDBC globale condivisa.

Tu lo colleghi al server, esegui il percorso da client e GUI, e verificate insieme l'esito. Se manca un pezzo, continui a usare il servizio fittizio dichiarando che quella funzione non è ancora integrata.

Eventuali cambi a contratti, ID, modelli e configurazione Maven vanno coordinati prima del merge. Una differenza di nomi o tipi risolta in anticipo evita modifiche contemporanee incompatibili.

## 6. Confine fra le due responsabilità concorrenti

Esempio: due client rispondono contemporaneamente alla stessa recensione.

- **Tu:** il server riceve ed elabora entrambe le richieste, mantiene separate le sessioni e verifica che chi richiede l'azione sia un gestore.
- **Compagno:** il servizio verifica la proprietà del locale e usa un'operazione atomica o un vincolo appropriato per accettare una sola risposta.
- **Tu:** il server comunica al secondo client il conflitto, senza mostrare un falso successo né arrestarsi.
- **Insieme:** verificate che nel DB rimanga una sola risposta, anche dopo un riavvio.

Un lock Java non sostituisce i vincoli del database; i vincoli SQL non gestiscono da soli connessioni, sessioni o thread del server.

## 7. Organizzazione Git, documentazione e prova finale

- Tu lavori soprattutto nei componenti client/server e nei collegamenti della GUI; lui negli script DB, repository JDBC e servizi applicativi. I componenti condivisi hanno un contratto unico.
- Usate commit piccoli e branch di lavoro separati, integrando un servizio alla volta. Non pubblicate password o configurazioni personali.
- Durante lo sviluppo potete avere DB locali indipendenti, ricreati dagli stessi script. GitHub conserva sorgenti e procedure di ricostruzione, non sincronizza le righe dei DB locali.
- Ogni nuova query può essere provata dal compagno senza attendere la tua GUI; ogni nuovo comportamento di rete può essere provato da te senza attendere una nuova query.
- Scrivete la documentazione durante il lavoro: tu architettura/protocollo/UML/concorrenza; lui progettazione DB/ER/SQL/transazioni. Entrambi curate JavaDoc e aggiornate il manuale utente con le funzioni integrate.
- Gestite insieme Maven, dipendenze, due JAR distinti, setup DB, JavaDoc generata, istruzioni e controllo finale della consegna. L'assemblaggio dei due JAR può iniziare appena esistono i due entry point.

Per il collaudo finale: PC 1 con PostgreSQL, server Java e un client; PC 2 con un secondo client. Entrambi i client usano lo stesso server e quindi lo stesso database. Il secondo client conosce indirizzo e porta del server Java; non occorre esporre PostgreSQL ai client.

Checklist della dimostrazione:

- [ ] Accesso guest, ricerca e recensioni anonime.
- [ ] Login simultaneo di due utenti con identità separate.
- [ ] Scrittura da un client visibile all'altro alla lettura successiva.
- [ ] Recensioni, preferiti, statistiche e funzioni del gestore corrette e persistenti.
- [ ] Conflitti concorrenti gestiti: username, preferiti e risposta singola.
- [ ] Disconnessione di un client senza interrompere l'altro.
- [ ] Installazione DB e avvio dei due JAR da clone pulito seguendo le istruzioni.

**Primo obiettivo comune:** due client collegati allo stesso server, con login e ricerca reali su PostgreSQL. Prima di quel traguardo, potete già dimostrare trasporto e sessioni con dati fittizi.
