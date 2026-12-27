import json
import unittest
from pathlib import Path

import border_distance as bd
import corroboration as corr


class BorderDistanceTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.segments = bd.load_boundary()

    def test_known_points_and_zones(self):
        belgorod = bd.distance_to_border_km(50.5956, 36.5873, self.segments)
        self.assertAlmostEqual(31.41, belgorod, delta=1.0)
        self.assertEqual("0-100", bd.zone_for_distance(belgorod))
        kursk = bd.distance_to_border_km(51.7309, 36.1923, self.segments)
        self.assertTrue(80.0 < kursk < 100.0, kursk)
        self.assertEqual("0-100", bd.zone_for_distance(kursk))
        # Ленинградская обл. → 500-1000; Приморье/Иркутск/Новосибирск → >1000.
        gatchina = bd.distance_to_border_km(59.565, 30.128, self.segments)
        self.assertEqual("500-1000", bd.zone_for_distance(gatchina))
        for lat, lon in [(43.1155, 131.8855), (52.2864, 104.2806), (55.0288, 82.9227)]:
            self.assertEqual(">1000", bd.zone_for_distance(bd.distance_to_border_km(lat, lon, self.segments)))
        # Факт полигона: Калининград ~804 км до РФ—Украина (через Беларусь), т.е. 500-1000,
        # а не >1000 из ориентира задания; см. объяснение в отчёте №13.
        kaliningrad = bd.distance_to_border_km(54.7104, 20.4522, self.segments)
        self.assertAlmostEqual(804.14, kaliningrad, delta=2.0)
        self.assertEqual("500-1000", bd.zone_for_distance(kaliningrad))

        # Новосибирск по новой метрике действительно >1000 (2921 км до Украины).
        novosibirsk = bd.distance_to_border_km(55.0288, 82.9227, self.segments)
        self.assertAlmostEqual(2921.07, novosibirsk, delta=2.0)
        self.assertEqual(">1000", bd.zone_for_distance(novosibirsk))

    def test_coastal_and_crimea_cases_follow_actual_polygon(self):
        kerch = bd.distance_to_border_km(45.3562, 36.47, self.segments)
        sevastopol = bd.distance_to_border_km(44.5991, 33.4882, self.segments)
        vladivostok = bd.distance_to_border_km(43.1155, 131.8855, self.segments)
        self.assertEqual("0-100", bd.zone_for_distance(kerch))
        self.assertEqual("100-500", bd.zone_for_distance(sevastopol))
        self.assertTrue(0.0 < kerch < 100.0)
        self.assertEqual(">1000", bd.zone_for_distance(vladivostok))

    def test_zone_boundaries(self):
        self.assertEqual("0-100", bd.zone_for_distance(0.0))
        self.assertEqual("0-100", bd.zone_for_distance(100.0))
        self.assertEqual("100-500", bd.zone_for_distance(100.01))
        self.assertEqual("100-500", bd.zone_for_distance(500.0))
        self.assertEqual("500-1000", bd.zone_for_distance(500.01))
        self.assertEqual("500-1000", bd.zone_for_distance(1000.0))
        self.assertEqual(">1000", bd.zone_for_distance(1000.01))

    def test_boundary_compile_is_cached_and_reused(self):
        cache = Path(__file__).resolve().parents[1] / ".tooling" / "border-cache-test.json"
        cache.unlink(missing_ok=True)
        try:
            first = bd.load_boundary(cache_path=cache)
            self.assertTrue(cache.exists())
            raw = json.loads(cache.read_text(encoding="utf-8"))
            self.assertEqual(len(first), len(raw["segments"]))
            self.assertEqual("ODbL (OpenStreetMap)", raw["license"])
            mtime = cache.stat().st_mtime_ns
            second = bd.load_boundary(cache_path=cache)
            self.assertEqual(first, second)
            self.assertEqual(mtime, cache.stat().st_mtime_ns, "повторный запуск не пересобирает кеш")
        finally:
            cache.unlink(missing_ok=True)

    def test_enrichment_adds_fields_only_to_events_and_keeps_input(self):
        events = [
            {"region_code": "RU-BEL", "place": "Белгород", "corroboration": {"types": ["primary"], "strength": "none"}},
            {"region_code": "RU-NVS", "place": None, "corroboration": {"types": ["primary"], "strength": "none"}},
        ]
        before = [dict(e) for e in events]
        enriched = bd.enrich_events_with_border(
            events, segments=self.segments,
            city_points={"белгород": (50.5956, 36.5873)},
            region_centroids={"RU-NVS": (55.0288, 82.9227)},
        )
        self.assertEqual(before, events, "исходные события не мутируются")
        self.assertEqual("0-100", enriched[0]["border_zone"])
        self.assertIsInstance(enriched[0]["border_distance_km"], (int, float))
        self.assertEqual(">1000", enriched[1]["border_zone"])
        self.assertEqual("RU-BEL", enriched[0]["region_code"])

    def test_old_snapshot_without_border_fields_stays_valid(self):
        old = {
            "schema_version": 2,
            "generated_at": "2026-12-27T00:00:00Z",
            "events": [{"corroboration": {"types": ["primary"], "strength": "none"}}],
            "r_signals": [{"id": "early-1"}],
            "stats": {},
        }
        self.assertEqual([], corr.validate_snapshot_v2(old))
        self.assertNotIn("border_zone", old["events"][0])
        self.assertNotIn("border_zone", old["r_signals"][0])


if __name__ == "__main__":
    unittest.main()
