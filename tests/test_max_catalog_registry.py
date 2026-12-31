"""ТЗ-4: candidates_max.json — черновой реестр без подключений и волн."""
from __future__ import annotations
from collections import Counter
import json
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]


class MaxCandidatesRegistryTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.doc = json.loads((ROOT / "candidates_max.json").read_text(encoding="utf-8"))
        cls.meta = cls.doc["meta"]
        cls.candidates = cls.doc["candidates"]

    def test_status_is_draft_registry_only(self):
        self.assertIn("ЧЕРНОВИК", self.meta["status"])
        self.assertIn("НЕТ", self.meta["status"])
        self.assertIn("не полный обход", self.meta["scope"].lower())
        for c in self.candidates:
            self.assertTrue(c["draft_only"])
            self.assertFalse(c["enabled"])
            self.assertFalse(c["monitoring_connected"])
            self.assertIn(c["class"], set("ABCD"))
            self.assertNotIn("subscribed", c)

    def test_counts_self_consistent_and_reported(self):
        by = Counter(c["class"] for c in self.candidates)
        self.assertEqual(dict(self.meta["counts"]["by_class"]), dict(by))
        self.assertEqual(583, self.meta["counts"]["candidates_total"])
        self.assertEqual({"A": 312, "B": 16, "C": 245, "D": 10}, dict(by))
        self.assertEqual(len(self.candidates), sum(v["total"] for v in self.meta["by_region"].values()))
        for r, v in self.meta["by_region"].items():
            self.assertEqual(v["total"], sum(v[k] for k in "ABCD"), r)
            self.assertEqual(v["total"], sum(1 for c in self.candidates if (c.get("region") or "РЕГИОН_НЕ_УКАЗАН_КАТАЛОГОМ") == r), r)
        self.assertEqual(88, self.meta["counts"]["candidate_regions"])
        self.assertEqual(12, self.meta["counts"]["candidates_without_region"])
        self.assertEqual(312, sum(self.meta["counts"]["class_a_subtypes"].values()))

    def test_handle_dedup_between_catalogs_and_unique_ids(self):
        ids = [c["candidate_id"] for c in self.candidates]
        self.assertEqual(len(ids), len(set(ids)))
        handles = [c["handle"].lower() for c in self.candidates if c.get("handle")]
        self.assertEqual(len(handles), len(set(handles)), "один хэндл — одна строка после межкаталожного дедупа")
        for c in self.candidates:
            if c.get("handle"):
                self.assertTrue(c["handle"].startswith("@"))
                self.assertTrue(c["url"].startswith("https://max.ru/"))
                self.assertTrue(all(e["catalog"] in {"mydash", "tapbox", "maxbook", "maxgate"} for e in c["catalog_evidence"]))
                self.assertTrue(any("handle" in e or "audience" in e for e in c["catalog_evidence"]))
            else:
                self.assertTrue(c["url"].startswith("https://maxgate.io/catalog/channel/"))
                self.assertEqual("maxgate", c["catalogs"][0])
                self.assertEqual(1, len(c["catalogs"]))

    def test_required_fields_and_platform(self):
        for c in self.candidates:
            for k in ("name", "url", "handle", "region", "region_code", "city", "audience", "topic", "officiality_signals", "platform", "class", "class_rule", "confidence", "catalogs", "catalog_evidence"):
                self.assertIn(k, c)
            self.assertEqual("MAX", c["platform"])
            self.assertTrue(c["name"])
            self.assertTrue(c["url"])
            self.assertIsInstance(c["officiality_signals"], list)
            self.assertIn("NOT verified", c["officiality_status"])
            self.assertIn(c["confidence"], ("high", "medium", "low"))

    def test_catalog_coverage_reports_real_first_page_scope(self):
        cov = self.meta["catalog_coverage"]
        self.assertEqual(89, cov["mydash"]["pages_parsed"])
        self.assertEqual(87, cov["tapbox"]["pages_parsed"])
        self.assertEqual(155, cov["maxbook"]["pages_parsed"])
        self.assertEqual(5, cov["maxgate"]["pages_parsed"])
        self.assertEqual(10044, self.meta["counts"]["cards_observed_total"])
        self.assertEqual(8291, self.meta["counts"]["unique_channels_after_handle_dedup"])
        for cat in ("mydash", "tapbox", "maxbook", "maxgate"):
            self.assertGreater(cov[cat]["cards_observed"], 0, cat)
            self.assertGreater(cov[cat]["unique_keys"], 0, cat)
        city = self.meta["city_layer_coverage"]
        self.assertEqual(155, city["maxbook_catalog_cities"])
        self.assertEqual(101, city["maxbook_cities_with_any_candidate"])
        self.assertEqual(101, city["cities_with_any_candidate"])

    def test_named_examples_and_draft_confidence(self):
        by_handle = {c.get("handle"): c for c in self.candidates if c.get("handle")}
        self.assertEqual("B", by_handle["@BelgorodDRONE"]["class"])
        self.assertEqual("B", by_handle["@CHUrazovo"]["class"])
        self.assertEqual("B", by_handle["@locatorru"]["class"])
        self.assertEqual("B", by_handle["@Info_bpla_Shebekino"]["class"])
        self.assertEqual("D", by_handle["@RDFradar"]["class"])
        self.assertEqual("D", by_handle["@radarb31"]["class"])
        self.assertIn("НЕ обвинение", by_handle["@RDFradar"]["risk_basis"])
        a = [c for c in self.candidates if c["class"] == "A"]
        self.assertTrue(any(c["class_rule"] == "official_emergency_or_authority_in_name" and "РСЧС" in c["name"] for c in a))
        self.assertTrue(any("губернатор" in (c.get("description_excerpt") or "").lower() or c.get("class_subtype") == "regional_head" for c in a))
        # Черновой фильтр обязан быть осторожнее: школы/общие новости без миссии оповещения не A и не C.
        self.assertFalse([c for c in a if c.get("topic") in ("Школы и детсады", "Образование", "Курсы и гайды")])
        names_c = {c["name"] for c in self.candidates if c["class"] == "C"}
        for generic in ("Барнаул", "Архангельск", "Астрахань", "Белгород ✓"):
            self.assertNotIn(generic, names_c)

    def test_region_names_are_canonical_and_unknown_is_honest(self):
        geo = json.loads((ROOT / "app/src/main/assets/regions.json").read_text(encoding="utf-8"))
        allowed = {f["properties"]["name"] for f in geo["features"]}
        for c in self.candidates:
            if c["region"]:
                self.assertIn(c["region"], allowed)
            else:
                self.assertIsNone(c["region_code"])
        regions = {c["region"] for c in self.candidates if c["region"]}
        self.assertEqual(88, len(regions))
        self.assertNotIn("Республика Бурятия", regions)


if __name__ == "__main__":
    unittest.main()
