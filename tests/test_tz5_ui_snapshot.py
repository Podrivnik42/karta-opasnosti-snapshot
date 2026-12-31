import json
from pathlib import Path
import unittest

import defense_reports

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "ui/src/main/resources"


class Tz5UiSnapshotTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.data = json.loads((RES / "tz5_reports.json").read_text(encoding="utf-8"))
        cls.lex = json.loads((RES / "tz5_lexicon.json").read_text(encoding="utf-8"))

    def render(self, key, **values):
        text = self.lex["templates"][key]
        for name, value in values.items():
            text = text.replace("{" + name + "}", str(value))
        return text

    def test_snapshot_contains_all_verified_entities_and_targets(self):
        self.assertEqual(self.data["schema"], "tz5.ui.v1")
        self.assertEqual(len(self.data["daily_defense_reports"]), 4)
        self.assertEqual(len(self.data["enemy_damage_reports"]), 4)
        self.assertEqual(sum(len(r["targets"]) for r in self.data["enemy_damage_reports"]), 18)
        self.assertEqual(self.data["generated_for"], "2026-12-29")

    def test_slices_are_explicit_and_never_summed(self):
        rows = self.data["daily_defense_reports"]
        self.assertEqual([r["slice"] for r in rows], ["night", "day", "night", "day"])
        self.assertTrue(all(r["slice"] in ("night", "day") for r in rows))
        self.assertNotIn("day_total", [r["slice"] for r in rows])
        for r in rows:
            for item in r["destroyed"]:
                self.assertEqual(self.lex["target_labels"][item["target_type"]], item["target_label"])

    def test_ew_is_a_separate_bucket(self):
        for r in self.data["daily_defense_reports"]:
            self.assertIsInstance(r["destroyed"], list)
            self.assertIsInstance(r["suppressed_ew"], list)
        # В реальных коротких сводках РЭБ не указано; отдельная ветка проверена серверными тестами.
        self.assertTrue(all(r["suppressed_ew"] == [] for r in self.data["daily_defense_reports"]))

    def test_regional_rows_are_bounded_by_mo_total_and_have_unattributed_remainder(self):
        for r in self.data["daily_defense_reports"]:
            for row in r["reconciliation"]:
                self.assertLessEqual(row["regional_sum"], row["total"])
                self.assertEqual(row["without_regional_attribution"], row["total"] - row["regional_sum"])
                self.assertEqual(
                    row["unattributed_label"],
                    self.render("without_regional", count=row["without_regional_attribution"]),
                )
        first = self.data["daily_defense_reports"][0]
        self.assertEqual(first["reconciliation"][0]["unattributed_label"], "без региональной привязки: 153")

    def test_all_horizons_start_on_launch_date_and_use_only_explicit_mo_day_totals(self):
        hs = self.data["horizons"]
        self.assertEqual([h["key"] for h in hs], ["day", "week", "month", "quarter", "year"])
        self.assertEqual([h["period"] for h in hs], [
            "29.12.2026", "29.12.2026–04.01.2027", "29.12.2026–27.01.2027",
            "29.12.2026–28.03.2027", "29.12.2026–28.12.2027",
        ])
        for h in hs:
            self.assertEqual(h["source_name"], "Минобороны России")
            self.assertEqual(h["reports_count"], 0)
            self.assertEqual(h["destroyed"], [])
            self.assertEqual(h["suppressed_ew"], [])
        self.assertEqual(self.lex["notes"]["accumulated_from"], "данные накоплены с 29.12")
        self.assertEqual(self.lex["horizon_labels"]["day"], "сутки")

    def test_exact_owner_tts_and_feed_formulas_come_from_lexicon(self):
        phrase1 = self.render("air_defense_destroyed", period="сутки", count=335, unit="БПЛА")
        phrase2 = self.render("strikes_districts", count=143)
        self.assertEqual(phrase1, "За сутки ПВО уничтожила 335 БПЛА")
        self.assertEqual(phrase2, "Поражены объекты в 143 районах")
        self.assertIn("{period}", self.lex["templates"]["air_defense_destroyed"])
        self.assertIn("{count}", self.lex["templates"]["strikes_districts"])

    def test_real_night_and_day_rows_render_without_mixing(self):
        by_slice = {}
        for r in self.data["daily_defense_reports"]:
            by_slice.setdefault(r["slice"], []).append(r)
        self.assertEqual([r["destroyed"][0]["count"] for r in by_slice["night"]], [153, 198])
        self.assertEqual([r["destroyed"][0]["count"] for r in by_slice["day"]], [16, 29])
        self.assertEqual(
            self.render("air_defense_destroyed", period=self.lex["slice_labels"]["night"], count=198, unit="БПЛА"),
            "За ночь ПВО уничтожила 198 БПЛА",
        )
        self.assertEqual(
            self.render("air_defense_destroyed", period=self.lex["slice_labels"]["day"], count=29, unit="БПЛА"),
            "За день ПВО уничтожила 29 БПЛА",
        )
        self.assertNotIn(335, [r["destroyed"][0]["count"] for r in self.data["daily_defense_reports"]])

    def test_target_coordinates_are_null_and_geography_is_only_explicit(self):
        for report in self.data["enemy_damage_reports"]:
            for target in report["targets"]:
                geo = target["geography"]
                if geo is not None:
                    self.assertIsNone(geo["coordinates"])
                self.assertEqual(set(target), {
                    "target_id", "category", "category_label", "object_type", "description",
                    "geography", "time", "source",
                })
                self.assertEqual(target["category_label"], self.lex["category_labels"][target["category"]])
                self.assertEqual(target["source"]["source_group"], "official_mod")
                self.assertEqual(target["time"]["basis"], "publication")

    def test_enemy_context_is_honest_and_liberated_are_sourced(self):
        ctx = self.data["enemy_context"]
        self.assertIsNone(ctx["scale_districts"])
        self.assertIsNone(ctx["cumulative_losses"])
        self.assertEqual(ctx["group_losses"], [])
        self.assertEqual([x["name"] for x in ctx["liberated_settlements"]], ["Святогоровка", "Боковое", "Урицкое"])
        for x in ctx["liberated_settlements"]:
            self.assertTrue(x["source_url"].startswith("https://t.me/mod_russia/70"))
            self.assertTrue(x["published_at"].endswith("+03:00"))
            self.assertEqual(x["source_name"], "Минобороны России")
            self.assertTrue(x["quote"])

    def test_lexicon_target_and_category_sets_cover_server_dictionaries(self):
        self.assertEqual(set(self.lex["target_labels"]), set(defense_reports.TARGET_LABELS))
        self.assertEqual(set(self.lex["category_labels"]), set(defense_reports.CATEGORY_LABELS))
        self.assertEqual(set(self.lex["slice_labels"]), set(defense_reports.SLICE_LABELS))
        for k, v in defense_reports.TARGET_LABELS.items():
            self.assertEqual(self.lex["target_labels"][k], v)


if __name__ == "__main__":
    unittest.main()
