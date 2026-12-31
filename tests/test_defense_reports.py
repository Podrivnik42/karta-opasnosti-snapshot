"""ТЗ-5: сущности сводок, реальные фикстуры 27–28.12 и правила честности."""
from __future__ import annotations
from datetime import timedelta, timezone
import json
from pathlib import Path
import unittest

import defense_reports as dr

ROOT = Path(__file__).resolve().parents[1]
FIX = ROOT / "fixtures/tz5-reports"


class RealFixtureTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.index = json.loads((FIX / "index.json").read_text(encoding="utf-8"))
        cls.docs = {p.stem: json.loads(p.read_text(encoding="utf-8")) for p in FIX.glob("*_report_*.json")}

    def test_index_is_verified_manual_and_has_four_plus_four(self):
        self.assertEqual("верифицировано вручную", self.index["verification"])
        self.assertEqual({"posts": 8, "daily_defense_report": 4, "enemy_damage_report": 4}, self.index["counts"])
        for p in (FIX / "index.json", FIX / "source_posts_2026-12-27_28.json"):
            self.assertNotIn("синтет", p.read_text(encoding="utf-8").lower())

    def test_real_daily_defense_reports_have_explicit_slices_and_exact_totals(self):
        got = {}
        for name, d in self.docs.items():
            if d["entity_type"] != "daily_defense_report":
                continue
            pid = d["source"]["url"].rsplit("/", 1)[-1]
            got[pid] = (d["slice"], d["destroyed"][0]["count"])
            self.assertEqual("official_mod", d["source"]["source_group"])
            self.assertEqual("верифицировано вручную", d["source"]["verification"])
            self.assertEqual(dr.SLICE_LABELS[d["slice"]], d["slice_label"])
            self.assertTrue(d["published_at"].endswith("+03:00"))
            self.assertTrue(d["published_at_utc"].endswith("+00:00"))
            self.assertEqual([], d["suppressed_ew"])
            self.assertEqual([], d["regional_counts"])
        self.assertEqual({"70314": ("night", 153), "70336": ("day", 16), "70347": ("night", 198), "70360": ("day", 29)}, got)
        # Four independent records; no aggregate 396 and no invented "day_total".
        self.assertEqual(4, len(got))
        self.assertNotIn("day_total", [v[0] for v in got.values()])

    def test_listed_regions_are_not_numeric_regional_breakdown(self):
        expected = {"70314": 9, "70336": 3, "70347": 9, "70360": 2}
        for d in self.docs.values():
            if d["entity_type"] != "daily_defense_report":
                continue
            pid = d["source"]["url"].rsplit("/", 1)[-1]
            self.assertEqual(expected[pid], len(d["mentioned_regions"]))
            self.assertEqual([], d["regional_counts"])
            for row in d["reconciliation"]:
                self.assertEqual(row["total"], row["without_regional_attribution"])
                self.assertEqual(0, row["regional_sum"])
                self.assertEqual(f"без региональной привязки: {row['total']}", row["unattributed_label"])
            for m in d["mentioned_regions"]:
                self.assertIsInstance(m["region_code"], str)

    def test_real_mo_times_are_publication_msk_with_utc_and_local_display(self):
        d = self.docs["daily_defense_report_70314"]
        self.assertEqual("2026-12-27T08:37:10+03:00", d["published_at"])
        self.assertEqual("2026-12-27T05:37:10+00:00", d["published_at_utc"])
        self.assertEqual("2026-12-27T12:37:10+07:00", dr.local_display_time(d["published_at"], timezone(timedelta(hours=7))))
        for doc in self.docs.values():
            self.assertEqual("device_local", doc["display_timezone"])
            self.assertEqual("Europe/Moscow", doc["publication_timezone"])

    def test_real_strikes_target_counts_periods_and_all_fields(self):
        expected = {"70315": (6, "night"), "70334": (2, None), "70346": (8, None), "70355": (2, None)}
        for pid, (n, period) in expected.items():
            d = self.docs[f"enemy_damage_report_{pid}"]
            self.assertEqual("enemy_damage_report", d["entity_type"])
            self.assertEqual(n, d["derived_target_count"])
            self.assertEqual(n, len(d["targets"]))
            self.assertEqual(period, d["period"])
            self.assertEqual("official_mod", d["source"]["source_group"])
            self.assertNotIn("военкор", d["source"]["source_group"])
            for t in d["targets"]:
                for k in ("category", "geography", "time", "source", "description"):
                    self.assertIn(k, t)
                self.assertEqual("publication", t["time"]["basis"])
                self.assertEqual(d["source"]["published_at"], t["time"]["published_at"])
                self.assertEqual(d["source"]["url"], t["source"]["url"])
                if t["geography"] is not None:
                    self.assertIsNone(t["geography"]["coordinates"])
                    self.assertIn("координаты не выдумываются", t["geography"]["coordinates_note"])
            self.assertIn("derived_note", d)

    def test_real_strike_categories_and_geography_examples(self):
        d = self.docs["enemy_damage_report_70315"]
        self.assertEqual([1, 4, 1], [sum(t["category"] == c for t in d["targets"]) for c in ("industrial_enterprise", "energy_infrastructure", "maritime_target")])
        self.assertIn("Запорожье", d["targets"][0]["geography"]["settlements"])
        self.assertEqual(["Тернопольская область"], d["targets"][1]["geography"]["regions"])
        self.assertIn("Черного моря", d["targets"][5]["geography"]["water_areas"])
        self.assertIn("26 км", d["targets"][5]["geography"]["relative_location"])
        d2 = self.docs["enemy_damage_report_70346"]
        cats = sorted(t["category"] for t in d2["targets"])
        self.assertEqual(["energy_infrastructure"] * 3 + ["gas_infrastructure", "maritime_target", "port_infrastructure", "rail_infrastructure", "transport_infrastructure"], cats)
        self.assertTrue(any(t["category"] == "port_infrastructure" and t["geography"]["ports"] == ["Измаил"] for t in d2["targets"]))

    def test_real_fixtures_contain_no_invented_missiles_ew_or_day_total(self):
        for d in self.docs.values():
            if d["entity_type"] == "daily_defense_report":
                self.assertEqual({"uav_aircraft"}, {x["target_type"] for x in d["destroyed"]})
                self.assertEqual([], d["suppressed_ew"])
                self.assertNotEqual("day_total", d["slice"])

    def test_fixture_roundtrip_matches_parser(self):
        posts = json.loads((FIX / "source_posts_2026-12-27_28.json").read_text(encoding="utf-8"))["posts"]
        for p in posts:
            got = dr.parse_mod_post({**p, "datetime": p["datetime_utc"]}).to_dict()
            pid = p["id"]
            entity = "daily_defense_report" if got["entity_type"] == "daily_defense_report" else "enemy_damage_report"
            self.assertEqual(got, self.docs[f"{entity}_{pid}"])

    def test_schema_top_level_keys_match_entity_output(self):
        for entity in ("daily_defense_report", "enemy_damage_report"):
            schema = json.loads((ROOT / f"schemas/{entity}.schema.json").read_text(encoding="utf-8"))
            example = next(d for d in self.docs.values() if d["entity_type"] == entity)
            self.assertEqual(set(schema["properties"]), set(example), entity)
            self.assertTrue(set(schema["required"]) <= set(example), entity)
            self.assertFalse(schema["additionalProperties"])
            self.assertEqual(entity, schema["properties"]["entity_type"]["const"])
            # nested source fields are declared too
            self.assertEqual(set(schema["$defs"]["sourceRef"]["properties"]), set(example["source"]))


class ParserRulesSyntheticTest(unittest.TestCase):
    """Синтетические тексты только для ветвей, отсутствующих в реальных коротких сводках."""

    def post(self, text, pid=90001):
        return {"id": pid, "datetime": "2026-12-28T18:00:00+00:00", "text": text}

    def test_day_total_is_its_own_record_never_sum_of_night_and_day(self):
        text = "⚡️ За прошедшие сутки дежурными силами ПВО уничтожены 11 украинских беспилотных летательных аппаратов самолетного типа над территорией Белгородской области. Минобороны России"
        r = dr.parse_daily_defense_report(self.post(text))
        self.assertEqual("day_total", r.slice)
        self.assertEqual("сутки", dr.SLICE_LABELS[r.slice])
        self.assertEqual(11, r.destroyed[0]["count"])
        self.assertIsNone(dr._slice_from_text("В течение прошедшей ночи уничтожено 3 БПЛА; в течение дня уничтожено 2 БПЛА"))

    def test_missiles_by_type_and_ew_are_separate_buckets(self):
        text = "⚡️ В течение прошедшей ночи дежурными силами ПВО перехвачены и уничтожены 3 крылатые ракеты «Калибр» и 10 беспилотных летательных аппаратов самолетного типа; кроме того, средствами РЭБ подавлены 7 беспилотных летательных аппаратов. Минобороны России"
        r = dr.parse_daily_defense_report(self.post(text))
        destroyed = {(x["target_type"], x["count"]) for x in r.destroyed}
        suppressed = {(x["target_type"], x["count"]) for x in r.suppressed_ew}
        self.assertEqual({("cruise_missile", 3), ("uav_aircraft", 10)}, destroyed)
        self.assertEqual({("uav_other", 7)}, suppressed)
        rec = {(x["outcome"], x["target_type"]): x["total"] for x in r.reconciliation()}
        self.assertEqual(3, rec[("destroyed", "cruise_missile")])
        self.assertEqual(10, rec[("destroyed", "uav_aircraft")])
        self.assertEqual(7, rec[("suppressed_ew", "uav_other")])
        self.assertNotIn(("destroyed", "suppressed_ew"), rec)

    def test_ballistic_cruise_and_guided_bombs_not_collapsed_to_one_type(self):
        text = "⚡️ В течение дня дежурными силами ПВО уничтожены 2 баллистические ракеты, 1 крылатая ракета и 4 управляемых авиационных бомбы. Минобороны России"
        r = dr.parse_daily_defense_report(self.post(text))
        got = {x["target_type"]: x["count"] for x in r.destroyed}
        self.assertEqual({"ballistic_missile": 2, "cruise_missile": 1, "guided_aviation_bomb": 4}, got)

    def test_regional_rows_only_direct_numbers_and_remainder_computed(self):
        destroyed = [{"target_type": "uav_aircraft", "target_label": "БПЛА самолётного типа", "count": 10, "source_quotes": ["уничтожено 10 БПЛА"]}]
        suppressed = [{"target_type": "uav_aircraft", "target_label": "БПЛА самолётного типа", "count": 2, "source_quotes": ["подавлено 2 БПЛА"]}]
        regional = [
            {"region": "Белгородская область", "region_code": "RU-BEL", "outcome": "destroyed", "target_type": "uav_aircraft", "count": 4, "source_quote": "Белгородская область — 4"},
            {"region": "Курская область", "region_code": "RU-KRS", "outcome": "destroyed", "target_type": "uav_aircraft", "count": 3, "source_quote": "Курская область — 3"},
            {"region": "Белгородская область", "region_code": "RU-BEL", "outcome": "suppressed_ew", "target_type": "uav_aircraft", "count": 1, "source_quote": "РЭБ Белгородская область — 1"},
        ]
        src = dr.SourceRef("mod_russia", "Минобороны России", "official", "official_mod", "https://t.me/mod_russia/90001", "2026-12-28T21:00:00+03:00", "2026-12-28T18:00:00+00:00")
        r = dr.DailyDefenseReport("daily_defense_report:mod_russia:90001", src, "day_total", destroyed, suppressed, regional, [], [], "текст")
        rec = {(x["outcome"], x["target_type"]): x for x in r.reconciliation()}
        self.assertEqual((10, 7, 3), (rec[("destroyed", "uav_aircraft")]["total"], rec[("destroyed", "uav_aircraft")]["regional_sum"], rec[("destroyed", "uav_aircraft")]["without_regional_attribution"]))
        self.assertEqual((2, 1, 1), (rec[("suppressed_ew", "uav_aircraft")]["total"], rec[("suppressed_ew", "uav_aircraft")]["regional_sum"], rec[("suppressed_ew", "uav_aircraft")]["without_regional_attribution"]))

    def test_region_sum_over_total_or_without_total_is_rejected(self):
        src = dr.SourceRef("mod_russia", "Минобороны России", "official", "official_mod", "https://t.me/mod_russia/90001", "2026-12-28T21:00:00+03:00", "2026-12-28T18:00:00+00:00")
        total = [{"target_type": "uav_aircraft", "target_label": "БПЛА самолётного типа", "count": 3, "source_quotes": ["3"]}]
        bad = [{"region": "Курская область", "outcome": "destroyed", "target_type": "uav_aircraft", "count": 4, "source_quote": "4"}]
        with self.assertRaises(dr.ReportValidationError):
            dr.DailyDefenseReport("r", src, "day", total, [], bad, [], [], "t")
        no_total = [{"region": "Курская область", "outcome": "suppressed_ew", "target_type": "uav_aircraft", "count": 1, "source_quote": "1"}]
        with self.assertRaises(dr.ReportValidationError):
            dr.DailyDefenseReport("r", src, "day", total, [], no_total, [], [], "t")

    def test_strike_target_keeps_category_geo_time_source_and_does_not_geocode(self):
        text = "❗️ Сегодня ночью Вооруженными Силами Российской Федерации нанесены удары беспилотными летательными аппаратами по объектам энергетической инфраструктуры Украины. 💥 В результате ударов поражена электроподстанция 330 кВ в г. Ковеле, Волынской области. 🔹 Минобороны России"
        r = dr.parse_enemy_damage_report(self.post(text))
        self.assertEqual("night", r.period)
        self.assertEqual(1, len(r.targets))
        t = r.targets[0]
        self.assertEqual("energy_infrastructure", t["category"])
        self.assertEqual("Ковеле", t["geography"]["settlements"][0])
        self.assertIn("Волынская область", t["geography"]["regions"])
        self.assertIsNone(t["geography"]["coordinates"])
        self.assertEqual("publication", t["time"]["basis"])
        self.assertEqual("official_mod", t["source"]["source_group"])


if __name__ == "__main__":
    unittest.main()
