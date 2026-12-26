import copy
import json
import unittest
from pathlib import Path

import corroboration as corr

ROOT = Path(__file__).resolve().parents[1]
FIXTURES = ROOT / "fixtures" / "snapshot-v2"


class CorroborationTest(unittest.TestCase):
    def load_fixture(self, name):
        return json.loads((FIXTURES / name).read_text(encoding="utf-8"))

    def test_heterogeneous_role_rules(self):
        self.assertEqual(
            {"types": ["official", "primary"], "strength": "strong"},
            corr.corroborate(["primary", "official"]),
        )
        self.assertEqual(
            {"types": ["primary", "aggregator"], "strength": "weak"},
            corr.corroborate(["primary", "aggregator"]),
        )
        self.assertEqual(
            {"types": ["official", "control"], "strength": "strong"},
            corr.corroborate(["control", "official"]),
        )
        self.assertEqual(
            {"types": ["primary", "control"], "strength": "weak"},
            corr.corroborate(["control", "primary"]),
        )
        self.assertEqual(
            {"types": ["aggregator", "control"], "strength": "weak"},
            corr.corroborate(["aggregator", "control"]),
        )

    def test_echoes_of_same_role_do_not_increase_strength(self):
        self.assertEqual(
            {"types": ["aggregator"], "strength": "none"},
            corr.corroborate(["aggregator"] * 20),
        )
        self.assertEqual({"types": ["official"], "strength": "none"}, corr.corroborate(["official", "official"]))
        self.assertEqual({"types": ["primary"], "strength": "none"}, corr.corroborate(["primary"]))
        self.assertEqual({"types": [], "strength": "none"}, corr.corroborate([]))

    def test_validate_rejects_unknown_role_duplicate_type_and_wrong_strength(self):
        self.assertTrue(corr.validate_corroboration({"types": ["primary", "boss"], "strength": "weak"}))
        self.assertTrue(corr.validate_corroboration({"types": ["primary", "primary"], "strength": "weak"}))
        self.assertTrue(corr.validate_corroboration({"types": ["primary", "aggregator"], "strength": "strong"}))
        self.assertTrue(corr.validate_corroboration({"types": ["official", "primary"]}))
        self.assertTrue(corr.validate_corroboration([]))

    def test_static_snapshot_v2_fixtures_have_valid_corroboration(self):
        expected = {
            "strong_official_primary.json": (["official", "primary"], "strong"),
            "weak_primary_aggregator.json": (["primary", "aggregator"], "weak"),
            "weak_control_text.json": (["primary", "control"], "weak"),
            "none_same_role_echo.json": (["aggregator"], "none"),
        }
        for name, (types, strength) in expected.items():
            with self.subTest(fixture=name):
                data = self.load_fixture(name)
                self.assertEqual([], corr.validate_snapshot_v2(data))
                event = data["events"][0]
                self.assertEqual({"types": types, "strength": strength}, event["corroboration"])
                self.assertNotIn("sources_count", event)

    def test_snapshot_schema_rejects_legacy_count_and_missing_corroboration(self):
        data = self.load_fixture("strong_official_primary.json")
        legacy = copy.deepcopy(data)
        legacy["events"][0]["sources_count"] = 2
        errors = corr.validate_snapshot_v2(legacy)
        self.assertTrue(any("sources_count is replaced by corroboration" in e for e in errors), errors)

        missing = copy.deepcopy(data)
        del missing["events"][0]["corroboration"]
        errors = corr.validate_snapshot_v2(missing)
        self.assertTrue(any("missing corroboration" in e for e in errors), errors)

        bad = copy.deepcopy(data)
        bad["events"][0]["corroboration"]["types"] = ["primary"]
        bad["events"][0]["corroboration"]["strength"] = "strong"
        errors = corr.validate_snapshot_v2(bad)
        self.assertTrue(any("expected 'none'" in e for e in errors), errors)

    def test_all_fixture_files_are_covered(self):
        names = sorted(path.name for path in FIXTURES.glob("*.json"))
        self.assertEqual(
            [
                "none_same_role_echo.json",
                "strong_official_primary.json",
                "weak_control_text.json",
                "weak_primary_aggregator.json",
            ],
            names,
        )


if __name__ == "__main__":
    unittest.main()
