# Correzioni funzionali con persistenza CSV

Questa versione corregge le discrepanze funzionali individuate rispetto alle specifiche TheKnife, mantenendo i CSV. La migrazione a DBMS e l'architettura distribuita rimangono attività successive.

## Comportamento aggiornato

- La ricerca per stelle usa la media dei voti delle recensioni degli utenti. I riconoscimenti Michelin restano informazioni separate del locale. Un ristorante senza recensioni non soddisfa un filtro sulla media minima.
- La ricerca permette di specificare prezzo minimo e massimo in euro, entrambi facoltativi e inclusivi, con punto o virgola decimale. I limiti possono coincidere; il minimo non può superare il massimo.
- Un prezzo simbolico (`€€`, `$$`, ecc.) o un intervallo storico non viene convertito in un importo medio inventato. Il locale resta consultabile senza filtro prezzo e riporta il prezzo medio come non disponibile. Quando si richiede un filtro numerico, i locali privi di importo noto vengono esclusi.
- Il modulo nuovo ristorante richiede anche nazione, latitudine, longitudine e prezzo medio positivo in euro con al massimo due decimali. Verifica gli intervalli delle coordinate; il salvataggio è consentito a un ristoratore registrato.
- Ricerca e gestione dei locali usano lo stesso lettore CSV e gli stessi identificatori. Locali con nome e città uguali mantengono recensioni e preferiti distinti.
- Il riepilogo del gestore mostra media e numero di recensioni. Un cliente può modificare o eliminare la propria recensione anche dopo la risposta del gestore.
- Una risposta riguarda la recensione selezionata, anche se lo stesso autore ha più recensioni sul locale. Viene verificata la proprietà del ristorante e non è consentita una seconda risposta alla stessa recensione.
- Lettura/scrittura di ristoranti e recensioni gestiscono UTF-8, virgole, virgolette e campi su più righe. Le scritture sostituiscono il file dopo aver completato un temporaneo; le modifiche in memoria vengono applicate solo a salvataggio riuscito. Anche i preferiti ripristinano lo stato in memoria se il salvataggio fallisce.

## Compatibilità del file ristoranti

Il [lettore condiviso](../src/theknife/data/RistoranteCsv.java) accetta i vecchi record con 14 colonne e quelli con `RistoratoreRow` come quindicesima colonna. Al primo inserimento effettuato dalla nuova versione, l'intestazione viene estesa e il nuovo record viene scritto con queste colonne finali:

| Posizione (da 1) | Colonna | Significato |
| --- | --- | --- |
| 15 | `RistoratoreRow` | Riferimento al record del gestore nel file utenti, compatibile con il formato precedente. |
| 16 | `Country` | Nazione esplicita. Per i vecchi record, se assente, viene letta dall'ultima componente della località ove disponibile. |
| 17 | `AveragePriceEUR` | Prezzo medio dichiarato in euro, rappresentato con punto decimale. |

I vecchi record rimangono leggibili senza aggiungere valori artificiali. Un importo singolo già presente in `Price` viene riconosciuto quando è numerico, eventualmente seguito da `EUR` o `€`. Le fasce simboliche e le altre valute non sono importi in euro.

L'applicazione mantiene l'ordine dei record e non rinumera recensioni o preferiti. Gli ID sono ancora legati alla posizione dei record CSV: non riordinare o cancellare manualmente i record dei file utenti e ristoranti. Gli identificatori indipendenti dalla posizione saranno affrontati con la migrazione successiva. Le nuove letture conservano il riferimento originale anche quando incontrano un record incompleto.

I file di dati del repository non sono stati modificati durante sviluppo e test. L'estensione dell'intestazione avviene quando si salva effettivamente un nuovo ristorante con l'applicazione aggiornata.

## Verifica ripetibile

Occorrono Python 3 e JDK 21 o successivo disponibili nel `PATH`. Dalla radice del progetto:

```text
python tests/run_csv_tests.py
```

Il [runner](../tests/run_csv_tests.py) compila tutti i sorgenti e le [prove di regressione](../tests/theknife/CsvRegressionTest.java) in una cartella temporanea. Usa fixture separate per esercitare inserimenti, filtri, proprietà, risposte, modifica/eliminazione, errori di scrittura e riavvio della JVM. Verifica inoltre la lettura del dataset del progetto su una copia. I componenti Swing interessati sono verificati senza finestre, controllando azioni e riepiloghi; questo non sostituisce un collaudo grafico interattivo completo.

Il runner non usa PostgreSQL e non modifica il POM, gli script SQL o i JAR già presenti. Per usare le correzioni occorre eseguire i sorgenti ricompilati; i vecchi JAR contengono ancora la versione precedente.
