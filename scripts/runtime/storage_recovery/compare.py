"""Compare two stopped, disposable SQLite fixtures before running the move phase."""
import sqlite3
import sys
from pathlib import Path


def snapshot(root):
    path = Path(root).resolve(strict=True) / "data-storage/Slimefun/block-storage.db"
    db = sqlite3.connect(path.as_uri() + "?mode=ro", uri=True)
    try:
        if db.execute("PRAGMA quick_check").fetchall() != [("ok",)] or db.execute("PRAGMA foreign_key_check").fetchall():
            raise ValueError(f"SQLite integrity failure in {path}")
        return {table: sorted(db.execute(f"SELECT * FROM {table}").fetchall())
                for table in ("block_record", "block_data", "block_inventory")}
    finally:
        db.close()


if __name__ == "__main__":
    before, after = sys.argv[1:]
    if Path(before).samefile(after):
        raise ValueError("Supply distinct seed and recovered fixture directories")
    original = snapshot(before)
    recovered = snapshot(after)
    for table, expected in (("block_record", 16), ("block_data", 30), ("block_inventory", 47)):
        if len(original[table]) != expected or original[table] != recovered[table]:
            raise ValueError(f"{table} changed or fixture is incomplete")
        print(f"{table} matched all {expected} rows")
