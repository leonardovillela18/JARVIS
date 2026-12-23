"""Verifica o SQL da migração e a persistência com os esquemas exportados pelo Room."""
import json
import re
import sqlite3
import tempfile
from pathlib import Path

root = Path(__file__).resolve().parents[1] / "engines/tasks"
schemas = root / "schemas/br.com.jarvis.tasks.OrganizerDatabase"


def install(db, version):
    data = json.loads((schemas / f"{version}.json").read_text(encoding="utf-8"))
    for table in data["database"]["entities"]:
        db.execute(table["createSql"].replace("${TABLE_NAME}", table["tableName"]))


def columns(db):
    return [db.execute(f"PRAGMA table_info({table})").fetchall() for table in ("Entry", "Event")]


source = (root / "src/main/java/br/com/jarvis/tasks/Organization.kt").read_text(encoding="utf-8")
migration = re.search(r'db\.execSQL\("([^"]+)"\)', source).group(1)
with tempfile.TemporaryDirectory() as folder:
    file = Path(folder) / "organization.db"
    db = sqlite3.connect(file)
    install(db, 1)
    row = ("1", "tarefa", "Faculdade", "Estudos", 2, "2027-01-10T09:00", 0, 10, 1, "", "", "", 1, 1)
    db.execute("INSERT INTO Entry VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)", row)
    db.execute(migration)
    db.execute("INSERT INTO Event (at,label) VALUES ('2026-12-22','Atualizado')")
    db.commit()
    db.close()
    db = sqlite3.connect(file)
    fresh = sqlite3.connect(":memory:")
    install(fresh, 2)
    assert columns(fresh) == columns(db)
    assert db.execute("SELECT * FROM Entry").fetchone() == row
    assert db.execute("SELECT number FROM Event").fetchone() == (1,)
    fresh.close()
    # Verify schema separately from the Android Keystore field transforms.
    step3 = re.search(r'db\.execSQL\("(ALTER TABLE Entry [^"]+)"\)', source).group(1)
    db.execute(step3)
    db.commit()
    db.close()
    db = sqlite3.connect(file)
    fresh = sqlite3.connect(":memory:")
    install(fresh, 3)
    assert columns(fresh) == columns(db)
    assert db.execute("SELECT * FROM Entry").fetchone() == row + ("",)
    assert db.execute("SELECT number FROM Event").fetchone() == (1,)
    fresh.close()
    db.close()
print("OK: esquemas 1, 2 e 3, dados, histórico e reabertura.")
