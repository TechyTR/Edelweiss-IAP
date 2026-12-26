import importlib.util
import unittest
from pathlib import Path

MODULE = Path(__file__).parents[1] / "evaluate_attention.py"
SPEC = importlib.util.spec_from_file_location("evaluate_attention", MODULE)
MODULE_OBJ = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(MODULE_OBJ)


class AttentionEvaluationTests(unittest.TestCase):
    def test_unknown_is_abstention_not_true_negative(self):
        report = MODULE_OBJ.evaluate([
            {"expected": "LOOKING", "predicted": "LOOKING"},
            {"expected": "NOT_LOOKING", "predicted": "UNKNOWN"},
        ])
        self.assertEqual(report["abstentions"], 1)
        self.assertEqual(report["decided_samples"], 1)
        self.assertEqual(report["metrics"]["coverage"], 0.5)
        self.assertIsNone(report["metrics"]["specificity"])

    def test_confusion_metrics(self):
        report = MODULE_OBJ.evaluate([
            {"expected": "LOOKING", "predicted": "LOOKING"},
            {"expected": "LOOKING", "predicted": "NOT_LOOKING"},
            {"expected": "NOT_LOOKING", "predicted": "LOOKING"},
            {"expected": "NOT_LOOKING", "predicted": "NOT_LOOKING"},
        ])
        self.assertEqual(report["confusion_matrix"]["rows_expected_columns_predicted"], [[1, 1], [1, 1]])
        self.assertEqual(report["metrics"]["precision"], 0.5)
        self.assertEqual(report["metrics"]["recall"], 0.5)
        self.assertEqual(report["metrics"]["f1"], 0.5)
        self.assertEqual(report["metrics"]["false_positive_rate"], 0.5)

    def test_per_scenario_breakdown(self):
        report = MODULE_OBJ.evaluate([
            {"expected": "LOOKING", "predicted": "LOOKING", "scenario": "front"},
            {"expected": "NOT_LOOKING", "predicted": "NOT_LOOKING", "scenario": "side"},
        ])
        self.assertIn("front", report["by_scenario"])
        self.assertIn("side", report["by_scenario"])


if __name__ == "__main__":
    unittest.main()
