"""Train from one facility's evenly spaced snapshots, or from a labelled synthetic demo."""

import argparse
from pathlib import Path
import hashlib
import json
import joblib
import numpy as np
import pandas as pd
from sklearn.linear_model import LinearRegression
from sklearn.tree import DecisionTreeRegressor
from sklearn.ensemble import RandomForestRegressor
from sklearn.metrics import mean_absolute_error, root_mean_squared_error


def synthetic():
    rng = np.random.default_rng(42)
    times = pd.date_range("2025-01-01", periods=120 * 24, freq="h")
    counts = []
    for t in times:
        demand = 0.12 + (0.65 if t.weekday() < 5 else 0.35) * np.exp(
            -(((t.hour - 13) / 5) ** 2)
        )
        count = round(100 * demand + rng.normal(0, 5))
        counts.append(max(0, min(100, count)))
    return pd.DataFrame({"timestamp": times, "occupied": counts, "capacity": 100})


def features(target, fraction):
    return [
        target.hour,
        target.dayofweek,
        target.month,
        int(target.dayofweek >= 5),
        fraction,
    ]


def train(data, source, folder):
    df = data[["timestamp", "occupied", "capacity"]].copy()
    df["timestamp"] = pd.to_datetime(df.timestamp, errors="raise")
    df = df.sort_values("timestamp").reset_index(drop=True)
    if (
        len(df) < 240
        or df.isna().any().any()
        or not df.timestamp.diff().iloc[1:].eq(pd.Timedelta(hours=1)).all()
    ):
        raise ValueError(
            "Require at least 240 consecutive hourly observations with no gaps or duplicates"
        )
    for k in ["occupied", "capacity"]:
        df[k] = pd.to_numeric(df[k])
        if not np.isfinite(df[k]).all() or (df[k] % 1 != 0).any():
            raise ValueError("Expected finite integer counts")
    if (df.capacity <= 0).any() or not df.occupied.between(0, df.capacity).all():
        raise ValueError("Impossible counts")
    frac = (df.occupied / df.capacity).to_numpy()
    x = np.array([features(t, f) for t, f in zip(df.timestamp.iloc[1:], frac[:-1])])
    y = frac[1:]
    cap = df.capacity.to_numpy()[1:]
    a, b = int(0.70 * len(y)), int(0.85 * len(y))
    models = {
        "persistence": None,
        "linear": LinearRegression(),
        "tree": DecisionTreeRegressor(max_depth=6, random_state=42),
        "forest": RandomForestRegressor(
            n_estimators=60, min_samples_leaf=5, random_state=42
        ),
    }

    def evaluate(model, start, end):
        predicted = x[start:end, -1] if model is None else model.predict(x[start:end])
        actual = y[start:end] * cap[start:end]
        counts = np.rint(np.clip(predicted, 0, 1) * cap[start:end])
        return {
            "mae": float(mean_absolute_error(actual, counts)),
            "rmse": float(root_mean_squared_error(actual, counts)),
        }

    scores = {}
    for name, model in models.items():
        if model is not None:
            model.fit(x[:a], y[:a])
        scores[name] = evaluate(model, a, b)
    winner = min(scores, key=lambda name: scores[name]["mae"])
    model = models[winner]
    if model is not None:
        model.fit(x[:b], y[:b])
    version = (
        winner + "-" + hashlib.sha256(df.to_csv(index=False).encode()).hexdigest()[:12]
    )
    report = {
        "source": source,
        "model": winner,
        "version": version,
        "observations": len(df),
        "validation": scores,
        "test": evaluate(model, b, len(y)),
        "testHours": len(y) - b,
    }
    path = Path(folder)
    path.mkdir(parents=True, exist_ok=True)
    joblib.dump(model, path / "model.joblib")
    (path / "metrics.json").write_text(json.dumps(report, indent=2))
    return report


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--csv", help="timestamp,occupied,capacity in local time")
    parser.add_argument("--output", default="artifacts")
    args = parser.parse_args()
    print(
        json.dumps(
            train(
                pd.read_csv(args.csv) if args.csv else synthetic(),
                "provided CSV" if args.csv else "synthetic demo",
                args.output,
            ),
            indent=2,
        )
    )
