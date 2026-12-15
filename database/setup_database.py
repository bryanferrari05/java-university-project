"""Creazione PostgreSQL e migrazione CSV. Solo libreria standard Python e client psql."""
import argparse
import csv
from decimal import Decimal, InvalidOperation
import getpass
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent
DEFAULT_DATA = HERE.parent / "data"


def read_csv(path):
    with path.open(encoding="utf-8-sig", newline="") as stream:
        rows = list(csv.reader(stream, strict=True))
    if not rows:
        raise ValueError(f"{path.name}: manca l'intestazione")
    return rows[1:]


def number(text, label, low=None, high=None):
    try:
        value = Decimal(text.strip().replace(",", "."))
    except InvalidOperation:
        raise ValueError(f"{label}: numero non valido") from None
    if not value.is_finite() or (low is not None and value < low) or (high is not None and value > high):
        raise ValueError(f"{label}: numero fuori intervallo")
    return value


def price(raw, explicit):
    explicit = explicit.strip()
    text = explicit if explicit else re.sub(r"\s*(EUR|€)$", "", raw.strip(), flags=re.I).strip()
    if not explicit and not re.fullmatch(r"\d+(?:[.,]\d{1,2})?", text):
        return None
    value = number(text, "Prezzo medio", 0, Decimal("99999999.99"))
    if value.as_tuple().exponent < -2:
        raise ValueError("Prezzo medio: al massimo due decimali")
    return value


def prepare(data, full=False, skip_orphans=False):
    """Preserva come ID i numeri di record originali, senza riordinare i CSV."""
    tables = {name: [] for name in ("ristoranti", "utenti", "gestione_ristoranti", "recensioni", "preferiti")}
    issues = []
    owners = {}
    for row_id, c in enumerate(read_csv(data / "ristoranti.csv"), 1):
        if len(c) < 14 or not c[0].strip() or not c[2].strip():
            raise ValueError(f"ristoranti.csv record {row_id}: campi obbligatori mancanti")
        location = c[2].strip()
        city, sep, country = location.rpartition(",")
        if not sep:
            city, country = location, ""
        if len(c) > 15 and c[15].strip():
            country = c[15].strip()
        facilities = (c[12] + " " + c[13]).lower()
        lat = number(c[6], f"Ristorante {row_id}: latitudine", -90, 90) if c[6].strip() else None
        lon = number(c[5], f"Ristorante {row_id}: longitudine", -180, 180) if c[5].strip() else None
        tables["ristoranti"].append((row_id, c[0], country.strip() or None, city.strip(), c[1], lat, lon,
            c[3], price(c[3], c[16] if len(c) > 16 else ""), c[4],
            any(x in facilities for x in ("delivery", "takeaway", "take away")),
            any(x in facilities for x in ("reservation", "book", "prenot")),
            c[7], c[8], c[9], c[10], c[11], c[12], c[13]))
        if len(c) > 14 and c[14].strip() not in ("", "0"):
            owners[row_id] = int(c[14].strip())
    if not full:
        return tables, issues

    users = {}
    by_name = {}
    favorites = []
    for user_id, c in enumerate(read_csv(data / "utenti.csv"), 1):
        if len(c) < 6 or not all(c[i].strip() for i in (0, 1, 2, 3, 4)):
            raise ValueError(f"utenti.csv record {user_id}: campi obbligatori mancanti")
        role = c[4].strip().lower()
        if role not in ("cliente", "ristoratore"):
            raise ValueError(f"utenti.csv record {user_id}: ruolo non valido")
        if not re.fullmatch(r"[0-9a-fA-F]{64}", c[3]):
            raise ValueError(f"utenti.csv record {user_id}: atteso hash SHA-256 esistente, non password in chiaro")
        key = c[2].strip().casefold()
        if key in by_name:
            raise ValueError(f"utenti.csv record {user_id}: username duplicato")
        users[user_id] = role
        by_name[key] = user_id
        # I ruoli sono caricati dal seed; la query non dipende dai loro ID numerici.
        tables["utenti"].append((user_id, c[0], c[1], c[2].strip(), c[3], c[5], Role(role)))
        if len(c) > 6 and c[6].strip():
            favorites.extend((user_id, int(x)) for x in c[6].split("-") if x.strip())

    restaurant_ids = {row[0] for row in tables["ristoranti"]}
    for restaurant_id, owner in owners.items():
        if users.get(owner) != "ristoratore":
            issues.append(f"gestione_ristoranti: ristorante {restaurant_id}, gestore CSV {owner} assente o non ristoratore")
        else:
            tables["gestione_ristoranti"].append((restaurant_id, owner))
    for user_id, restaurant_id in sorted(set(favorites)):
        if restaurant_id not in restaurant_ids:
            issues.append(f"preferiti: utente CSV {user_id}, ristorante {restaurant_id} assente")
        else:
            tables["preferiti"].append((user_id, restaurant_id))

    for review_id, c in enumerate(read_csv(data / "recensioni.csv"), 1):
        if len(c) < 6:
            raise ValueError(f"recensioni.csv record {review_id}: campi mancanti")
        restaurant_id = int(c[0])
        author = by_name.get(c[3].strip().casefold())
        stars = int(c[4])
        if not 1 <= stars <= 5 or not c[5].strip():
            raise ValueError(f"recensioni.csv record {review_id}: voto o testo non valido")
        if author is None or restaurant_id not in restaurant_ids:
            issues.append(f"recensioni: record CSV {review_id}, autore o ristorante assente")
            continue
        response = (c[6] or None) if len(c) > 6 else None
        tables["recensioni"].append((review_id, author, restaurant_id, stars, c[5], response))
    if issues and not skip_orphans:
        raise ValueError("Popolamento completo bloccato: riferimenti incoerenti.\n" + "\n".join(issues)
                         + "\nRipristinare i dati mancanti oppure scegliere esplicitamente --skip-orphans.")
    return tables, issues


class Role(str):
    """Solo valori di ruolo validati: risoluzione SQL dell'identificatore del seed."""


def literal(value):
    if value is None:
        return "NULL"
    if isinstance(value, Role):
        return "(SELECT id_ruolo FROM ruoli WHERE nome_ruolo = " + literal(str(value)) + ")"
    if isinstance(value, bool):
        return "TRUE" if value else "FALSE"
    if isinstance(value, (int, Decimal)):
        return str(value)
    if "\0" in value:
        raise ValueError("Il testo contiene un carattere NUL non ammesso da PostgreSQL")
    # E-string: preserva backslash e ritorni a capo anche in uno script eseguito da psql.
    return "E'" + value.replace("\\", "\\\\").replace("'", "''").replace("\r", "\\r").replace("\n", "\\n") + "'"


COLUMNS = {
    "ristoranti": "id_ristorante,nome,nazione,citta,indirizzo,latitudine,longitudine,fascia_prezzo,prezzo_medio,tipo_cucina,delivery,prenotazione,telefono,url,sito_web,riconoscimento,green_star,servizi,descrizione",
    "utenti": "id_utente,nome,cognome,username,password_hash,residenza,id_ruolo",
    "gestione_ristoranti": "id_ristorante,id_gestore",
    "recensioni": "id_recensione,id_utente,id_ristorante,stelle,testo,risposta_ristoratore",
    "preferiti": "id_utente,id_ristorante",
}


def write_sql(path, tables):
    schema = (HERE / "schema.sql").read_text(encoding="utf-8")
    if not schema.rstrip().endswith("COMMIT;"):
        raise ValueError("Schema senza COMMIT finale: impossibile comporre la transazione")
    with path.open("w", encoding="utf-8", newline="\n") as out:
        out.write("\\set ON_ERROR_STOP on\nSET client_encoding TO 'UTF8';\n")
        out.write(schema.rstrip()[:-len("COMMIT;")] + "\n")
        out.write((HERE / "dati_iniziali.sql").read_text(encoding="utf-8") + "\n")
        for table in ("utenti", "ristoranti", "gestione_ristoranti", "recensioni", "preferiti"):
            rows = tables[table]
            for start in range(0, len(rows), 200):
                override = " OVERRIDING SYSTEM VALUE" if table in ("utenti", "ristoranti", "recensioni") else ""
                out.write(f"INSERT INTO {table} ({COLUMNS[table]}){override} VALUES\n")
                out.write(",\n".join("(" + ",".join(map(literal, row)) + ")" for row in rows[start:start + 200]) + ";\n")
        for table, column in (("utenti", "id_utente"), ("ristoranti", "id_ristorante"), ("recensioni", "id_recensione")):
            out.write(f"SELECT setval(pg_get_serial_sequence('{table}', '{column}'), "
                      f"GREATEST(COALESCE(MAX({column}), 0), 1), MAX({column}) IS NOT NULL) FROM {table};\n")
        out.write("COMMIT;\n")


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("check", "sql", "create", "init"))
    parser.add_argument("--data-dir", type=Path, default=DEFAULT_DATA)
    parser.add_argument("--full", action="store_true", help="Importa anche utenti, proprietari, recensioni e preferiti")
    parser.add_argument("--skip-orphans", action="store_true", help="Esclude e segnala i soli riferimenti irrecuperabili")
    parser.add_argument("--output", type=Path, help="File SQL generato, necessario con sql")
    parser.add_argument("--psql", default="psql", help="Comando o percorso completo di psql")
    parser.add_argument("--host", default="localhost")
    parser.add_argument("--port", type=int, default=5432)
    parser.add_argument("--username", default="postgres")
    parser.add_argument("--database", default="dbTK")
    args = parser.parse_args(argv)
    try:
        if args.skip_orphans and not args.full:
            raise ValueError("--skip-orphans richiede --full")
        if not re.fullmatch(r"[A-Za-z_][A-Za-z0-9_]{0,62}", args.database):
            raise ValueError("Nome database: usare al massimo 63 lettere ASCII, cifre o underscore")
        tables, issues = prepare(args.data_dir, args.full, args.skip_orphans)
        for name, rows in tables.items():
            print(f"{name}: {len(rows)}")
        for issue in issues:
            print("ESCLUSO: " + issue)
        if args.action == "check":
            return 0
        if args.action == "sql":
            if args.output is None:
                raise ValueError("Specificare --output per generare il file SQL")
            # Non sovrascrivere accidentalmente dati sorgente, script o un export precedente.
            if args.output.exists():
                raise ValueError("Il file di output esiste gia: scegliere un nuovo percorso")
            args.output.parent.mkdir(parents=True, exist_ok=True)
            write_sql(args.output, tables)
            print("SQL generato: " + str(args.output))
            return 0
        psql = shutil.which(args.psql)
        if psql is None:
            raise ValueError("psql non trovato: installare PostgreSQL o specificare --psql con il percorso completo")
        env = os.environ.copy()
        env["PGCLIENTENCODING"] = "UTF8"
        # PGPASSWORD/pgpass possono essere gia configurati; altrimenti chiedi senza eco.
        if "PGPASSWORD" not in env and not os.environ.get("PGPASSFILE"):
            env["PGPASSWORD"] = getpass.getpass("Password PostgreSQL (vuota se non richiesta): ")
        base = [psql, "-X", "-w", "--host", args.host, "--port", str(args.port),
                "--username", args.username, "--set", "ON_ERROR_STOP=1", "--set", "VERBOSITY=terse", "--quiet"]
        with tempfile.TemporaryDirectory(prefix="theknife-import-") as temp:
            path = Path(temp) / "import.sql"
            write_sql(path, tables)
            if args.action == "create":
                subprocess.run(base + ["--dbname", "postgres", "--set", "nome_db=" + args.database,
                                      "--file", str(HERE / "crea_database.sql")], env=env, check=True)
            subprocess.run(base + ["--dbname", args.database, "--file", str(path)], env=env, check=True)
        print("Database inizializzato: " + args.database)
        return 0
    except (ValueError, OSError, csv.Error, subprocess.CalledProcessError) as error:
        print("ERRORE: " + str(error), file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
