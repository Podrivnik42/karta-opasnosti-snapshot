import json
import shutil
import unittest
import urllib.error
from datetime import datetime, timedelta, timezone
from pathlib import Path
from unittest import mock

import early_signals as es
import max_adapter as ma
import mchs_connector as mc

ROOT = Path(__file__).resolve().parents[1]
FIX = ROOT / "fixtures" / "max-connector"


class MaxAdapterTest(unittest.TestCase):
    def test_real_get_fixtures_iso_post_ids_and_idempotency(self):
        expected = {
            "official_id5027285419_gos.html": 10,
            "official_id3328480152_gos.html": 10,
            "district_info_bpla_borisovka.html": 9,
            "empty_info_bpla_volokonovka.html": 10,
        }
        for filename, minimum in expected.items():
            page = (FIX / filename).read_text(encoding="utf-8")
            posts = ma.parse_max_posts(page)
            self.assertGreaterEqual(len(posts), minimum, filename)
            self.assertEqual(posts, ma.parse_max_posts(page), filename)
            self.assertEqual(posts, sorted(posts, key=lambda p: p["at"]), filename)
            for p in posts:
                self.assertEqual(timezone.utc, p["at"].tzinfo, filename)
                self.assertTrue(p["post_id"].startswith("https://max.ru/"), filename)
                self.assertTrue(p["text"], filename)
        official = ma.parse_max_posts((FIX / "official_id3328480152_gos.html").read_text(encoding="utf-8"))
        self.assertTrue(any("Ракетная опасность" in p["text"] for p in official))
        self.assertTrue(any("Отбой ракетной опасности" in p["text"] for p in official))
        empty = ma.parse_max_posts((FIX / "empty_info_bpla_volokonovka.html").read_text(encoding="utf-8"))
        self.assertLess(max(p["at"] for p in empty), datetime(2026, 12, 27, tzinfo=timezone.utc) - timedelta(hours=72))

    def test_iso_timestamp_normalizes_to_utc(self):
        self.assertEqual(
            datetime(2026, 12, 27, 0, 33, tzinfo=timezone.utc),
            ma.parse_max_timestamp("2026-12-27T03:33:00+03:00"),
        )
        self.assertEqual(
            datetime(2026, 12, 27, 0, 33, tzinfo=timezone.utc),
            ma.parse_max_timestamp("2026-12-27T00:33:00Z"),
        )
        self.assertEqual(datetime(2026, 12, 27, 0, 33, tzinfo=timezone.utc), ma.parse_max_timestamp("2026-12-27T00:33:00"))
        with self.assertRaises(ValueError):
            ma.parse_max_timestamp("not-a-date")

    def test_join_mobile_ua_and_direct_python_ua(self):
        self.assertEqual(ma.MAX_JOIN_UA, ma.user_agent_for("https://max.ru/join/abc"))
        self.assertEqual("Python-urllib/3.13", ma.user_agent_for("https://max.ru/id3328480152_gos"))
        self.assertIn("Android", ma.user_agent_for("https://max.ru/join/abc"))

    def test_malformed_markup_is_empty_not_exception(self):
        self.assertEqual([], ma.parse_max_posts(""))
        self.assertEqual([], ma.parse_max_posts("<html>no posts</html>"))
        self.assertEqual([], ma.parse_max_posts('<li class="channel-posts__item"><time datetime="bad">x</time></li>'))

    def test_ring_buffer_limit_200_and_dedupe(self):
        ring = ma.MaxPostRing()
        base = datetime(2026, 1, 1, tzinfo=timezone.utc)
        posts = [{"post_id": f"p{i}", "at": base + timedelta(seconds=i), "text": "x"} for i in range(250)]
        ring.merge(posts)
        self.assertEqual(200, len(ring.posts))
        self.assertEqual("p50", ring.posts[0]["post_id"])
        self.assertEqual("p249", ring.posts[-1]["post_id"])
        self.assertEqual([], ring.fresh(posts))
        newer = [{"post_id": "p250", "at": base + timedelta(seconds=250), "text": "y"}]
        self.assertEqual(1, len(ring.fresh(newer)))
        ring.merge(newer)
        self.assertEqual(200, len(ring.posts))
        self.assertEqual("p51", ring.posts[0]["post_id"])

    def test_fetch_backoff_on_429_then_success_and_stats(self):
        calls, sleeps = [], []
        stats = ma.MaxRequestStats()

        def opener(url, ua, timeout):
            calls.append((url, ua, timeout))
            if len(calls) < 3:
                raise urllib.error.HTTPError(url, 429, "Too Many Requests", {}, None)
            return "<html>ok</html>"

        result = ma.fetch_max_html(
            "https://max.ru/id5027285419_gos",
            opener=opener, sleep=sleeps.append, stats=stats,
        )
        self.assertEqual("<html>ok</html>", result)
        self.assertEqual(3, len(calls))
        self.assertEqual([1.0, 2.0], sleeps)
        self.assertEqual("Python-urllib/3.13", calls[0][1])
        summary = stats.summary()
        self.assertEqual(3, summary["requests"])
        self.assertEqual(2, summary["http_429"])
        self.assertEqual(1, summary["ok"])
        self.assertEqual(0.6667, summary["share_429"])
        self.assertEqual(0.0, summary["share_5xx"])

    def test_poller_two_channels_sliding_window_latency_and_one_channel_error(self):
        page = (FIX / "official_id5027285419_gos.html").read_text(encoding="utf-8")
        latest = max(p["at"] for p in ma.parse_max_posts(page))
        start = latest.timestamp() + 20
        channels = [{"id": "a", "url": "https://max.ru/a"}, {"id": "b", "url": "https://max.ru/b"}]
        poller = ma.MaxPoller(channels, fetch_html=lambda url, **kw: page, sleep=lambda x: None)
        attempts = poller.run_for(120, start=start, step=1)
        self.assertEqual(6, len(attempts))
        for cid in ("a", "b"):
            rows = [a for a in attempts if a.channel_id == cid]
            self.assertEqual([start, start + 60, start + 120], [a.polled_at for a in rows])
            self.assertEqual([200, 200, 200], [a.status for a in rows])
            self.assertEqual(20.0, rows[0].latency_seconds)
            self.assertEqual(10, len(rows[0].fresh))
            self.assertEqual([], rows[1].fresh)
            self.assertIsNone(rows[1].latency_seconds)
            self.assertEqual(10, len(poller.rings[cid].posts))
        self.assertEqual(60, poller.interval_seconds)

        def failing(url, **kw):
            if url.endswith("/a"):
                raise RuntimeError("channel A down")
            return page
        poller2 = ma.MaxPoller(channels, fetch_html=failing, sleep=lambda x: None)
        rows = poller2.poll_due(start)
        self.assertEqual(2, len(rows))
        self.assertIn("channel A down", rows[0].error)
        self.assertIsNone(rows[0].status)
        self.assertEqual(200, rows[1].status)
        self.assertEqual(10, len(rows[1].posts))

    def test_budget_summary_for_eleven_enabled_channels(self):
        s = ma.poll_interval_summary(11)
        self.assertEqual(660, s["requests_per_hour"])
        self.assertAlmostEqual(0.1833, s["average_requests_per_second"], places=4)
        self.assertEqual(60, s["interval_seconds"])
        self.assertEqual(180, s["max_latency_target_seconds"])
        self.assertLess(s["average_requests_per_second"], 1.0)

    def test_registry_enabled_matches_connector_runtime(self):
        registry = json.loads((ROOT / "source_registry.json").read_text(encoding="utf-8"))
        by_id = {s["id"]: s for s in registry["sources"]}
        official = ["id5027285419_gos", "id3328480152_gos", "opovspb", "id2721208619_gos2"]
        wave_maxa = [
            "max_operativno31", "max_mchs31", "max_mchs_bryansk", "max_gubernator_46",
            "max_mchs36", "max_id9403026819_gos2", "max_id9403026819_gos",
            "max_id7702835839_gos", "max_id2315158387_gos", "max_channel_eddsklim",
            "max_gusev_36", "max_hinshtein", "max_evkovalchuk",
        ]
        district = ["info_bpla_borisovka", "info_bpla_grayvoron", "CHUrazovo", "p_volokonovka",
                    "info_bpla_yaruga_rakitnoe", "Info_bpla_Shebekino", "info_bpla_volokonovka"]
        enabled_max = [s["id"] for s in registry["sources"] if s["network"] == "max" and s["enabled"]]
        self.assertEqual(set(official + wave_maxa + district), set(enabled_max))
        join_ids = [s["id"] for s in registry["sources"] if s["id"].startswith("lpralarm_")]
        self.assertEqual(10, len(join_ids))
        for sid in join_ids:
            self.assertFalse(by_id[sid]["enabled"], sid)
            self.assertNotIn(sid, mc.build_candidates())
        candidates = mc.build_candidates()
        for sid in official + wave_maxa:
            self.assertEqual("max", candidates[sid]["network"])
            self.assertEqual("official", candidates[sid]["source_type"])
            self.assertEqual("official", by_id[sid]["role"])
        for sid in district:
            self.assertEqual("primary", by_id[sid]["role"])
            self.assertEqual("official", by_id[sid]["source_type"])
            self.assertNotIn(sid, candidates)
        early = json.loads((ROOT / "early_sources.json").read_text(encoding="utf-8"))
        early_by_id = {s["id"]: s for s in early["sources"]}
        for sid in district:
            self.assertTrue(early_by_id[sid]["enabled"], sid)
            self.assertEqual("max_html", early_by_id[sid]["parser"])
            self.assertEqual("primary", early_by_id[sid]["role"])
            self.assertEqual("official", early_by_id[sid]["source_type"])
        self.assertEqual(15, sum(s["enabled"] for s in early["sources"]))

    def test_connector_real_official_fixture_alert_cancel_to_events(self):
        page = (FIX / "official_id3328480152_gos.html").read_text(encoding="utf-8")
        posts = ma.parse_max_posts(page)
        cfg = {"mode": "names", "source": "РСЧС Владимирская область", "source_type": "official",
               "region_code": "RU-VLA", "network": "max", "url": "https://max.ru/id3328480152_gos"}
        events = []
        for p in posts:
            for e in mc.parse_post(p["text"], default_region=cfg["region_code"]):
                events.append((p["at"], e))
        self.assertTrue(any(e["danger_type"] == "missile" and e["status"] == "active" for _, e in events))
        self.assertTrue(any(e["danger_type"] == "drone" and e["status"] == "active" for _, e in events))
        self.assertTrue(any(e["status"] == "cancel" for _, e in events))
        check_now = datetime(2026, 12, 26, 4, 0, tzinfo=timezone.utc)
        active = mc.consolidate([(dt, e) for dt, e in events if dt <= check_now], cfg, now=check_now)
        self.assertEqual([("RU-VLA", "missile")], [(i["region_code"], i["danger_type"]) for i in active])
        with mock.patch.object(mc.max_adapter, "fetch_max_html", return_value=page):
            items, entry = mc.scan_channel("id3328480152_gos", cfg)
        self.assertEqual("ok", entry["status"])
        self.assertEqual(10, entry["posts"])
        self.assertGreaterEqual(entry["events"], 1)
        self.assertTrue(all(i["source_type"] == "official" for i in items))

    def test_district_real_fixture_goes_to_early_r_signals(self):
        early = json.loads((ROOT / "early_sources.json").read_text(encoding="utf-8"))
        cfg = next(s for s in early["sources"] if s["id"] == "info_bpla_borisovka")
        page = (FIX / "district_info_bpla_borisovka.html").read_text(encoding="utf-8")
        filters = json.loads((ROOT / "early_filters.json").read_text(encoding="utf-8"))
        places = json.loads((ROOT / "cities-hot-points.json").read_text(encoding="utf-8"))["cities"]
        posts = ma.parse_max_posts(page)
        items = [es.extract(p, cfg, filters, places) for p in posts]
        alerts = [i for i in items if i.get("kind") == "ALERT"]
        cancels = [i for i in items if i.get("kind") == "CANCEL"]
        self.assertTrue(any(i["type"] == "missile" and i["region"] == "RU-BEL" for i in alerts))
        self.assertTrue(cancels)
        store = ROOT / ".tooling" / "max-connector-test-store"
        shutil.rmtree(store, ignore_errors=True)
        store.mkdir(parents=True, exist_ok=True)
        try:
            es.collect_source(cfg, store, fetch=lambda url: page, sleep=lambda x: None)
            result = es.build_from_store(
                store, [cfg], filters, places, official=[],
                now=datetime(2026, 12, 27, 1, 15, tzinfo=timezone.utc),
            )
        finally:
            shutil.rmtree(store, ignore_errors=True)
        self.assertGreaterEqual(result["stats"]["total"], 1)
        self.assertIn("info_bpla_borisovka", result["r_signals"][0]["source_ids"])
        self.assertEqual("RU-BEL", result["r_signals"][0]["region"])
        self.assertEqual("missile", result["r_signals"][0]["type"])
        self.assertEqual("cleared_by_source", result["r_signals"][0]["status"])


if __name__ == "__main__":
    unittest.main()
