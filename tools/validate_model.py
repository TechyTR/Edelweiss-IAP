#!/usr/bin/env python3
"""Structural sanity check for a MobileFaceNet TFLite asset; not an accuracy test."""
from pathlib import Path
import sys

model = Path(sys.argv[1] if len(sys.argv) > 1 else "app/src/main/assets/mobilefacenet.tflite")
if not model.is_file():
    raise SystemExit(f"Model file missing: {model}")
with model.open("rb") as handle:
    header = handle.read(8)
if len(header) != 8 or header[4:8] != b"TFL3":
    raise SystemExit("Invalid TFLite FlatBuffer identifier (expected TFL3)")
size = model.stat().st_size
if size < 100_000:
    raise SystemExit(f"Model file is unexpectedly small: {size} bytes")
print(f"TFLite container check passed: {model} ({size} bytes)")
print("This checks file structure only, not tensor compatibility or recognition accuracy.")
