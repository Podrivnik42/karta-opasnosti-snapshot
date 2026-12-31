"""TZ-EVENING-FINAL-1540: РХБ-парсер, дедуп post_id и честная пустота."""
from __future__ import annotations

import json
from pathlib import Path
import unittest

from astronomical_slices import attach_chip_entities
from rhb_reports import RHB_LINE_RE, build_rhb_report, extract_rhb_entries

ROOT = Path(__file__).resolve().parents[1]
REAL_27_31 = ROOT / "tests/fixtures/mod_russia_2026-12-27_31_posts.json"


class RhbParserTest(unittest.TestCase):
    def test_real_mo_summaries_27_31_have_no_rhb_lines_and_do_not_invent_data(self):
        data = json.loads(REAL_27_31.read_text(encoding="utf-8"))
        posts = data["posts"]
        self.assertGreaterEqual(len(posts), 100)
        self.assertTrue(all(p.get("id") and p.get("datetime") and p.get("text") for p in posts))
        self.assertEqual([], [p["id"] for p in posts if RHB_LINE_RE.search(p["text"])])
        self.assertIsNone(build_rhb_report(posts, source_name="Минобороны России"))

    def test_parses_explicit_normal_and_not_normal_lines(self):
        posts = [
            {"id": 101, "datetime": "2026-12-27T05:00:00+00:00",
             "text": "Оперативная сводка.\nРХБ обстановка: нормальная."},
            {"id": 102, "datetime": "2026-12-27T15:00:00+00:00",
             "text": "Радиационная, химическая и биологическая обстановка – не нормальная."},
        ]
        entries = extract_rhb_entries(posts, source_name="Минобороны России")
        self.assertEqual([("101", "27.12.2026 08:00", "утро 27.12", "нормальная"),
                          ("102", "27.12.2026 18:00", "вечер 27.12", "не нормальная")],
                         [(e["post_id"], e["source_time"], e["slice"], e["status"]) for e in entries])
        report = build_rhb_report(posts, source_name="Минобороны России")
        self.assertEqual("27.12.2026 18:00", report["source_time"])
        self.assertEqual("не нормальная", report["status"])
        self.assertEqual("Минобороны России", report["source_name"])
        self.assertIn("не нормальная", report["quote"])
        self.assertEqual(["утро 27.12", "вечер 27.12"], [h["slice"] for h in report["history"]])
        self.assertEqual(["нормальная", "не нормальная"], [h["status"] for h in report["history"]])

    def test_dedup_by_post_id_keeps_one_history_entry(self):
        post = {"id": 777, "datetime": "2026-12-28T06:00:00+00:00",
                "text": "РХБ обстановка: нормальная."}
        report = build_rhb_report([post, dict(post), dict(post)], source_name="Канал")
        self.assertIsNotNone(report)
        self.assertEqual(1, len(report["history"]))
        self.assertEqual("28.12.2026 09:00", report["source_time"])

    def test_non_rhb_mentions_are_not_status_lines(self):
        posts = [
            {"id": 1, "datetime": "2026-12-29T06:00:00+00:00",
             "text": "Войска РХБ защиты отработали задачи."},
            {"id": 2, "datetime": "2026-12-29T07:00:00+00:00",
             "text": "Радиационная, химическая и биологическая защита — учебный центр."},
            {"id": 3, "datetime": "2026-12-29T08:00:00+00:00",
             "text": "Обстановка нормальная."},
        ]
        self.assertIsNone(build_rhb_report(posts, source_name="Канал"))

    def test_attach_chip_entities_passes_report_or_none(self):
        report = {"source_time": "29.12.2026 09:00", "source_name": "Канал",
                  "status": "нормальная", "quote": "РХБ обстановка: нормальная.",
                  "history": []}
        self.assertEqual(report, attach_chip_entities({"schema_version": 2}, rhb_report=report)["rhb_report"])
        self.assertIsNone(attach_chip_entities({"schema_version": 2})["rhb_report"])


if __name__ == "__main__":
    unittest.main()
