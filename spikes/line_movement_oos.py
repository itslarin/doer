"""OOS-проверка кандидата движения линии (RES-02).

Протокол зафиксирован до прогона: docs/research/line-movement-oos.md
Запуск: python spikes/line_movement_oos.py
Вход: только data/archive-movement/rest/ (28 турниров вне среза 8 лиг).
"""
import os
import sys

import numpy as np
import pandas as pd

LO, HI = 1.30, 1.40
DROP = 0.03
SNAP_MIN = 60
EPS = 1e-9
BASE = os.environ.get(
    "ARCHIVE_REST_DIR",
    os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
                 "data", "archive-movement", "rest"),
)


def evaluate(df):
    n = len(df)
    if n == 0:
        return None
    profit = np.where(df["win"].to_numpy(), df["odds"].to_numpy() - 1.0, -1.0)
    mu = float(profit.mean())
    tmp = pd.DataFrame({"match_id": df["match_id"].to_numpy(), "p": profit})
    grp = tmp.groupby("match_id")["p"].agg(["sum", "count"])
    G = len(grp)
    if G > 1:
        se = float(np.sqrt(
            (G / (G - 1)) * np.sum((grp["sum"] - grp["count"] * mu) ** 2)
        ) / n)
    else:
        se = float("nan")
    clv = df["close_odds"].notna() & (df["close_odds"] > 0)
    clv_vals = (df.loc[clv, "odds"] / df.loc[clv, "close_odds"] - 1.0)
    return {
        "n": n,
        "matches": int(df["match_id"].nunique()),
        "avg_odds": float(df["odds"].mean()),
        "win_rate": float(df["win"].mean()),
        "roi_pct": mu * 100.0,
        "se_pct": se * 100.0,
        "ci_low_pct": (mu - 1.96 * se) * 100.0,
        "ci_high_pct": (mu + 1.96 * se) * 100.0,
        "clv_n": int(clv.sum()),
        "clv_mean_pct": float(clv_vals.mean() * 100.0) if len(clv_vals) else float("nan"),
        "entry_gt_close_pct": float((clv_vals > 0).mean() * 100.0) if len(clv_vals) else float("nan"),
        "entry_eq_close_pct": float((clv_vals == 0).mean() * 100.0) if len(clv_vals) else float("nan"),
        "entry_lt_close_pct": float((clv_vals < 0).mean() * 100.0) if len(clv_vals) else float("nan"),
    }


def fmt_row(label, r):
    if r is None:
        return [label, "0", "0", "", "", "", "", "", "", ""]
    return [
        label, str(r["n"]), str(r["matches"]),
        f"{r['avg_odds']:.4f}", f"{r['win_rate'] * 100:.2f}%",
        f"{r['roi_pct']:.2f}%", f"{r['se_pct']:.2f}%",
        f"[{r['ci_low_pct']:.2f}, {r['ci_high_pct']:.2f}]",
        f"{r['clv_mean_pct']:.2f}%" if np.isfinite(r["clv_mean_pct"]) else "n/a",
        f"{r['entry_gt_close_pct']:.1f}% / {r['entry_eq_close_pct']:.1f}% / {r['entry_lt_close_pct']:.1f}%"
        if np.isfinite(r["entry_gt_close_pct"]) else "n/a",
    ]


def print_table(title, rows):
    print(f"\n=== {title} ===")
    hdr = ["group", "n", "matches", "avg_odds", "win_rate", "roi", "se",
           "roi_ci95", "clv_mean", "entry> / = / < close"]
    data = [fmt_row(*r) for r in rows]
    widths = [max(len(hdr[i]), *(len(d[i]) for d in data)) for i in range(len(hdr))]
    def line(vals):
        return " | ".join(v.ljust(widths[i]) for i, v in enumerate(vals))
    print(line(hdr))
    print("-+-".join("-" * w for w in widths))
    for d in data:
        print(line(d))


def build_groups():
    m = pd.read_parquet(
        os.path.join(BASE, "matches.parquet"),
        columns=["match_id", "kickoff_utc", "ft_home", "ft_away", "comp_key", "season"],
    )
    m["kick"] = pd.to_datetime(m["kickoff_utc"], utc=True)
    m["result"] = np.select(
        [m.ft_home > m.ft_away, m.ft_home < m.ft_away], ["home", "away"], default="draw"
    )
    m = m[["match_id", "kick", "result", "comp_key", "season"]]

    o = pd.read_parquet(
        os.path.join(BASE, "odds_1x2.parquet"),
        columns=["match_id", "bookmaker", "ts_utc", "seq", "home", "draw", "away"],
    )
    n_raw = len(o)
    o = o.merge(m, on="match_id", how="inner", validate="many_to_one")
    o = o.dropna(subset=["home", "draw", "away"])
    over = 1.0 / o["home"] + 1.0 / o["draw"] + 1.0 / o["away"]
    valid = (o[["home", "draw", "away"]] > 1).all(axis=1) & (over > 0.95) & (over < 1.15)
    o = o[valid].copy()
    n_valid = len(o)
    o["ts"] = pd.to_datetime(o["ts_utc"], utc=True)
    o = o.sort_values(["match_id", "bookmaker", "ts", "seq"], kind="mergesort").reset_index(drop=True)
    o["row"] = np.arange(len(o))

    key = ["match_id", "bookmaker"]
    gb = o.groupby(key, sort=False)
    first = gb["row"].first()
    last = gb["row"].last()
    cutoff = o["kick"] - pd.Timedelta(minutes=SNAP_MIN)
    h1_pos = o.loc[o["ts"] <= cutoff].groupby(key, sort=False)["row"].last()
    h1_pos = h1_pos.reindex(first.index)

    away = o["away"].to_numpy()
    idx = first.index
    S = pd.DataFrame(
        {
            "match_id": idx.get_level_values("match_id"),
            "bookmaker": idx.get_level_values("bookmaker"),
            "open_away": away[first.to_numpy()],
            "h1_away": np.where(h1_pos.notna().to_numpy(),
                                away[h1_pos.fillna(0).astype(int).to_numpy()], np.nan),
            "close_away": away[last.to_numpy()],
            "result": o["result"].to_numpy()[first.to_numpy()],
            "comp_key": o["comp_key"].to_numpy()[first.to_numpy()],
            "season": o["season"].to_numpy()[first.to_numpy()],
        }
    )
    print(f"loaded odds rows: {n_raw}; after validity filter: {n_valid}; groups: {len(S)}; "
          f"groups with h1: {int(S['h1_away'].notna().sum())}")
    return S, n_raw, n_valid


def main():
    S, n_raw, n_valid = build_groups()
    in_range = S["h1_away"].between(LO, HI)
    has_h1 = S["h1_away"].notna() & S["open_away"].notna()
    cand_mask = has_h1 & in_range & ((S["open_away"] - S["h1_away"]) >= DROP - EPS)
    base_mask = has_h1 & in_range

    def prep(mask):
        d = S.loc[mask, ["match_id", "bookmaker", "comp_key", "season", "result", "h1_away", "close_away"]].copy()
        d = d.rename(columns={"h1_away": "odds", "close_away": "close_odds"})
        d["close_odds"] = d["close_odds"].where(d["close_odds"] > 0)
        d["win"] = (d["result"] == "away").to_numpy()
        return d

    cand = prep(cand_mask)
    base = prep(base_mask)

    print_table("RES-02 candidate: away, open->T-60m drop >= 0.03, h1 in [1.30,1.40] (rest/)", [
        ("ALL", evaluate(cand)),
    ])
    print_table("RES-02 baseline: away, h1 in [1.30,1.40] without drop (rest/)", [
        ("ALL", evaluate(base)),
    ])
    print_table("Candidate by bookmaker", [
        (str(k), evaluate(g)) for k, g in cand.groupby("bookmaker")
    ])
    print_table("Candidate by comp_key", [
        (str(k), evaluate(g)) for k, g in cand.groupby("comp_key")
    ])
    print_table("Candidate by season", [
        (str(k), evaluate(g)) for k, g in cand.groupby("season")
    ])

    r = evaluate(cand)
    print("\n=== PRE-REGISTERED DECISION ===")
    if r is None or r["n"] < 100 or r["matches"] < 50:
        verdict = "INSUFFICIENT_DATA"
    elif r["ci_low_pct"] > 0 and r["clv_mean_pct"] > 0 and r["entry_gt_close_pct"] > 50.0:
        verdict = "CONTINUE_RESEARCH"
    else:
        verdict = "REJECT_CANDIDATE"
    print(f"n={r['n'] if r else 0}, matches={r['matches'] if r else 0}, "
          f"roi={r['roi_pct'] if r else float('nan'):.2f}%, "
          f"ci_low={r['ci_low_pct'] if r else float('nan'):.2f}%, "
          f"clv_mean={r['clv_mean_pct'] if r else float('nan'):.2f}%, "
          f"entry>close={r['entry_gt_close_pct'] if r else float('nan'):.1f}%")
    print(f"VERDICT: {verdict}")


if __name__ == "__main__":
    sys.exit(main())
