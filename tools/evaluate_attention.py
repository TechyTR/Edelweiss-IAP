#!/usr/bin/env python3
"""Evaluate Iris Privacy attention predictions against manually labelled CSV data.

Required CSV columns:
  expected: LOOKING or NOT_LOOKING
  predicted: LOOKING, NOT_LOOKING, or UNKNOWN
Optional columns:
  scenario, latency_ms, fps

UNKNOWN is treated as an abstention, not silently counted as a correct negative.
This tool evaluates supplied measurements; it does not generate accuracy claims.
"""
from __future__ import annotations

import argparse
import csv
import json
import math
import statistics
import sys
from collections import Counter, defaultdict
from pathlib import Path

LABELS = {"LOOKING", "NOT_LOOKING"}
PREDICTIONS = LABELS | {"UNKNOWN"}


def percentile(values: list[float], p: float) -> float | None:
    if not values:
        return None
    ordered = sorted(values)
    position = (len(ordered) - 1) * p
    low = math.floor(position)
    high = math.ceil(position)
    if low == high:
        return ordered[low]
    return ordered[low] * (high - position) + ordered[high] * (position - low)


def evaluate(rows: list[dict[str, str]]) -> dict:
    confusion = Counter()
    scenarios: dict[str, list[dict[str, str]]] = defaultdict(list)
    latency: list[float] = []
    fps: list[float] = []
    abstentions = 0

    for line, row in enumerate(rows, start=2):
        expected = row.get("expected", "").strip().upper()
        predicted = row.get("predicted", "").strip().upper()
        if expected not in LABELS or predicted not in PREDICTIONS:
            raise ValueError(
                f"CSV line {line}: expected must be {sorted(LABELS)} and "
                f"predicted must be {sorted(PREDICTIONS)}"
            )
        if predicted == "UNKNOWN":
            abstentions += 1
        else:
            confusion[(expected, predicted)] += 1
        scenario = row.get("scenario", "unspecified").strip() or "unspecified"
        scenarios[scenario].append(row)
        for field, target in (("latency_ms", latency), ("fps", fps)):
            raw = row.get(field, "").strip()
            if raw:
                value = float(raw)
                if not math.isfinite(value) or value < 0:
                    raise ValueError(f"CSV line {line}: {field} must be finite and >= 0")
                target.append(value)

    tp = confusion[("LOOKING", "LOOKING")]
    fn = confusion[("LOOKING", "NOT_LOOKING")]
    fp = confusion[("NOT_LOOKING", "LOOKING")]
    tn = confusion[("NOT_LOOKING", "NOT_LOOKING")]
    decided = tp + fn + fp + tn
    total = len(rows)
    precision = tp / (tp + fp) if tp + fp else None
    recall = tp / (tp + fn) if tp + fn else None
    specificity = tn / (tn + fp) if tn + fp else None
    f1 = (2 * precision * recall / (precision + recall)
          if precision is not None and recall is not None and precision + recall else None)

    def rate(value: float | None) -> float | None:
        return round(value, 6) if value is not None else None

    per_scenario = {}
    for name, subset in sorted(scenarios.items()):
        local = Counter()
        local_abstentions = 0
        for item in subset:
            expected = item["expected"].strip().upper()
            predicted = item["predicted"].strip().upper()
            if predicted == "UNKNOWN":
                local_abstentions += 1
            else:
                local[(expected, predicted)] += 1
        stp = local[("LOOKING", "LOOKING")]
        sfn = local[("LOOKING", "NOT_LOOKING")]
        sfp = local[("NOT_LOOKING", "LOOKING")]
        stn = local[("NOT_LOOKING", "NOT_LOOKING")]
        sdecided = stp + sfn + sfp + stn
        sprecision = stp / (stp + sfp) if stp + sfp else None
        srecall = stp / (stp + sfn) if stp + sfn else None
        sspecificity = stn / (stn + sfp) if stn + sfp else None
        sf1 = (2 * sprecision * srecall / (sprecision + srecall)
               if sprecision is not None and srecall is not None and sprecision + srecall else None)
        per_scenario[name] = {
            "samples": len(subset),
            "abstentions": local_abstentions,
            "coverage": rate(sdecided / len(subset) if subset else None),
            "precision": rate(sprecision),
            "recall": rate(srecall),
            "f1": rate(sf1),
            "specificity": rate(sspecificity),
            "false_positive_rate": rate(1 - sspecificity if sspecificity is not None else None),
        }

    return {
        "samples": total,
        "decided_samples": decided,
        "abstentions": abstentions,
        "abstention_rate": rate(abstentions / total if total else None),
        "confusion_matrix": {
            "labels": ["LOOKING", "NOT_LOOKING"],
            "rows_expected_columns_predicted": [
                [tp, fn],
                [fp, tn],
            ],
        },
        "metrics": {
            "precision": rate(precision),
            "recall": rate(recall),
            "f1": rate(f1),
            "specificity": rate(specificity),
            "false_positive_rate": rate(1 - specificity if specificity is not None else None),
            "decided_accuracy": rate((tp + tn) / decided if decided else None),
            "coverage": rate(decided / total if total else None),
        },
        "latency_ms": {
            "count": len(latency),
            "median": percentile(latency, 0.50),
            "p95": percentile(latency, 0.95),
        },
        "fps": {
            "count": len(fps),
            "mean": round(statistics.fmean(fps), 3) if fps else None,
            "minimum": min(fps) if fps else None,
        },
        "by_scenario": per_scenario,
        "warning": "Metrics describe only the supplied labelled samples; they are not a guarantee of real-world performance.",
    }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("csv_file", type=Path)
    parser.add_argument("--output", type=Path, help="Write JSON report to this path")
    args = parser.parse_args()

    try:
        with args.csv_file.open(newline="", encoding="utf-8-sig") as handle:
            rows = list(csv.DictReader(handle))
        if not rows:
            raise ValueError("CSV contains no data rows")
        report = evaluate(rows)
        rendered = json.dumps(report, indent=2, ensure_ascii=False)
        if args.output:
            args.output.write_text(rendered + "\n", encoding="utf-8")
        print(rendered)
        return 0
    except (OSError, ValueError, csv.Error) as exc:
        print(f"error: {exc}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
