import json
import shutil
import unittest
from datetime import datetime, timedelta, timezone
from pathlib import Path
from unittest import mock

import corroboration as corr
import early_signals as es
import mchs_connector as mc

ROOT = Path(__file__).resolve().parents[1]


def _registry_lookup():
    registry = json.loads((ROOT / "source_registry.json").read_text(encoding="utf-8"))
    return corr.roles_lookup(registry), registry


class CorroborationPipelineTest(unittest.TestCase):
    def setUp(self):
        self.lookup, self.registry = _registry_lookup()
        self.by_id = {s["id"]: s for s in self.registry["sources"]}

    def item(self, sid, source_type="aggregator", **overrides):
        base = {
            "region_code": "RU-BEL", "danger_type": "drone", "level": "attack",
            "status": "active", "updated_at": "2026-12-27T04:45:00+03:00",
            "activated_at": "2026-12-27T04:44:00+03:00", "place": "Шебекино",
            "source": self.by_id[sid]["display_name"], "note": None, "source_type": source_type,
        }
        base.update(overrides)
        return base

    def test_dedup_heterogeneous_roles_strong_same_role_none_official_control_strong(self):
        official = self.item("mchs11", "official")
        primary = self.item("lpr1_Belgorod_alarm")
        plain = mc.dedup([official, primary])
        annotated = mc.dedup([official, primary], role_lookup=self.lookup)
        self.assertEqual(1, len(annotated))
        self.assertEqual(1, len(plain))
        self.assertNotIn("corroboration", plain[0])
        self.assertEqual(set(plain[0]) | {"corroboration"}, set(annotated[0]))
        for key, value in plain[0].items():
            self.assertEqual(value, annotated[0][key], key)
        self.assertEqual({"types": ["official", "primary"], "strength": "strong"}, annotated[0]["corroboration"])

        echo = mc.dedup([self.item("lpr1_Belgorod_alarm"), self.item("BelgorodDRONE")], role_lookup=self.lookup)
        self.assertEqual(1, len(echo))
        self.assertEqual({"types": ["primary"], "strength": "none"}, echo[0]["corroboration"])

        oc = mc.dedup([official, self.item("bplarussia_web", "aggregator")], role_lookup=self.lookup)
        self.assertEqual(1, len(oc))
        self.assertEqual({"types": ["official", "control"], "strength": "strong"}, oc[0]["corroboration"])

        weak = mc.dedup([primary, self.item("radar_russia_monitor")], role_lookup=self.lookup)
        self.assertEqual({"types": ["primary", "aggregator"], "strength": "weak"}, weak[0]["corroboration"])

    def test_roles_lookup_explicit_role_official_fallback_and_district_primary(self):
        self.assertEqual("official", corr.resolve_role({"source_type": "official", "source": "unknown"}, {}))
        self.assertEqual("control", corr.resolve_role({"role": "control", "source_type": "official"}, {}))
        district = self.by_id["info_bpla_borisovka"]
        self.assertEqual("primary", corr.resolve_role(
            {"source": district["display_name"], "source_type": "official"}, self.lookup))
        self.assertEqual("primary", self.lookup["info_bpla_borisovka"])
        self.assertEqual("official", self.lookup["mchs11"])
        self.assertEqual("control", self.lookup["bplarussia_web"])

    def test_early_corroboration_keeps_counters_ttl_and_links_official_input(self):
        base = datetime(2026, 12, 27, 1, 0, tzinfo=timezone.utc)
        sources = json.loads((ROOT / "early_sources.json").read_text(encoding="utf-8"))
        cfg = {s["id"]: s for s in sources["sources"]}
        filters = json.loads((ROOT / "early_filters.json").read_text(encoding="utf-8"))
        places = json.loads((ROOT / "cities-hot-points.json").read_text(encoding="utf-8"))["cities"]
        e1 = es.extract({"post_id": "p1", "at": base, "text": "Опасность БПЛА, Шебекино"},
                        cfg["lpr1_Belgorod_alarm"], filters, places)
        e2 = es.extract({"post_id": "p2", "at": base + timedelta(minutes=1), "text": "Опасность БПЛА, Шебекино"},
                        cfg["BelgorodDRONE"], filters, places)
        same = es.make_signals([e1, e2], now=base + timedelta(minutes=2))[0]
        # Прежние счётчики/confidence не изменились: 2 primary-источника, confident, но эхо одной роли.
        self.assertEqual(2, same["confirmations"])
        self.assertEqual("confident", same["confidence"])
        self.assertEqual({"types": ["primary"], "strength": "none"}, same["corroboration"])

        official = {
            "region_code": "RU-BEL", "danger_type": "drone",
            "activated_at": (base + timedelta(minutes=20)).isoformat(),
            "source": "ГУ МЧС @mchs11 (автопоиск)", "source_type": "official",
        }
        linked = es.make_signals([e1], [official], now=base + timedelta(minutes=25))[0]
        self.assertEqual("confirmed_official", linked["status"])
        self.assertEqual(20.0, linked["delay_minutes"])
        self.assertEqual(1, linked["confirmations"])
        self.assertEqual("weak", linked["confidence"])
        self.assertEqual({"types": ["official", "primary"], "strength": "strong"}, linked["corroboration"])
        self.assertEqual(base + es.TTL_DISPLAY, linked["display_until"])
        self.assertEqual(base + es.LINK_WINDOW, linked["link_until"])

        # Официальное событие с corroboration control+official передаёт типы в связку как вход.
        official_with_control = dict(official)
        official_with_control["corroboration"] = {"types": ["official", "control"], "strength": "strong"}
        linked2 = es.make_signals([e1], [official_with_control], now=base + timedelta(minutes=25))[0]
        self.assertEqual({"types": ["official", "primary", "control"], "strength": "strong"}, linked2["corroboration"])
        self.assertEqual(1, linked2["confirmations"])

        # Окно 3 ч не расширено: официальный пост за пределами link_until не связывается.
        late_official = dict(official)
        late_official["activated_at"] = (base + es.LINK_WINDOW + timedelta(seconds=1)).isoformat()
        late = es.make_signals([e1], [late_official], now=base + es.LINK_WINDOW + timedelta(minutes=1))[0]
        self.assertNotEqual("confirmed_official", late["status"])
        self.assertEqual({"types": ["primary"], "strength": "none"}, late["corroboration"])
        self.assertEqual(base + es.LINK_WINDOW, late["link_until"])

    def test_build_snapshot_adds_corroboration_only_to_v2_and_validator_passes(self):
        out = ROOT / ".tooling" / "test-ms3a-pipeline"
        shutil.rmtree(out, ignore_errors=True)
        out.mkdir(parents=True)
        official = self.item("mchs11", "official")
        primary = self.item("lpr1_Belgorod_alarm")
        entries = [
            ({"channel": "max_official", "mode": "names", "posts": 1, "events": 1, "regions": 1, "status": "ok"}, [official]),
            ({"channel": "max_primary", "mode": "names", "posts": 1, "events": 1, "regions": 1, "status": "ok"}, [primary]),
        ]

        def fake_scan(channel, cfg):
            entry, items = entries.pop(0)
            return items, entry

        fake_early = {"generated_at": "2026-12-27T01:00:00+00:00", "r_signals": [], "stats": {}}
        try:
            with mock.patch.object(mc, "scan_channel", side_effect=fake_scan), \
                    mock.patch.object(es, "collect_source", return_value=([], [])), \
                    mock.patch.object(es, "build_from_store", return_value=fake_early):
                mc.build_snapshot(channels={"max_official": {}, "max_primary": {}},
                                  out=str(out / "snapshot.json"), report=str(out / "channels_report.json"),
                                  refresh_mod_reports=False)
            legacy = json.loads((out / "snapshot.json").read_text(encoding="utf-8"))
            v2 = json.loads((out / "snapshot_v2.json").read_text(encoding="utf-8"))
            self.assertEqual(1, len(legacy))
            self.assertNotIn("corroboration", legacy[0])
            self.assertEqual(1, len(v2["events"]))
            # Д-10: snapshot_v2.events получает добавочные border_distance_km/border_zone;
            # legacy snapshot.json остаётся прежним.
            self.assertEqual(
                set(legacy[0]) | {"corroboration", "border_distance_km", "border_zone", "source_text"},
                set(v2["events"][0]),
            )
            self.assertIn(v2["events"][0]["border_zone"], ("0-100", "100-500", "500-1000", ">1000"))
            self.assertIsInstance(v2["events"][0]["border_distance_km"], (int, float))
            for key, value in legacy[0].items():
                self.assertEqual(value, v2["events"][0][key], key)
            self.assertEqual({"types": ["official", "primary"], "strength": "strong"},
                             v2["events"][0]["corroboration"])
            self.assertEqual([], corr.validate_snapshot_v2(v2))
            self.assertEqual("official", v2["events"][0]["source_type"])
            self.assertEqual(legacy[0]["source"], v2["events"][0]["source"])
        finally:
            shutil.rmtree(out, ignore_errors=True)


if __name__ == "__main__":
    unittest.main()
