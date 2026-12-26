#!/usr/bin/env python3
"""Build the repo slice of the Kaggle football odds-movements dataset.

Input: an unpacked copy of Kaggle dataset
    archangel0x01/football-odds-movements-2018-2026, version 2
    (directory containing matches.parquet, match_closing.parquet,
     odds_1x2.parquet, odds_ah.parquet, odds_ou.parquet).

Output: five zstd Parquet files filtered to the eight competitions in
COMP_KEYS (or, with --complement, all other competitions of the dataset),
written to --out-dir (default: this directory).

Requires: python + pyarrow.
"""
from __future__ import annotations

import argparse
import hashlib
from pathlib import Path

import pyarrow as pa
import pyarrow.compute as pc
import pyarrow.parquet as pq

COMP_KEYS = [
    "ENG-PL",
    "ENG-CH",
    "ESP-LL",
    "ITA-SA",
    "GER-BL",
    "FRA-L1",
    "NED-ED",
    "POR-LP",
]
TABLES = ["matches", "match_closing", "odds_1x2", "odds_ah", "odds_ou"]


def sha256(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--source-dir", required=True, help="unpacked full Kaggle Parquet tables")
    ap.add_argument("--out-dir", default=str(Path(__file__).resolve().parent))
    ap.add_argument("--complement", action="store_true",
                    help="select all competitions NOT in COMP_KEYS instead of COMP_KEYS")
    args = ap.parse_args()

    src = Path(args.source_dir).resolve()
    out = Path(args.out_dir).resolve()
    out.mkdir(parents=True, exist_ok=True)

    matches = pq.read_table(src / "matches.parquet")
    comps = pa.array(COMP_KEYS, type=matches.schema.field("comp_key").type)
    in_slice = pc.is_in(matches["comp_key"], value_set=comps)
    selected = matches.filter(pc.invert(in_slice) if args.complement else in_slice)
    ids = sorted(set(selected["match_id"].to_pylist()))
    id_set = pa.array(ids, type=pa.int64())
    mode = "complement" if args.complement else "slice"
    print(f"mode={mode} competitions={COMP_KEYS} matches={len(ids)}")

    lines = []
    for name in TABLES:
        table = pq.read_table(src / f"{name}.parquet")
        filtered = table.filter(pc.is_in(table["match_id"], value_set=id_set))
        target = out / f"{name}.parquet"
        pq.write_table(filtered, target, compression="zstd", compression_level=3)
        digest = sha256(target)
        lines.append(f"{digest}  {name}.parquet")
        print(f"{name}.parquet rows={filtered.num_rows} bytes={target.stat().st_size} sha256={digest}")

    (out / "sha256sums.txt").write_text("\n".join(lines) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
