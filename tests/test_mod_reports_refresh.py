"""ТЗ-MO-REFRESH: 70408/70403 через существующий парсер и refresh без дублей."""
from __future__ import annotations

import copy
from datetime import datetime, timezone
import html
import io
import json
from pathlib import Path
import tempfile
import unittest

import defense_reports as dr
import mod_reports_refresh as mr
from astronomical_slices import astronomical_slice

ROOT = Path(__file__).resolve().parents[1]
FIX = ROOT / "tests/fixtures/mod_russia_2026-12-30_posts.json"
BASE = ROOT / "ui/src/main/resources/tz5_reports.json"
NOW = datetime(2026, 12, 31, 3, 20, tzinfo=timezone.utc)


class FreshPostParsingTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.fixture = json.loads(FIX.read_text(encoding="utf-8"))
        cls.by_id = {p["id"]: p for p in cls.fixture["posts"]}

    def test_70408_is_daily_day_19_uav_not_night_or_day_total(self):
        post = self.by_id[70408]
        self.assertEqual("2026-12-30T17:17:08+00:00", post["datetime"])
        report = dr.parse_mod_post(post)
        self.assertIsInstance(report, dr.DailyDefenseReport)
        self.assertEqual("day", report.slice)
        self.assertEqual(
            [{"target_type": "uav_aircraft", "target_label": "БПЛА самолётного типа",
              "count": 19, "source_quotes": report.destroyed[0]["source_quotes"]}],
            report.destroyed,
        )
        self.assertEqual([], report.suppressed_ew)
        self.assertEqual("daily_defense_report:mod_russia:70408", report.report_id)
        self.assertEqual("2026-12-30T20:17:08+03:00", report.source.published_at)

    def test_70403_is_enemy_damage_with_targets_and_no_invented_period(self):
        post = self.by_id[70403]
        report = dr.parse_mod_post(post)
        self.assertIsInstance(report, dr.EnemyDamageReport)
        self.assertEqual("enemy_damage_report:mod_russia:70403", report.report_id)
        self.assertGreaterEqual(len(report.targets), 2)
        self.assertIsNone(report.period)
        for target in report.targets:
            self.assertIsNone(target["geography"]["coordinates"] if target["geography"] else None)
        self.assertEqual("official_mod", report.source.source_group)

    def test_fixture_contains_both_real_posts_from_public_feed(self):
        self.assertEqual(20, self.fixture["count"])
        self.assertIn(70408, self.by_id)
        self.assertIn(70403, self.by_id)
        self.assertTrue(self.fixture["source"].startswith("https://t.me/s/mod_russia"))
        self.assertNotIn("синтет", json.dumps(self.fixture, ensure_ascii=False).lower())

    def test_html_parser_keeps_marker_on_own_line_for_existing_parser(self):
        raw = (
            '<div class="tgme_widget_message_wrap"><div class="tgme_widget_message" '
            'data-post="mod_russia/70403"><time datetime="2026-12-30T14:03:23+00:00"></time>'
            '<div class="tgme_widget_message_text">❗️<br/><i><b>▪️</b></i> '
            '<b>гидроэлектростанции</b> Каневская<br/><br/>конец</div></div></div>'
        )
        post = mr.parse_feed_html(raw)[0]
        self.assertIn("▪️", [line.strip() for line in post["text"].splitlines()])
        self.assertIn("гидроэлектростанции", post["text"])


class FeedFetchTest(unittest.TestCase):
    @staticmethod
    def message(pid, when, text="x"):
        return (
            f'<div class="tgme_widget_message_wrap"><div class="tgme_widget_message" '
            f'data-post="mod_russia/{pid}"><time datetime="{when}"></time>'
            f'<div class="tgme_widget_message_text">{html.escape(text)}</div></div></div>'
        )

    @classmethod
    def page(cls, posts):
        return "".join(cls.message(pid, when) for pid, when in posts)

    def test_48h_window_and_before_pagination(self):
        first = self.page([(70408, "2026-12-30T17:17:08+00:00"), (70403, "2026-12-30T14:03:23+00:00")])
        second = self.page([(70368, "2026-12-29T05:13:06+00:00"), (70360, "2026-12-28T17:06:39+00:00")])
        calls = []

        def opener(request, timeout=0):
            calls.append(request.full_url)
            return FakeResponse(first if len(calls) == 1 else second)

        posts, partial = mr.fetch_mod_russia_posts(
            now=NOW, max_pages=3, opener=opener, retries=1, retry_delay=0, pause_seconds=0
        )
        self.assertFalse(partial)
        self.assertEqual([70368, 70403, 70408], [p["id"] for p in posts])
        self.assertEqual(2, len(calls))
        self.assertEqual("https://t.me/s/mod_russia?before=70403", calls[1])

    def test_second_page_failure_returns_partial_first_page(self):
        first = self.page([(70408, "2026-12-30T17:17:08+00:00")])
        calls = []

        def opener(request, timeout=0):
            calls.append(request.full_url)
            if len(calls) == 1:
                return FakeResponse(first)
            raise OSError("reset by peer")

        posts, partial = mr.fetch_mod_russia_posts(
            now=NOW, max_pages=3, opener=opener, retries=1, retry_delay=0, pause_seconds=0
        )
        self.assertTrue(partial)
        self.assertEqual([70408], [p["id"] for p in posts])

    def test_first_page_failure_is_unavailable_not_empty_data(self):
        def opener(request, timeout=0):
            raise OSError("offline")

        with self.assertRaises(mr.ModFeedUnavailable):
            mr.fetch_mod_russia_posts(now=NOW, opener=opener, retries=1, retry_delay=0)


class RefreshLogicTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        fixture = json.loads(FIX.read_text(encoding="utf-8"))
        cls.by_id = {p["id"]: p for p in fixture["posts"]}

    def test_append_70408_and_70403_keeps_verified_fixture_and_no_duplicates(self):
        with tempfile.TemporaryDirectory() as td:
            path = Path(td) / "tz5_reports.json"
            res1 = mr.refresh_tz5_reports(path, posts=[self.by_id[70408]], now=NOW, base_path=BASE)
            self.assertTrue(res1["ok"])
            self.assertEqual((5, 4), (res1["daily"], res1["enemy"]))
            self.assertEqual((1, 0), (res1["added_daily"], res1["added_enemy"]))

            res2 = mr.refresh_tz5_reports(path, posts=[self.by_id[70403]], now=NOW, base_path=BASE)
            self.assertEqual((5, 5), (res2["daily"], res2["enemy"]))
            self.assertEqual((0, 1), (res2["added_daily"], res2["added_enemy"]))
            data = json.loads(path.read_text(encoding="utf-8"))
            self.assertEqual(5, len(data["daily_defense_reports"]))
            self.assertEqual(5, len(data["enemy_damage_reports"]))
            self.assertEqual(4, sum(r["report_id"].startswith("daily_defense_report:mod_russia:703") for r in data["daily_defense_reports"]))
            self.assertEqual(1, sum(r["report_id"] == "daily_defense_report:mod_russia:70408" for r in data["daily_defense_reports"]))
            self.assertEqual(1, sum(r["report_id"] == "enemy_damage_report:mod_russia:70403" for r in data["enemy_damage_reports"]))
            old = next(r for r in data["daily_defense_reports"] if r["report_id"].endswith(":70314"))
            fresh = next(r for r in data["daily_defense_reports"] if r["report_id"].endswith(":70408"))
            fresh_enemy = next(r for r in data["enemy_damage_reports"] if r["report_id"].endswith(":70403"))
            self.assertEqual("верифицировано вручную", old["source"]["verification"])
            self.assertEqual(mr.AUTO_VERIFICATION, fresh["source"]["verification"])
            self.assertEqual(mr.AUTO_VERIFICATION_NOTE, fresh["source"]["verification_note"])
            self.assertTrue(all(t["source"]["verification"] == mr.AUTO_VERIFICATION for t in fresh_enemy["targets"]))

            res3 = mr.refresh_tz5_reports(
                path, posts=[self.by_id[70408], self.by_id[70403]], now=NOW, base_path=BASE
            )
            self.assertEqual((5, 5), (res3["daily"], res3["enemy"]))
            self.assertEqual((0, 0), (res3["added_daily"], res3["added_enemy"]))
            self.assertEqual(2, res3["duplicates"])
            self.assertEqual(5, len(json.loads(path.read_text(encoding="utf-8"))["daily_defense_reports"]))

    def test_failure_keeps_bytes_and_logs_exactly_one_line(self):
        with tempfile.TemporaryDirectory() as td:
            path = Path(td) / "tz5_reports.json"
            mr.refresh_tz5_reports(path, posts=[self.by_id[70408]], now=NOW, base_path=BASE)
            before = path.read_bytes()

            def fail(**kwargs):
                raise mr.ModFeedUnavailable("HTTP 503")

            lines = []
            result = mr.refresh_tz5_reports(
                path, posts=None, now=NOW, feed_fetcher=fail, base_path=BASE, log=lines.append
            )
            self.assertFalse(result["ok"])
            self.assertFalse(result["written"])
            self.assertEqual(before, path.read_bytes())
            self.assertEqual(1, len(lines))
            self.assertIn("@mod_russia недоступен", lines[0])
            self.assertIn("сводки сохранены", lines[0])
            self.assertEqual(["tz5_reports.json"], [p.name for p in Path(td).iterdir()])

    def test_partial_feed_is_written(self):
        with tempfile.TemporaryDirectory() as td:
            path = Path(td) / "tz5_reports.json"
            mr.refresh_tz5_reports(path, posts=[self.by_id[70408]], now=NOW, base_path=BASE)

            def partial_feed(**kwargs):
                return [self.by_id[70403]], True

            result = mr.refresh_tz5_reports(
                path, posts=None, now=NOW, feed_fetcher=partial_feed, base_path=BASE
            )
            self.assertTrue(result["ok"])
            self.assertTrue(result["partial"])
            self.assertEqual(1, result["added_enemy"])
            data = json.loads(path.read_text(encoding="utf-8"))
            self.assertIn("enemy_damage_report:mod_russia:70403", [r["report_id"] for r in data["enemy_damage_reports"]])

    def test_real_fresh_70408_does_not_inflate_explicit_day_total_horizons(self):
        with tempfile.TemporaryDirectory() as td:
            path = Path(td) / "tz5_reports.json"
            result = mr.refresh_tz5_reports(path, posts=[self.by_id[70408]], now=NOW, base_path=BASE)
            self.assertTrue(result["ok"])
            data = json.loads(path.read_text(encoding="utf-8"))
            self.assertTrue(all(h["reports_count"] == 0 for h in data["horizons"]))
            self.assertEqual("2026-12-30", data["generated_for"])
            self.assertEqual("2026-12-29", data["feature_start"])

    def test_synthetic_day_total_from_fresh_70408_extends_horizons(self):
        post = copy.deepcopy(self.by_id[70408])
        post["text"] = post["text"].replace(
            "В течение дня, с 8.00 до 20.00 мск", "За прошедшие сутки"
        )
        parsed = dr.parse_mod_post(post)
        self.assertEqual("day_total", parsed.slice)
        with tempfile.TemporaryDirectory() as td:
            path = Path(td) / "tz5_reports.json"
            result = mr.refresh_tz5_reports(path, posts=[post], now=NOW, base_path=BASE)
            self.assertTrue(result["ok"])
            data = json.loads(path.read_text(encoding="utf-8"))
            by_key = {h["key"]: h for h in data["horizons"]}
            self.assertEqual(0, by_key["day"]["reports_count"])  # 29.12, отчёт 30.12
            for key in ("week", "month", "quarter", "year"):
                self.assertEqual(1, by_key[key]["reports_count"], key)
                self.assertEqual(19, by_key[key]["destroyed"][0]["count"], key)
            self.assertEqual("29.12.2026–04.01.2027", by_key["week"]["period"])

    def test_fresh_70408_calculates_0600_and_1800_slices_on_its_date(self):
        report = dr.parse_mod_post(self.by_id[70408])
        published = datetime.fromisoformat(report.source.published_at)
        evening = astronomical_slice(published, "RU-MOW")
        self.assertEqual("18:00", evening["label"])
        self.assertEqual("2026-12-30T18:00:00+03:00", evening["slice_at"])

        # Синтетическая граница на той же свежей дате: 06:00 и 05:59:59.
        morning = published.replace(hour=6, minute=0, second=0, microsecond=0)
        before_morning = published.replace(hour=5, minute=59, second=59, microsecond=0)
        self.assertEqual("06:00", astronomical_slice(morning, "RU-MOW")["label"])
        self.assertEqual("2026-12-30T06:00:00+03:00", astronomical_slice(morning, "RU-MOW")["slice_at"])
        self.assertEqual("18:00", astronomical_slice(before_morning, "RU-MOW")["label"])
        self.assertEqual("2026-12-29T18:00:00+03:00", astronomical_slice(before_morning, "RU-MOW")["slice_at"])


class FakeResponse:
    def __init__(self, body: str, status: int = 200):
        self._body = io.BytesIO(body.encode("utf-8"))
        self.status = status

    def __enter__(self):
        return self

    def __exit__(self, *args):
        return False

    def read(self):
        return self._body.read()


if __name__ == "__main__":
    unittest.main()
