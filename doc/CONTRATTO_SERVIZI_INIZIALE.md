# Primo passo: contratto di login e ricerca

Stato: proposta iniziale implementata come tipi e interfacce Java, da condividere con il compagno prima di sviluppare le rispettive implementazioni. Non introduce ancora un server, non collega JDBC alla GUI e non cambia i CSV.

Scelta successiva dell'utente: iniziare il [collegamento TCP diretto](./COLLEGAMENTO_TCP.md) con PING/PONG, senza implementazioni fittizie di login o ricerca. Le interfacce qui descritte restano il punto di integrazione dei servizi JDBC; il percorso con dati fittizi sotto e un'alternativa facoltativa.

## A cosa serve

Un'interfaccia Java descrive i metodi che un componente deve offrire, senza scegliere come realizza il lavoro. Tu puoi chiamare quei metodi dal server; il compagno puo implementarli con query JDBC. Per iniziare tu puoi usare implementazioni fittizie degli stessi metodi.

```text
                         → implementazione fittizia, per le tue prove
server → interfaccia Java
                         → implementazione JDBC del compagno
```

Questa e una chiamata Java interna al server futuro. Non e ancora il protocollo di rete e non impone JSON, serializzazione Java o una particolare organizzazione delle tabelle.

## File preparati

| File | Responsabilita |
| --- | --- |
| [ServizioAutenticazione](../src/theknife/service/api/ServizioAutenticazione.java) | Metodo `login(username, password)`. Restituisce un profilo oppure un errore applicativo. |
| [ProfiloUtente](../src/theknife/common/dto/ProfiloUtente.java) | ID, username, nome, cognome, ruolo e domicilio. Nessuna password o hash. Il guest non ha un profilo autenticato. |
| [ServizioRicerca](../src/theknife/service/api/ServizioRicerca.java) | Metodo `cerca(filtri)`, utilizzabile anche dal guest. |
| [FiltriRicerca](../src/theknife/common/dto/FiltriRicerca.java) | Luogo, nome, cucina, prezzi minimo/massimo, servizi e media minima. |
| [RistoranteSintesi](../src/theknife/common/dto/RistoranteSintesi.java) | Dati per l'elenco dei risultati, con ID, prezzo noto o assente, media e conteggio. |
| [ErroreServizio](../src/theknife/service/api/ErroreServizio.java) | Categorie di errore condivise, senza esporre `SQLException` al chiamante. |

I record sono semplici contenitori immutabili di dati, detti DTO. Le validazioni operative appartengono alle implementazioni dei servizi: creare un DTO non certifica che i dati siano validi. I tipi attuali della GUI restano disponibili e invariati.

## Regole da rispettare nelle implementazioni

- Il login riuscito restituisce sempre un profilo con ID positivo. Username sconosciuto e password sbagliata danno entrambi `CREDENZIALI_NON_VALIDE`; dati mancanti danno `DATI_NON_VALIDI`.
- Il servizio di login verifica le credenziali. Il tuo server conservera il profilo nella sessione della connessione e gestira logout/disconnessione, senza un utente globale condiviso fra client.
- La ricerca richiede un luogo non vuoto. Prima semantica proposta: confronto senza distinzione di maiuscole/minuscole sulla localita, coerente con la consultazione attuale; non introduce calcolo di distanze.
- Nome e cucina sono filtri testuali facoltativi. I filtri attivi si combinano in AND. Un flag servizi `false` significa qualsiasi disponibilita, non obbligo di assenza del servizio.
- Prezzi in euro, limiti inclusivi non negativi con al massimo due decimali. Minimo e massimo sono indipendentemente facoltativi; quando presenti entrambi, il minimo non supera il massimo.
- Media minima facoltativa, finita e compresa tra 1 e 5. Si confrontano i voti degli utenti, senza arrotondare prima del confronto e senza usare i riconoscimenti Michelin.
- Nessun risultato e una lista vuota; non e un errore. Un guasto dell'archivio e un errore di servizio, non una lista vuota.
- I servizi non usano finestre Swing o socket. Se condivisi dal server fra piu client, devono tollerare chiamate concorrenti; JDBC non deve usare una sola connessione globale condivisa.
- I messaggi di errore diretti ai client non contengono credenziali, query o stack trace. Il server futuro tradurra gli errori applicativi nel protocollo di rete.

## Ordine dei prossimi passi

1. **Insieme:** rivedere queste firme e regole, confermandole o adattandole prima di sviluppare in parallelo.
2. **Tu:** implementare login e ricerca fittizi in memoria, con pochi dati dichiaratamente di prova e risultati verificabili, senza leggere CSV ne collegare PostgreSQL.
3. **Tu:** creare il primo collegamento client/server, inizialmente con una richiesta di prova e poi login/ricerca contro questi servizi.
4. **Compagno:** adattare il servizio utenti JDBC gia presente al contratto e sviluppare la ricerca JDBC; consegnare prove di successo e dei principali errori.
5. **Tu:** sostituire i servizi fittizi con quelli JDBC al momento della composizione del server, mantenendo le stesse interfacce.

Registrazione, dettagli completi, recensioni, preferiti, funzioni gestore e protocollo di rete verranno aggiunti per passi. Il sistema esistente continua a funzionare come prima finche non vengono collegati i nuovi componenti.
