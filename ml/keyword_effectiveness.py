#!/usr/bin/env python3
"""Analyse the de-identified keyword observations and train a small baseline.

The backend writes one JSONL row per keyword per consented evaluation. This
script reads only that de-identified stream; it never opens the encrypted resume
files. It reports the same evidence thresholds the Java gate uses, then fits a
logistic-regression baseline that predicts whether an evaluation scored at
least 70 from keyword presence.

The baseline is an offline comparison, not the production gate. The Java
service remains the authority because it is deterministic, has no model
artifact to load, and can explain each decision with sample counts and lift.
"""

from __future__ import annotations

import argparse
import hashlib
import json
from collections import defaultdict
from datetime import datetime, timezone
from pathlib import Path

try:
    import numpy as np
except ImportError as exc:  # pragma: no cover - the setup path is documented
    raise SystemExit(
        "numpy is required. Run `npm run ml:setup` first, then invoke this script "
        "with the .venv-ml interpreter."
    ) from exc


def load_rows(input_dir: Path) -> list[dict]:
    rows: list[dict] = []
    paths = [
        path
        for path in input_dir.rglob("*.jsonl")
        if path.parent.name.startswith("keyword-observations-")
    ]
    for path in sorted(paths):
        with path.open(encoding="utf-8") as handle:
            for line in handle:
                line = line.strip()
                if not line:
                    continue
                try:
                    row = json.loads(line)
                except json.JSONDecodeError:
                    continue
                if row.get("sampleId") and row.get("term"):
                    rows.append(row)
    return rows


def mean(values: list[float]) -> float:
    return sum(values) / len(values) if values else 0.0


def round2(value: float) -> float:
    return round(value, 2)


def term_stats(
    rows: list[dict], min_samples: int, min_group: int, min_lift: float
) -> list[dict]:
    by_term: dict[str, dict[str, dict]] = defaultdict(dict)
    for row in rows:
        key = str(row["term"]).strip().lower()
        by_term[key].setdefault(str(row["sampleId"]), row)

    stats: list[dict] = []
    for key, samples in by_term.items():
        sample_rows = list(samples.values())
        matched = [r for r in sample_rows if str(r.get("status", "")).lower() == "matched"]
        missing = [r for r in sample_rows if str(r.get("status", "")).lower() == "missing"]
        partial = len(sample_rows) - len(matched) - len(missing)
        avg_matched = mean([float(r.get("overall", 0)) for r in matched])
        avg_missing = mean([float(r.get("overall", 0)) for r in missing])
        lift = round2(avg_matched - avg_missing) if matched and missing else 0.0
        effective = (
            len(sample_rows) >= min_samples
            and len(matched) >= min_group
            and len(missing) >= min_group
            and lift >= min_lift
        )
        stats.append(
            {
                "term": sample_rows[0].get("term", key).strip(),
                "samples": len(sample_rows),
                "matched": len(matched),
                "partial": partial,
                "missing": len(missing),
                "matchedRate": round2(len(matched) / len(sample_rows))
                if sample_rows
                else 0.0,
                "avgOverallMatched": round2(avg_matched),
                "avgOverallMissing": round2(avg_missing),
                "lift": lift,
                "effective": effective,
            }
        )

    stats.sort(key=lambda item: (not item["effective"], -item["lift"], -item["samples"], item["term"].lower()))
    return stats


def train_baseline(
    rows: list[dict], stats: list[dict], threshold: float = 70.0
) -> dict | None:
    """Fit a tiny logistic regression on binary keyword presence."""
    terms = [item["term"].lower() for item in stats if item["samples"] >= 3][:80]
    if len(terms) < 2:
        return None

    samples: dict[str, dict] = {}
    for row in rows:
        sample_id = str(row["sampleId"])
        entry = samples.setdefault(
            sample_id,
            {
                "overall": float(row.get("overall", 0)),
                "terms": {},
            },
        )
        entry["terms"][str(row["term"]).strip().lower()] = str(
            row.get("status", "")
        ).lower()

    sample_ids = sorted(samples)
    if len(sample_ids) < 20:
        return None

    features: list[list[float]] = []
    labels: list[float] = []
    kept_ids: list[str] = []
    for sample_id in sample_ids:
        entry = samples[sample_id]
        vector = [1.0 if entry["terms"].get(term) == "matched" else 0.0 for term in terms]
        if not any(vector):
            continue
        features.append(vector)
        labels.append(1.0 if entry["overall"] >= threshold else 0.0)
        kept_ids.append(sample_id)

    if len(features) < 20 or len(set(labels)) < 2:
        return None

    # A deterministic 80/20 split keyed by sample id, so a rerun on the same
    # corpus produces the same metrics.
    train_idx: list[int] = []
    test_idx: list[int] = []
    for index, sample_id in enumerate(kept_ids):
        digest = int(hashlib.sha256(sample_id.encode("utf-8")).hexdigest(), 16)
        (test_idx if digest % 5 == 0 else train_idx).append(index)
    if not train_idx or not test_idx:
        return None

    x_train = np.asarray([features[i] for i in train_idx], dtype=np.float64)
    y_train = np.asarray([labels[i] for i in train_idx], dtype=np.float64)
    x_test = np.asarray([features[i] for i in test_idx], dtype=np.float64)
    y_test = np.asarray([labels[i] for i in test_idx], dtype=np.float64)

    weights = np.zeros(x_train.shape[1], dtype=np.float64)
    bias = 0.0
    learning_rate = 0.1
    l2 = 0.01
    for _ in range(500):
        logits = np.clip(x_train @ weights + bias, -30.0, 30.0)
        probabilities = 1.0 / (1.0 + np.exp(-logits))
        error = probabilities - y_train
        weights -= learning_rate * ((x_train.T @ error) / len(y_train) + l2 * weights)
        bias -= learning_rate * float(np.mean(error))

    def accuracy(x: np.ndarray, y: np.ndarray) -> float:
        logits = np.clip(x @ weights + bias, -30.0, 30.0)
        predicted = (1.0 / (1.0 + np.exp(-logits))) >= 0.5
        return float(np.mean(predicted == (y >= 0.5)))

    ordered = np.argsort(-np.abs(weights))[:20]
    return {
        "label": f"overall >= {threshold:g}",
        "terms": [terms[i] for i in ordered],
        "weights": [round2(float(weights[i])) for i in ordered],
        "intercept": round2(bias),
        "trainSamples": len(train_idx),
        "testSamples": len(test_idx),
        "trainAccuracy": round2(accuracy(x_train, y_train)),
        "testAccuracy": round2(accuracy(x_test, y_test)),
    }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--input",
        default=str(Path(__file__).resolve().parent.parent / "java-backend" / "data" / "training" / "resumes"),
        help="Directory containing keyword-observations-*.jsonl",
    )
    parser.add_argument(
        "--output",
        default=str(Path(__file__).resolve().parent / "models" / "keyword-effectiveness.json"),
        help="Where to write the JSON report",
    )
    parser.add_argument("--min-samples", type=int, default=20)
    parser.add_argument("--min-group", type=int, default=5)
    parser.add_argument("--min-lift", type=float, default=3.0)
    args = parser.parse_args()

    input_dir = Path(args.input)
    if not input_dir.is_dir():
        raise SystemExit(f"No observation directory at {input_dir}")

    rows = load_rows(input_dir)
    stats = term_stats(rows, args.min_samples, args.min_group, args.min_lift)
    total_samples = len({str(row["sampleId"]) for row in rows})
    model = train_baseline(rows, stats)

    report = {
        "generatedAt": datetime.now(timezone.utc).isoformat(),
        "input": str(input_dir),
        "totalSamples": total_samples,
        "minSamples": args.min_samples,
        "minGroup": args.min_group,
        "minLift": args.min_lift,
        "keywords": stats,
        "model": model,
    }

    output = Path(args.output)
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")

    effective = sum(1 for item in stats if item["effective"])
    print(f"Read {len(rows)} observations from {total_samples} samples")
    print(f"{effective} of {len(stats)} keywords clear the evidence gate")
    if model:
        print(
            "Baseline accuracy: "
            f"train {model['trainAccuracy']:.2f}, test {model['testAccuracy']:.2f}"
        )
    else:
        print("Not enough complete samples for the logistic baseline")
    print(f"Wrote {output}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
