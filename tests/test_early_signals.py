import unittest
import shutil
import urllib.error
from datetime import datetime, timedelta, timezone
from pathlib import Path
import early_signals as es

ROOT = Path(__file__).resolve().parents[1]
NOW = datetime(2026, 12, 26, 12, 0, tzinfo=timezone.utc)

class EarlySignalsTest(unittest.TestCase):
    def setUp(self):
        self.sources, self.filters = es.load_config(ROOT)
        self.cities = __import__("json").loads((ROOT / "cities-hot-points.json").read_text(encoding="utf-8"))["cities"]
        self.cfg = {s["id"]: s for s in self.sources["sources"]}
    def event(self, sid, text, minutes=0):
        return es.extract({"post_id": sid + str(minutes), "at": NOW + timedelta(minutes=minutes), "text": text}, self.cfg[sid], self.filters, self.cities)
    def test_pool_has_fifteen_enabled_and_three_disabled(self):
        self.assertEqual(15, sum(s["enabled"] for s in self.sources["sources"]))
        self.assertEqual(3, sum(not s["enabled"] for s in self.sources["sources"]))
        self.assertEqual(18, len(self.sources["sources"]))
        self.assertEqual("https://t.me/s/lpr1_Belgorod_alarm", self.cfg["lpr1_Belgorod_alarm"]["url"])
    def test_types_places_and_direction(self):
        e = self.event("lpr1_Belgorod_alarm", "Ракетная опасность! Грайворон, в направлении Белгорода", 1)
        self.assertEqual(("RU-BEL", "missile", "Грайворон"), (e["region"], e["type"], e["place"]))
        self.assertEqual("toward", e["direction"]["kind"])
        self.assertEqual("fpv", self.event("BelgorodDRONE", "Летит ударный ФПВ над Шебекино", 2)["type"])
        self.assertEqual("RU-KUR", self.event("lpr1_Kursk_alarm", "Угроза БПЛА, Суджа", 3)["region"])
        self.assertEqual("RU-DNR", self.event("lpr1_LDPR_alarm", "ДНР: опасность БПЛА, Донецк", 4)["region"])
    def test_unknown_place_kept_without_point(self):
        e = self.event("lpr1_Belgorod_alarm", "Опасность БПЛА, село Неизвестное", 0)
        self.assertTrue(e["geo_missing"]); self.assertIsNone(e["place_coords"])
    def test_ad_and_no_threat_filtered(self):
        self.assertEqual("ad", self.event("lpr1_Belgorod_alarm", "Реклама: донат на сборы", 0).get("blocked"))
        self.assertEqual("non_threat", self.event("BelgorodDRONE", "Прогноз погоды на завтра", 0).get("blocked"))
    def test_two_sources_make_confident_one_weak(self):
        a = self.event("lpr1_Belgorod_alarm", "Опасность БПЛА, Шебекино", 0)
        s = es.make_signals([a], now=NOW + timedelta(minutes=1))[0]
        self.assertEqual(("weak", 1), (s["confidence"], s["confirmations"]))
        b = self.event("BelgorodDRONE", "Летит ударный БПЛА, Шебекино", 3)
        s = es.make_signals([a, b], now=NOW + timedelta(minutes=4))[0]
        self.assertEqual(("confident", 2), (s["confidence"], s["confirmations"]))
    def test_display_ttl120_and_link_survives3h(self):
        a = self.event("lpr1_Belgorod_alarm", "Опасность БПЛА, Шебекино", 0)
        self.assertEqual(es.TTL_DISPLAY, timedelta(minutes=120))
        self.assertEqual("active", es.make_signals([a], now=NOW + timedelta(minutes=15))[0]["status"])
        self.assertEqual("active", es.make_signals([a], now=NOW + timedelta(minutes=119))[0]["status"])
        self.assertEqual("expired_unconfirmed", es.make_signals([a], now=NOW + timedelta(minutes=120))[0]["status"])
        official = [{"region_code": "RU-BEL", "danger_type": "drone", "activated_at": (NOW + timedelta(minutes=95)).isoformat()}]
        s = es.make_signals([a], official, now=NOW + timedelta(minutes=100))[0]
        self.assertEqual("confirmed_official", s["status"]); self.assertEqual(95.0, s["delay_minutes"])
        official[0]["activated_at"] = (NOW + timedelta(hours=3, minutes=1)).isoformat()
        self.assertNotEqual("confirmed_official", es.make_signals([a], official, now=NOW + timedelta(hours=3, minutes=2))[0]["status"])
    def test_source_cancel_clears_before_ttl(self):
        a = self.event("BelgorodDRONE", "Опасность БПЛА, Шебекино", 0)
        c = self.event("BelgorodDRONE", "Небо чистое, Шебекино", 5)
        self.assertEqual("cleared_by_source", es.make_signals([a, c], now=NOW + timedelta(minutes=6))[0]["status"])
    def test_telegram_html_extracts_time_text(self):
        page = '<div class="tgme_widget_message" data-post="c/1"><div class="tgme_widget_message_text js-message_text">Опасность БПЛА,<br>Шебекино</div><time datetime="2026-12-26T12:00:00+00:00"></time></div>'
        posts = es.parse_telegram_html(page)
        self.assertEqual(1, len(posts)); self.assertIn("Опасность БПЛА", posts[0]["text"]); self.assertEqual(NOW, posts[0]["at"])
    def test_real_fixture_eight_channels_at_least_five_posts(self):
        for sid in ("lpr1_Belgorod_alarm","BelgorodDRONE","operativno31","lpr1_Kursk_alarm","gubernator_46","lpr1_LDPR_alarm","lpr1_Kherson_alarm","lpr1_Crimea_Alarm"):
            page=(ROOT/"fixtures/early-signal"/(sid+".html")).read_text(encoding="utf-8")
            self.assertGreaterEqual(len(es.parse_telegram_html(page)),5,sid)
    def test_collector_429_backoff_then_persist_only_new(self):
        calls=[]
        def fetch(url):
            calls.append(url)
            if len(calls)<3: raise urllib.error.HTTPError(url,429,"Too Many",{},None)
            return '<div class="tgme_widget_message" data-post="c/1"><div class="tgme_widget_message_text">Опасность БПЛА</div><time datetime="2026-12-26T12:00:00+00:00"></time></div>'
        d=ROOT/".tooling"/"test-early-signal-store"
        shutil.rmtree(d,ignore_errors=True)
        d.mkdir(parents=True)
        try:
            fresh, stored=es.collect_source(self.cfg["lpr1_Belgorod_alarm"],d,fetch=fetch,sleep=lambda x:None)
            self.assertEqual(3,len(calls)); self.assertEqual(1,len(fresh)); self.assertEqual(1,len(stored))
            fresh2,stored2=es.collect_source(self.cfg["lpr1_Belgorod_alarm"],d,fetch=fetch,sleep=lambda x:None)
            self.assertEqual([],fresh2); self.assertEqual(1,len(stored2))
        finally:
            shutil.rmtree(d,ignore_errors=True)

if __name__ == "__main__": unittest.main()
