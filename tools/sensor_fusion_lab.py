#!/usr/bin/env python3
"""Analyze exported Iris Privacy sensor samples without third-party dependencies.

Input CSV columns:
timestamp_ms,gyro_x,gyro_y,gyro_z,accel_x,accel_y,accel_z,linear_accel_x,linear_accel_y,linear_accel_z,ambient_lux,proximity_cm
Optional camera_timestamp_ms enables sensor freshness calculation per row.
"""
from __future__ import annotations

import argparse
import csv
import math
from pathlib import Path
from typing import Iterable

GYRO_MOTION_LIMIT = 1.35
LINEAR_ACCEL_LIMIT = 2.8


def number(row: dict[str, str], key: str, default: float | None = None) -> float | None:
    value = row.get(key, "")
    if value == "":
        return default
    parsed = float(value)
    if not math.isfinite(parsed):
        raise ValueError(f"{key} must be finite")
    return parsed


def analyze_rows(rows: Iterable[dict[str, str]]) -> list[dict[str, str]]:
    output: list[dict[str, str]] = []
    previous_timestamp: float | None = None
    for line, row in enumerate(rows, start=2):
        timestamp = number(row, "timestamp_ms")
        if timestamp is None:
            raise ValueError(f"row {line}: timestamp_ms is required")
        if previous_timestamp is not None and timestamp <= previous_timestamp:
            raise ValueError(f"row {line}: timestamps must be strictly increasing")
        previous_timestamp = timestamp

        gyro = [number(row, f"gyro_{axis}") for axis in "xyz"]
        accel = [number(row, f"accel_{axis}") for axis in "xyz"]
        gyro_mag = math.sqrt(sum(v * v for v in gyro)) if all(v is not None for v in gyro) else None
        accel_mag = math.sqrt(sum(v * v for v in accel)) if all(v is not None for v in accel) else None
        linear_components = [number(row, f"linear_accel_{axis}") for axis in "xyz"]
        linear_accel = (
            math.sqrt(sum(v * v for v in linear_components))
            if all(v is not None for v in linear_components) else None
        )
        lux = number(row, "ambient_lux")
        proximity = number(row, "proximity_cm")
        camera_time = number(row, "camera_timestamp_ms")
        age = camera_time - timestamp if camera_time is not None else 0.0
        fresh = camera_time is None or 0.0 <= age <= 250.0

        moving = fresh and (
            (gyro_mag is not None and gyro_mag >= GYRO_MOTION_LIMIT)
            or (linear_accel is not None and linear_accel >= LINEAR_ACCEL_LIMIT)
        )
        quality = 0.82
        if fresh:
            quality = 1.0
            if lux is not None and lux < 8.0:
                quality *= 0.72
            if proximity is not None and proximity < 4.5:
                quality *= 0.82
            if moving:
                quality *= 0.68

        output.append({
            **row,
            "gyro_magnitude": "" if gyro_mag is None else f"{gyro_mag:.6f}",
            "acceleration_magnitude": "" if accel_mag is None else f"{accel_mag:.6f}",
            "linear_acceleration": "" if linear_accel is None else f"{linear_accel:.6f}",
            "sample_age_ms": "" if camera_time is None else f"{age:.3f}",
            "sensor_fresh": str(fresh).lower(),
            "phone_moving": str(moving).lower(),
            "quality_multiplier": f"{quality:.4f}",
        })
    return output


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("input", type=Path, help="sensor CSV recording")
    parser.add_argument("-o", "--output", type=Path, help="output CSV (default: <input>.analyzed.csv)")
    args = parser.parse_args()
    destination = args.output or args.input.with_name(args.input.stem + ".analyzed.csv")
    with args.input.open(newline="", encoding="utf-8") as source:
        rows = analyze_rows(csv.DictReader(source))
    if not rows:
        raise SystemExit("No sensor rows found")
    with destination.open("w", newline="", encoding="utf-8") as target:
        writer = csv.DictWriter(target, fieldnames=list(rows[0]))
        writer.writeheader()
        writer.writerows(rows)
    print(f"Analyzed {len(rows)} samples -> {destination}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
