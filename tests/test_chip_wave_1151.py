"""TZ-CHIP-WAVE-1151: liberated-парсер по живым постам без хардкодов."""
from __future__ import annotations

from datetime import datetime, timezone
import importlib.util
import json
from pathlib import Path
import tempfile
import unittest

import mod_reports_refresh as mr

ROOT = Path(__file__).resolve().parents[1]
FIX30 = ROOT / "tests/fixtures/mod_russia_2026-12-30_posts.json"
FIX48 = ROOT / "tests/fixtures/mod_russia_2026-12-31_posts_48h.json"
CACHE = ROOT / ".tooling/mod-russia-cache-fresh/posts.json"
BASE = ROOT / "ui/src/main/resources/tz5_reports.json"
NOW = datetime(2026, 12, 31, 5, 20, tzinfo=timezone.utc)


def posts_from(path: Path) -> list[dict]:
    raw = json.loads(path.read_text(encoding="utf-8-sig"))
    return raw.get("posts", []) if isinstance(raw, dict) else raw


class LiberatedParserTest(unittest.TestCase):
    def test_70396_control_is_preserved_verbatim_and_70412_summary_not_duplicated(self):
        posts = posts_from(FIX30)
        got = mr.extract_liberated_settlements(posts)
        self.assertEqual(1, len(got))
        item = got[0]
        self.assertEqual("Революционное", item["name"])
        self.assertEqual("Харьковская область", item["region"])
        self.assertEqual("Север", item["group"])
        self.assertEqual("2026-12-30T11:54:24+03:00", item["published_at"])
        self.assertEqual("https://t.me/mod_russia/70396", item["source_url"])
        self.assertEqual(
            "установили контроль над населенным пунктом Революционное в Харьковской области.",
            item["quote"],
        )

    def test_old_70354_and_70363_still_parse_without_hardcoded_ids(self):
        got = mr.extract_liberated_settlements(posts_from(CACHE))
        self.assertEqual(["Святогоровка", "Боковое", "Урицкое"], [x["name"] for x in got])
        self.assertEqual(["Донецкая Народная Республика"] * 3, [x["region"] for x in got])
        self.assertEqual([None, "Центр", "Центр"], [x["group"] for x in got])
        self.assertEqual(
            ["https://t.me/mod_russia/70354", "https://t.me/mod_russia/70363", "https://t.me/mod_russia/70363"],
            [x["source_url"] for x in got],
        )

    def test_related_patterns_singular_and_taken_control(self):
        posts = [
            {
                "id": 1, "datetime": "2026-12-30T10:00:00+00:00",
                "text": "Подразделения группировки «Запад» освободили населенный пункт Тестовое в Луганской Народной Республике.",
            },
            {
                "id": 2, "datetime": "2026-12-30T11:00:00+00:00",
                "text": "Подразделения группировки «Восток» взяли под контроль населенный пункт Примерное в Запорожской области.",
            },
        ]
        got = mr.extract_liberated_settlements(posts)
        self.assertEqual(
            [("Тестовое", "Луганская Народная Республика", "Запад"),
             ("Примерное", "Запорожская область", "Восток")],
            [(x["name"], x["region"], x["group"]) for x in got],
        )

    def test_live_code_has_no_post_ids_or_settlement_names(self):
        for path in (ROOT / "mod_reports_refresh.py", ROOT / ".tooling/build_tz5_ui_snapshot.py"):
            text = path.read_text(encoding="utf-8")
            for token in ("70354", "70363", "70396", "Святогоровка", "Боковое", "Урицкое", "Революционное"):
                self.assertNotIn(token, text, f"{path.name}: {token}")


class RefreshLiberatedTest(unittest.TestCase):
    def test_refresh_adds_70396_once_and_keeps_base_three(self):
        with tempfile.TemporaryDirectory() as td:
            path = Path(td) / "tz5_reports.json"
            res = mr.refresh_tz5_reports(
                path, posts=posts_from(FIX48), now=NOW, base_path=BASE,
                lexicon_path=ROOT / "ui/src/main/resources/tz5_lexicon.json",
            )
            self.assertTrue(res["ok"])
            self.assertEqual(8, res["daily"])
            self.assertEqual(6, res["enemy"])
            self.assertEqual(4, res["liberated"])
            self.assertEqual(1, res["added_liberated"])
            data = json.loads(path.read_text(encoding="utf-8"))
            got = data["enemy_context"]["liberated_settlements"]
            self.assertEqual(
                ["Святогоровка", "Боковое", "Урицкое", "Революционное"],
                [x["name"] for x in got],
            )
            self.assertEqual("2026-12-30T11:54:24+03:00", got[-1]["published_at"])
            self.assertEqual("установили контроль над населенным пунктом Революционное в Харьковской области.", got[-1]["quote"])
            self.assertIsNone(data["enemy_context"]["scale_districts"])
            self.assertIsNone(data["enemy_context"]["cumulative_losses"])
            self.assertEqual([], data["enemy_context"]["group_losses"])
            second = mr.refresh_tz5_reports(
                path, posts=posts_from(FIX48), now=NOW, base_path=BASE,
                lexicon_path=ROOT / "ui/src/main/resources/tz5_lexicon.json",
            )
            self.assertEqual(4, second["liberated"])
            self.assertEqual(0, second["added_liberated"])

    def test_static_builder_uses_parser_and_returns_three_old_entries(self):
        spec = importlib.util.spec_from_file_location(
            "build_tz5_ui_snapshot_wave", ROOT / ".tooling/build_tz5_ui_snapshot.py"
        )
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        ctx = module.build_enemy_context()
        self.assertEqual(["Святогоровка", "Боковое", "Урицкое"],
                         [x["name"] for x in ctx["liberated_settlements"]])
        self.assertIsNone(ctx["scale_districts"])
        self.assertIsNone(ctx["cumulative_losses"])
        self.assertEqual([], ctx["group_losses"])


if __name__ == "__main__":
    unittest.main()
