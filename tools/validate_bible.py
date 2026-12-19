"""Validate a public-domain edition against the RV1909 chapter map."""
import argparse
import json
from pathlib import Path

ASSETS = Path(__file__).resolve().parents[1] / "app/src/main/assets"


def validate(path):
    books = json.loads((ASSETS / "canon.json").read_text(encoding="utf8"))
    expected = [(b["id"], c, v) for b in books
                for c, n in enumerate(b["counts"], 1) for v in range(1, n + 1)]
    rows = json.loads(path.read_text(encoding="utf-8-sig"))
    if not isinstance(rows, list) or abs(len(rows) - 31102) > 100:
        raise ValueError("Se esperan aproximadamente 31 102 versículos")
    if len(expected) != len(rows):
        raise ValueError(f"Esta versificación requiere {len(expected)} filas")
    for idx, (row, address) in enumerate(zip(rows, expected), 1):
        if not isinstance(row, dict) or set(row) != {"book", "chapter", "verse", "text"}:
            raise ValueError(f"Campos incorrectos en fila {idx}")
        key = row["book"], row["chapter"], row["verse"]
        if any(type(n) is not int for n in key) or key != address:
            raise ValueError(f"Fila {idx}: se esperaba {address}, llegó {key}")
        if not isinstance(row["text"], str) or not 1 <= len(row["text"].strip()) <= 4000:
            raise ValueError(f"Texto inválido en {key}")
    if len({r["book"] for r in rows}) != 66 or len({a[:2] for a in expected}) != 1189:
        raise ValueError("El canon requiere 66 libros y 1189 capítulos")
    print(f"66 libros · 1189 capítulos · {len(rows)} versículos")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("file", type=Path, nargs="?", default=ASSETS / "rv1909.json")
    validate(parser.parse_args().file)
