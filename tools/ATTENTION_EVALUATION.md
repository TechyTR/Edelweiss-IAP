# Attention evaluation tool

This tool evaluates labelled attention observations exported from controlled tests.
It does not infer labels from images and does not claim that synthetic data represents
real-world performance.

## CSV format

Required columns:

- `expected`: `LOOKING` or `NOT_LOOKING`, assigned by a human test protocol.
- `predicted`: `LOOKING`, `NOT_LOOKING`, or `UNKNOWN`, exported by the app.

Optional columns: `scenario`, `latency_ms`, `fps`.

`UNKNOWN` is reported as an abstention. Precision/recall/F1 and the confusion matrix
are calculated over decisive predictions; coverage and abstention rate are reported
separately. This prevents uncertain frames from being silently counted as correct.

## Run

```bash
python3 tools/evaluate_attention.py test-results.csv --output attention-report.json
```

Collect separate scenarios: owner-only, second person looking at the screen, second
person visible but not looking, brief peripheral glance, sustained side glance,
multiple people, glasses, partial eye occlusion, distance and lighting changes.
Keep participants' consent and store only the minimum data required. Prefer labels
and numeric observations over retaining face images.

Do not tune thresholds and report performance on the same samples. Keep a held-out
test split and document device, camera, lighting, distance, and sample counts.
