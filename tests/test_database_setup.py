"""python -m unittest discover -s tests -p test_database_setup.py -v"""
import csv
import importlib.util
import os
from pathlib import Path
import tempfile
import unittest
import uuid

ROOT = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location("database_setup", ROOT / "database/setup_database.py")
setup = importlib.util.module_from_spec(spec)
spec.loader.exec_module(setup)


class ImportTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory(prefix="theknife-db-unit-")
        self.addCleanup(self.temp.cleanup)
        self.data = Path(self.temp.name)
        self.restaurant = ["L'orto, Caffè \\ prova", "Via, 2", "Como, Italia", "€€", "Italiana", "9.1", "45.8",
                           "", "", "", "", "", "Delivery, Reservation", "Testo\n\\.\nFine", "2"]
        self.write("ristoranti.csv", [self.restaurant])
        self.write("utenti.csv", [["A", "B", "cliente", "a" * 64, "cliente", "Como", "1-1"],
                                 ["C", "D", "gestore", "b" * 64, "ristoratore", "Como", ""]])
        self.write("recensioni.csv", [["1", "R", "Como", "cliente", "4", "Bene, davvero!", "Grazie"]])

    def write(self, name, rows):
        with (self.data / name).open("w", encoding="utf-8", newline="") as stream:
            writer = csv.writer(stream)
            writer.writerow(["header"])
            writer.writerows(rows)

    def test_complete_links_and_unknown_prices(self):
        tables, issues = setup.prepare(self.data, full=True)
        self.assertFalse(issues)
        self.assertEqual(len(tables["utenti"]), 2)
        self.assertEqual(tables["gestione_ristoranti"], [(1, 2)])
        self.assertEqual(tables["preferiti"], [(1, 1)])
        self.assertEqual(tables["recensioni"][0][1:3], (1, 1))
        self.assertEqual(tables["ristoranti"][0][2:4], ("Italia", "Como"))
        self.assertIsNone(tables["ristoranti"][0][8])

    def test_restaurants_only_does_not_require_users(self):
        (self.data / "utenti.csv").unlink()
        (self.data / "recensioni.csv").unlink()
        tables, _ = setup.prepare(self.data)
        self.assertEqual(len(tables["ristoranti"]), 1)
        self.assertFalse(tables["gestione_ristoranti"])

    def test_orphans_block_complete_import(self):
        self.restaurant[14] = "999"
        self.write("ristoranti.csv", [self.restaurant])
        with self.assertRaisesRegex(ValueError, "bloccato"):
            setup.prepare(self.data, full=True)
        tables, issues = setup.prepare(self.data, full=True, skip_orphans=True)
        self.assertEqual(len(issues), 1)
        self.assertFalse(tables["gestione_ristoranti"])
        self.assertEqual(len(tables["recensioni"]), 1)

    def test_bad_coordinates_and_explicit_price_rejected(self):
        self.restaurant[6] = "NaN"
        self.write("ristoranti.csv", [self.restaurant])
        with self.assertRaises(ValueError):
            setup.prepare(self.data)
        self.restaurant[6] = "45"
        self.write("ristoranti.csv", [self.restaurant + ["Italia", "12.345"]])
        with self.assertRaises(ValueError):
            setup.prepare(self.data)

    def test_extended_columns_and_id_preservation(self):
        self.write("ristoranti.csv", [self.restaurant, self.restaurant[:14] + ["0", "Svizzera", "42,50"]])
        tables, _ = setup.prepare(self.data)
        self.assertEqual(tables["ristoranti"][1][0], 2)
        self.assertEqual(tables["ristoranti"][1][2], "Svizzera")
        self.assertEqual(str(tables["ristoranti"][1][8]), "42.50")

    @unittest.skipUnless(os.environ.get("THEKNIFE_TEST_ADMIN_DSN"), "PostgreSQL di test non configurato")
    def test_postgres_transaction_links_sequences_and_actual_dataset(self):
        import psycopg
        from psycopg import sql
        dsn = os.environ["THEKNIFE_TEST_ADMIN_DSN"]
        name = "theknife_test_" + uuid.uuid4().hex
        with psycopg.connect(dsn, autocommit=True) as admin:
            admin.execute(sql.SQL("CREATE DATABASE {} TEMPLATE template0 ENCODING 'UTF8'").format(sql.Identifier(name)))
            try:
                with psycopg.connect(dsn, dbname=name, autocommit=True) as conn:
                    def execute(tables):
                        path = self.data / "generated.sql"
                        setup.write_sql(path, tables)
                        content = path.read_text(encoding="utf-8").replace("\\set ON_ERROR_STOP on\n", "")
                        conn.execute(content)
                    tables, _ = setup.prepare(self.data, full=True)
                    # Induce un conflitto per verificare il rollback anche delle CREATE TABLE.
                    tables["preferiti"].append((1, 1))
                    with self.assertRaises(psycopg.errors.UniqueViolation):
                        execute(tables)
                    conn.execute("ROLLBACK")
                    self.assertIsNone(conn.execute("SELECT to_regclass('public.ruoli')").fetchone()[0])
                    tables["preferiti"].pop()
                    execute(tables)
                    self.assertEqual(conn.execute("SELECT nome,descrizione FROM ristoranti").fetchone(),
                                     (self.restaurant[0], self.restaurant[13]))
                    self.assertEqual(conn.execute("SELECT id_gestore FROM gestione_ristoranti").fetchone()[0], 2)
                    self.assertEqual(conn.execute("INSERT INTO ristoranti(nome,citta) VALUES('Nuovo','Como') RETURNING id_ristorante").fetchone()[0], 2)
                # Un secondo DB vuoto prova l'intero dataset reale senza alterare i CSV.
                with psycopg.connect(dsn, dbname=name, autocommit=True) as conn:
                    conn.execute("DROP SCHEMA public CASCADE; CREATE SCHEMA public")
                    tables, issues = setup.prepare(ROOT / "data", full=True, skip_orphans=True)
                    execute(tables)
                    for table, rows in tables.items():
                        count = conn.execute(sql.SQL("SELECT COUNT(*) FROM {}").format(sql.Identifier(table))).fetchone()[0]
                        self.assertEqual(count, len(rows), table)
                    conn.execute((ROOT / "database/verifica.sql").read_text(encoding="utf-8"))
                    with self.assertRaises(psycopg.errors.DuplicateTable):
                        execute(tables)
                    conn.execute("ROLLBACK")
                    self.assertEqual(conn.execute("SELECT COUNT(*) FROM ristoranti").fetchone()[0], len(tables["ristoranti"]))
            finally:
                admin.execute(sql.SQL("DROP DATABASE {}").format(sql.Identifier(name)))


if __name__ == "__main__":
    unittest.main()
