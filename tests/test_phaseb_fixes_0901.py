import json
import unittest
from pathlib import Path

from mchs_connector import dedup_event_stream, normalize_event_level


def _event(channel, group, level=None, status="cancel"):
    return {
        "region_code": "RU-BRY",
        "danger_type": "missile",
        "level": level,
        "status": status,
        "place": "все города слоя RU-BRY",
        "occurred_at": "2026-12-30T09:49:26+00:00",
        "channel_id": channel,
        "source_group": group,
    }


class PhaseBFixes0901Test(unittest.TestCase):
    def test_normalize_event_level_uses_existing_attack_fallback(self):
        self.assertEqual(normalize_event_level({"level": None}), "attack")
        self.assertEqual(normalize_event_level({"level": "warning"}), "warning")
        self.assertEqual(normalize_event_level({"level": "attack"}), "attack")

    def test_dedup_event_stream_collapses_cross_channel_cancel_and_prefers_mchs(self):
        head = _event("max:evkovalchuk", "head-bryansk")
        mchs = _event("max:mchs_bryansk", "mchs-bryansk")
        source = [head, mchs]
        out = dedup_event_stream(source)
        self.assertEqual(len(out), 1)
        self.assertEqual(out[0]["channel_id"], "max:mchs_bryansk")
        self.assertEqual(out[0]["level"], "attack")
        self.assertIsNone(source[0]["level"])

    def test_dedup_event_stream_keeps_active_and_cancel_apart(self):
        active = _event("max:mchs_bryansk", "mchs-bryansk", status="active")
        cancel = _event("max:mchs_bryansk", "mchs-bryansk", status="cancel")
        self.assertEqual(len(dedup_event_stream([active, cancel])), 2)

    def test_staging_config_has_local_binding_and_context_only_fixes(self):
        path = Path(__file__).resolve().parents[1] / ".tooling/maxa-wave1/staging/config.json"
        cfg = json.loads(path.read_text(encoding="utf-8"))
        by_id = {c["candidate_id"]: c for c in cfg["channels"]}
        for cid in (
            "max:channel_eddsklim",
            "max:id9403026819_gos",
            "max:id9403026819_gos2",
        ):
            c = by_id[cid]
            self.assertEqual(c["binding_scope"], "local")
            self.assertIs(c["region_wide"], False)
            self.assertTrue(c["attachment"].startswith("local-only:"))
            self.assertIn("region-wide запрещён", c["attachment"])
        h = by_id["max:hinshtein"]
        self.assertIs(h["context_only"], True)
        self.assertIs(h["auto_alerts"], False)
        self.assertEqual(h["subtype"], "official_informational")
        self.assertIn("max:id9403026819_gos", by_id)


if __name__ == "__main__":
    unittest.main()
