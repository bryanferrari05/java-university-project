"""Prova reale TCP/JDBC su un cluster PostgreSQL temporaneo isolato e poi arrestato."""
import argparse
import os
from pathlib import Path
import shutil
import socket
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]


def run():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--pg-bin", type=Path, default=Path("C:/Program Files/PostgreSQL/17/bin"))
    parser.add_argument("--jdbc", type=Path, default=Path.home() / ".m2/repository/org/postgresql/postgresql/42.7.8/postgresql-42.7.8.jar")
    args = parser.parse_args()
    suffix = ".exe" if os.name == "nt" else ""
    def pg(name):
        path = args.pg_bin / (name + suffix)
        if not path.is_file():
            raise SystemExit("Eseguibile PostgreSQL non trovato: " + str(path))
        return str(path)
    if not args.jdbc.is_file():
        raise SystemExit("Specificare --jdbc con il percorso del driver PostgreSQL 42.7.8")
    with tempfile.TemporaryDirectory(prefix="theknife-login-test-") as temp:
        temp = Path(temp)
        cluster = temp / "cluster"
        started = False
        flags = subprocess.CREATE_NO_WINDOW if os.name == "nt" else 0
        env = os.environ.copy()
        env["PGCLIENTENCODING"] = "UTF8"
        env.pop("PGPASSWORD", None)
        with socket.socket() as sock:
            sock.bind(("127.0.0.1", 0))
            port = sock.getsockname()[1]
        def admin(*extra):
            subprocess.run([pg("psql"), "-X", "-w", "-h", "127.0.0.1", "-p", str(port),
                            "-U", "postgres", "-v", "ON_ERROR_STOP=1", "-q", *extra], check=True, env=env)
        try:
            subprocess.run([pg("initdb"), "-D", str(cluster), "-U", "postgres", "-A", "trust", "--encoding=UTF8", "--locale=C"],
                           check=True, stdout=subprocess.DEVNULL, stderr=subprocess.PIPE, creationflags=flags)
            subprocess.run([pg("pg_ctl"), "-D", str(cluster), "-l", str(temp / "postgres.log"), "-w",
                            "-o", f"-h 127.0.0.1 -p {port}", "start"], check=True,
                           stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, creationflags=flags)
            started = True
            admin("-d", "postgres", "-c", 'CREATE DATABASE "dbTK_test"')
            admin("-d", "dbTK_test", "-f", str(ROOT / "database/schema.sql"))
            admin("-d", "dbTK_test", "-f", str(ROOT / "database/dati_iniziali.sql"))
            classes = temp / "classes"
            sources = list((ROOT / "src").rglob("*.java")) + [ROOT / "tests/theknife/LoginJdbcRegressionTest.java",
                       ROOT / "tests/theknife/GuiLoginChecks.java", ROOT / "tests/theknife/SearchJdbcChecks.java",
                       ROOT / "tests/theknife/DetailJdbcChecks.java", ROOT / "tests/theknife/RegistrationJdbcChecks.java",
                       ROOT / "tests/theknife/FavoritesJdbcChecks.java", ROOT / "tests/theknife/ReviewsJdbcChecks.java"]
            subprocess.run(["javac", "--release", "21", "-encoding", "UTF-8", "-d", str(classes)]
                           + [str(p) for p in sources], check=True)
            subprocess.run(["java", "-Djava.awt.headless=true", "-cp", str(classes) + os.pathsep + str(args.jdbc),
                            "theknife.LoginJdbcRegressionTest", str(port)], check=True, timeout=180, cwd=temp)
        finally:
            if started:
                subprocess.run([pg("pg_ctl"), "-D", str(cluster), "-m", "fast", "-w", "stop"], check=True,
                               stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, creationflags=flags)
                print("PostgreSQL di test arrestato. Database di sviluppo invariato.")


if __name__ == "__main__":
    run()
