"""Compila ed esegue le regressioni CSV in cartelle temporanee; richiede Python 3 e JDK 21+."""
import csv
from pathlib import Path
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]


def run():
    with tempfile.TemporaryDirectory(prefix="theknife-csv-tests-") as temp:
        temp = Path(temp)
        classes = temp / "classes"
        sources = list((ROOT / "src").rglob("*.java")) + list((ROOT / "tests").rglob("*.java"))
        subprocess.run(["javac", "--release", "21", "-encoding", "UTF-8", "-d", str(classes)]
                       + [str(p) for p in sources], check=True)
        fixture = temp / "fixture"
        fixture.mkdir()
        command = ["java", "-Djava.awt.headless=true", "-cp", str(classes), "theknife.CsvRegressionTest"]
        for mode in ("exercise", "reload"):
            subprocess.run(command + [mode], cwd=fixture, check=True)
        compatibility = temp / "compatibility"
        compatibility.mkdir()
        shutil.copytree(ROOT / "data", compatibility / "data")
        counts = []
        for filename in ("ristoranti.csv", "recensioni.csv"):
            with (ROOT / "data" / filename).open(encoding="utf-8-sig", newline="") as stream:
                counts.append(str(sum(1 for _ in csv.reader(stream)) - 1))
        subprocess.run(command + ["dataset"] + counts, cwd=compatibility, check=True)


if __name__ == "__main__":
    run()
