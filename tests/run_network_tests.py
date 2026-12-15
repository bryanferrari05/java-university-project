"""Compila e prova il collegamento TCP senza Maven, database o GUI."""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]

if __name__ == "__main__":
    with tempfile.TemporaryDirectory(prefix="theknife-network-tests-") as temp:
        sources = list((ROOT / "src").rglob("*.java"))
        sources.append(ROOT / "tests/theknife/NetworkRegressionTest.java")
        subprocess.run(["javac", "--release", "21", "-encoding", "UTF-8", "-d", temp]
                       + [str(p) for p in sources], check=True)
        subprocess.run(["java", "-cp", temp, "theknife.NetworkRegressionTest"], check=True, timeout=30)
