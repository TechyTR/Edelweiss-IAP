import importlib.util
import unittest
from pathlib import Path

MODULE = Path(__file__).parents[1] / "sensor_fusion_lab.py"
SPEC = importlib.util.spec_from_file_location("sensor_fusion_lab", MODULE)
MODULE_OBJ = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(MODULE_OBJ)
analyze_rows = MODULE_OBJ.analyze_rows


class SensorFusionLabTests(unittest.TestCase):
    def test_motion_and_low_light_reduce_quality(self):
        rows = [{
            "timestamp_ms": "1000", "camera_timestamp_ms": "1010",
            "gyro_x": "1.5", "gyro_y": "0", "gyro_z": "0",
            "accel_x": "0", "accel_y": "0", "accel_z": "9.80665",
            "linear_accel_x": "0.1", "linear_accel_y": "0", "linear_accel_z": "0",
            "ambient_lux": "4", "proximity_cm": "2"
        }]
        result = analyze_rows(rows)[0]
        self.assertEqual(result["phone_moving"], "true")
        self.assertAlmostEqual(float(result["quality_multiplier"]), 0.4015, places=3)

    def test_stale_sensor_sample_is_not_marked_moving(self):
        rows = [{
            "timestamp_ms": "1000", "camera_timestamp_ms": "1400",
            "gyro_x": "5", "gyro_y": "0", "gyro_z": "0",
            "accel_x": "0", "accel_y": "0", "accel_z": "9.80665",
            "linear_accel_x": "0", "linear_accel_y": "0", "linear_accel_z": "0"
        }]
        result = analyze_rows(rows)[0]
        self.assertEqual(result["sensor_fresh"], "false")
        self.assertEqual(result["phone_moving"], "false")
        self.assertEqual(float(result["quality_multiplier"]), 0.82)

    def test_non_monotonic_timestamps_are_rejected(self):
        rows = [
            {"timestamp_ms": "20"},
            {"timestamp_ms": "20"}
        ]
        with self.assertRaises(ValueError):
            analyze_rows(rows)


if __name__ == "__main__":
    unittest.main()
