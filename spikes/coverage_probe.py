"""Воспроизводимый пробник покрытия архива. Запуск: python spikes/coverage_probe.py"""
import urllib.request, socket, pandas as pd, io
from concurrent.futures import ThreadPoolExecutor

socket.setdefaulttimeout(25)
LEAGUES = ["E0","E1","E2","E3","SP1","I1","D1","F1","N1","P1"]
SEASONS = ["1920","2021","2122","2223","2324","2425","2526"]
GROUPS = {
    "open_1x2":  ["AvgH","AvgD","AvgA"],
    "close_1x2": ["AvgCH","AvgCD","AvgCA"],
    "open_ou":   ["Avg>2.5","Avg<2.5"],
    "close_ou":  ["AvgC>2.5","AvgC<2.5"],
    "pin_close": ["PSCH","PSCD","PSCA"],
}

def fetch(pair):
    lg, sea = pair
    url = f"https://www.football-data.co.uk/mmz4281/{sea}/{lg}.csv"
    try:
        req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
        df = pd.read_csv(io.BytesIO(urllib.request.urlopen(req).read()),
                         encoding="utf-8-sig", on_bad_lines="skip")
        df = df.dropna(subset=["HomeTeam","AwayTeam"])
        df["league"], df["season"] = lg, sea
        return df
    except Exception:
        return None

def coverage(df, cols):
    if not all(c in df.columns for c in cols):
        return 0.0
    return float(df[cols].notna().all(axis=1).mean())

if __name__ == "__main__":
    with ThreadPoolExecutor(10) as ex:
        frames = [d for d in ex.map(fetch, [(l,s) for l in LEAGUES for s in SEASONS]) if d is not None]
    rows = []
    for d in frames:
        rows.append({"league": d.league.iloc[0], "season": d.season.iloc[0],
                     "matches": len(d),
                     **{k: coverage(d, v) for k, v in GROUPS.items()}})
    out = pd.DataFrame(rows)
    out.to_csv("docs/research/coverage-matrix.csv", index=False)
    print(out.groupby("season").mean(numeric_only=True).round(3).to_string())
