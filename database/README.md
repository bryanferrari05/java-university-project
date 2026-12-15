# Creazione e popolamento PostgreSQL

La procedura crea il database `dbTK`, applica lo [schema](./schema.sql), inserisce i [ruoli iniziali](./dati_iniziali.sql) e importa i dati dai CSV. L'applicazione Java continua per ora a utilizzare i CSV: questa procedura prepara il database, senza collegarlo alla GUI.

## Prerequisiti

- PostgreSQL avviato e client `psql` installato; per creare il database serve un utente PostgreSQL con privilegio `CREATEDB` o superutente.
- Python 3.10 o successivo. Lo script usa solo la libreria standard: non richiede pacchetti Python aggiuntivi.
- Credenziali PostgreSQL proprie. Gli utenti applicativi presenti nei CSV sono distinti dall'utente amministrativo PostgreSQL.

La procedura non installa PostgreSQL, non elimina database e non sostituisce un database esistente. Il nome `dbTK` mantiene le maiuscole, coerentemente con la connessione JDBC attuale. Crearlo a mano senza virgolette produrrebbe invece un nome in minuscolo.

## 1. Controllare i CSV senza accedere a PostgreSQL

Dalla radice del repository:

```text
python database/setup_database.py check
```

Il percorso dei dati e degli script viene risolto rispetto al progetto, non alla directory da cui si esegue il comando. Per un dataset diverso usare `--data-dir PERCORSO`.

La modalita predefinita importa tutti i ristoranti e i ruoli iniziali. Non importa utenti, recensioni, preferiti o proprietari; non richiede i relativi CSV.

## 2. Creare il database e importare tutti i ristoranti

```text
python database/setup_database.py create --host localhost --port 5432 --username postgres
```

La password viene chiesta senza mostrarla e non viene salvata nel codice. E possibile usare anche `PGPASSWORD` o un `PGPASSFILE` configurato esternamente. Non passare la password nella riga di comando e non versionarla.

Se `psql` non e nel PATH, specificare il percorso, ad esempio su Windows:

```text
python database/setup_database.py create --psql "C:/Program Files/PostgreSQL/17/bin/psql.exe" --username postgres
```

Il percorso e un esempio: usare la versione e la cartella effettivamente installate. Con `--database ALTRO_NOME` si puo scegliere un database distinto; la connessione Java attuale usa comunque `dbTK`.

Se `dbTK` esiste gia, il comando si ferma senza toccarlo. Per inizializzare un database gia creato ma ancora privo delle tabelle del progetto:

```text
python database/setup_database.py init --username postgres
```

Se le tabelle esistono gia, l'inizializzazione fallisce e la transazione viene annullata: non e una procedura di aggiornamento di un DB popolato. Per ripetere una prova usare un altro database nuovo, senza cancellare quello di sviluppo.

## 3. Popolamento completo e riferimenti mancanti

Prima controllare:

```text
python database/setup_database.py check --full
```

Con CSV coerenti, creare e popolare tutto con:

```text
python database/setup_database.py create --username postgres --full
```

`--full` comprende utenti, associazioni dei gestori, recensioni, risposte e preferiti. Gli hash delle password gia presenti sono conservati per compatibilita con il login esistente; lo script rifiuta password in chiaro e non inventa utenti mancanti.

**Limite del dataset attuale:** sono presenti solo 2 utenti, mentre vari locali e recensioni fanno riferimento a utenti non piu presenti. Il popolamento completo rigoroso viene quindi bloccato prima di creare il database. Per ottenere una copia completa fedele occorre recuperare quei record e ristabilire i riferimenti CSV originali; aggiungere nomi fittizi non risolve la corrispondenza delle identita.

Se si accetta esplicitamente di importare solo i dati recuperabili:

```text
python database/setup_database.py check --full --skip-orphans
python database/setup_database.py create --username postgres --full --skip-orphans
```

Questa opzione stampa ogni esclusione. Non elimina ristoranti a causa di un gestore mancante: esclude la sola associazione di proprieta; una recensione con autore o locale assente viene esclusa. Non ignora voti, coordinate, hash o altri dati malformati.

Esito verificato sui CSV del repository durante lo sviluppo:

| Tabella | Righe importabili con `--full --skip-orphans` |
| --- | ---: |
| ruoli | 2 |
| ristoranti | 17.744 |
| utenti | 2 |
| gestione_ristoranti | 1 |
| recensioni | 8 |
| preferiti | 0 |

Sono segnalate 6 associazioni di proprieta e 10 recensioni non recuperabili dai soli CSV attuali. Le risposte delle recensioni recuperabili vengono conservate. I conteggi possono cambiare se si aggiornano i CSV.

## 4. Generare SQL per esecuzione manuale

Si puo generare uno script completo senza PostgreSQL installato:

```text
python database/setup_database.py sql --output database/generated/import.sql
```

Aggiungere `--full` ed eventualmente `--skip-orphans` per scegliere il popolamento. Il file generato comprende schema, seed, dati, riallineamento delle sequenze e un'unica transazione; si esegue su un database nuovo. Il file non viene sovrascritto se esiste gia.

Esecuzione manuale con il client PostgreSQL:

```text
psql -X -h localhost -U postgres -d postgres -v ON_ERROR_STOP=1 -f database/crea_database.sql
psql -X -h localhost -U postgres -d dbTK -v ON_ERROR_STOP=1 -f database/generated/import.sql
psql -X -h localhost -U postgres -d dbTK -v ON_ERROR_STOP=1 -f database/verifica.sql
```

La [creazione del database](./crea_database.sql) viene eseguita separatamente dalla transazione di schema/dati, come richiesto da PostgreSQL. Se l'importazione fallisce, schema e dati vengono annullati; un database appena creato puo rimanere vuoto e va corretto e inizializzato con `init`.

Gli export generati possono contenere dati personali e hash: la cartella `generated` e esclusa da Git. Gli SQL versionati e i CSV sorgente bastano per rigenerare l'importazione; non pubblicare copie personali del database.

## Mapping e compatibilita

- Gli ID di utenti e ristoranti preservano i numeri dei record CSV. Gli ID delle recensioni sono assegnati secondo i record originali, mantenendo eventuali buchi delle recensioni escluse. Le sequenze vengono riallineate per i nuovi inserimenti.
- La localita originale viene separata sull'ultima virgola in citta e nazione; una colonna `Country` esplicita, se presente nel formato esteso, ha precedenza per la nazione. Non viene eseguita geocodifica esterna.
- Il formato originale a 14 colonne e quello esteso con `RistoratoreRow`, `Country`, `AveragePriceEUR` sono supportati, incluse righe a larghezza diversa nel medesimo file.
- `fascia_prezzo` conserva il dato originale. `prezzo_medio` resta NULL per fasce simboliche o valute diverse dall'euro; un importo numerico esplicito in euro viene importato senza approssimazioni. Le coordinate mancanti restano NULL.
- Delivery e prenotazione sono ricavati con gli stessi criteri testuali della versione CSV, da servizi e descrizione; la qualita del dato originale resta un limite documentato.
- Si conserva lo schema esistente con tabella `ristoranti` per compatibilita con le query JDBC gia presenti. L'allineamento definitivo della denominazione alla specifica `RistorantiTheKnife` andra coordinato con query e progettazione ER.

## Test

```text
python -m unittest discover -s tests -p test_database_setup.py -v
```

Le prove automatiche senza DB verificano mapping, formati, validazione e gestione degli orfani. La prova d'integrazione opzionale richiede `psycopg[binary]` e `THEKNIFE_TEST_ADMIN_DSN` verso un'istanza di test: crea un database con nome casuale, verifica schema/import, rollback, sequenze e dataset reale, quindi elimina soltanto quel database di test.

Durante lo sviluppo la prova completa e stata eseguita su PostgreSQL 17.6 temporaneo, raggiungibile solo su localhost, poi arrestato. Non e stato installato un servizio permanente ne creato un database di sviluppo nel sistema dell'utente.

Riferimenti tecnici: [CREATE DATABASE](https://www.postgresql.org/docs/17/sql-createdatabase.html) e [psql](https://www.postgresql.org/docs/17/app-psql.html).
