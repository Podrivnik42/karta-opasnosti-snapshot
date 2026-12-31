"""R4: слой 1 РХБ — реальный формат ФИАЦ, свежесть по замеру, честные события."""
from __future__ import annotations

import json
from pathlib import Path
import unittest

from rhb_background import (
    build_rhb_background,
    build_rhb_events,
    normalize_feerc_posts,
)

ROOT = Path(__file__).resolve().parents[1]
REAL_24H = ROOT / "tests/fixtures/feerc_getdata_2026-12-31_24h.json"


class RhbBackgroundTest(unittest.TestCase):
    def test_real_feerc_24h_parses_and_freshness_is_last_measurement(self):
        raw = json.loads(REAL_24H.read_text(encoding="utf-8-sig"))["data"]
        self.assertGreaterEqual(len(raw), 300)
        background = build_rhb_background(raw, valid_hours=24)
        self.assertIsNotNone(background)
        self.assertEqual("rhb.background.v1", background["schema"])
        self.assertEqual("мкР/ч", background["unit"])
        self.assertEqual("31.12.2026 09:00", background["measured_at"])
        self.assertEqual("2026-12-31T09:00:00+03:00", background["measured_at_iso"])
        self.assertGreaterEqual(background["stats"]["count"], 300)
        self.assertEqual(5.0, background["stats"]["min_mkr"])
        self.assertEqual(19.0, background["stats"]["max_mkr"])
        self.assertEqual(12.0, background["stats"]["median_mkr"])
        self.assertEqual(0, background["stats"]["above_norm"])
        first = background["posts"][0]
        self.assertEqual("Адлер", first["name"])
        self.assertEqual(9.0, first["value_mkr_h"])
        self.assertAlmostEqual(0.09, first["value_usv_h"], places=4)
        self.assertAlmostEqual(43.433, first["lat"], places=3)
        self.assertAlmostEqual(39.9, first["lon"], places=3)

    def test_bad_posts_are_not_invented_and_empty_layer_is_none(self):
        self.assertEqual([], normalize_feerc_posts([{"name": "X", "date": "bad"}]))
        self.assertIsNone(build_rhb_background([]))
        self.assertIsNone(build_rhb_background([{"name": "X", "date": "31.12.2026", "time": "09:00", "value": "—"}]))

    def test_layer2_events_only_explicit_chemical_or_rhb(self):
        events = [
            {"region_code": "RU-NVS", "danger_type": "drone", "place": "Новосибирск", "source_text": "БПЛА"},
            {"region_code": "RU-NVS", "danger_type": "chemical", "place": "Склад", "source_text": "Выброс аммиака"},
        ]
        out = build_rhb_events(events)
        self.assertEqual(1, len(out))
        self.assertEqual("chemical", out[0]["danger_type"])
        self.assertEqual("RU-NVS", out[0]["region_code"])
        self.assertEqual([], build_rhb_events([events[0]]))


if __name__ == "__main__":
    unittest.main()
