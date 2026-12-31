"""TZ-MAXA-ENABLE-1058: production local-hold/context-only для 13 каналов MAX-A."""
from __future__ import annotations

from datetime import datetime, timezone
import unittest
from unittest import mock

import max_adapter as ma
import mchs_connector as mc


class MaxAEnable1058Test(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.candidates = mc.build_candidates()
        cls.now = datetime.now(timezone.utc)

    def scan(self, sid: str, text: str):
        posts = [{"post_id": f"https://max.ru/{sid}/post1", "at": self.now, "text": text}]
        with mock.patch.object(ma, "fetch_max_html", return_value="<html>fake</html>"), \
                mock.patch.object(ma, "parse_max_posts", return_value=posts):
            return mc.scan_channel(sid, self.candidates[sid])

    def test_context_only_hinshtein_is_fetched_but_emits_no_events(self):
        items, entry = self.scan("max_hinshtein", "Объявлена ракетная опасность")
        self.assertEqual([], items)
        self.assertEqual(1, entry["posts"])
        self.assertEqual(0, entry["events"])
        self.assertTrue(entry["context_only"])
        self.assertEqual("region", entry["binding_scope"])

    def test_local_lnr_channel_holds_region_wide_event_without_place(self):
        items, entry = self.scan("max_id9403026819_gos2", "Объявлена ракетная опасность")
        self.assertEqual([], items)
        self.assertEqual("local", entry["binding_scope"])
        self.assertEqual(0, entry["events"])
        self.assertEqual(1, entry["binding_held"])

    def test_local_lnr_channel_keeps_event_with_explicit_city(self):
        items, entry = self.scan("max_id9403026819_gos2", "Луганск. Объявлена ракетная опасность.")
        self.assertEqual(1, len(items))
        self.assertEqual("Луганск", items[0]["place"])
        self.assertEqual("RU-LNR", items[0]["region_code"])
        self.assertEqual("attack", items[0]["level"])
        self.assertEqual(1, entry["events"])
        self.assertEqual(0, entry["binding_held"])

    def test_region_channel_still_emits_region_wide_event_and_normalizes_level(self):
        items, entry = self.scan("max_operativno31", "Объявлена ракетная опасность")
        self.assertEqual(1, len(items))
        self.assertIsNone(items[0]["place"])
        self.assertEqual("RU-BEL", items[0]["region_code"])
        self.assertEqual("attack", items[0]["level"])
        self.assertEqual("region", entry["binding_scope"])
        self.assertEqual(0, entry["binding_held"])

    def test_local_edds_klimovo_holds_region_wide_event(self):
        items, entry = self.scan("max_channel_eddsklim", "Ракетная опасность")
        self.assertEqual([], items)
        self.assertEqual("local", entry["binding_scope"])
        self.assertEqual(1, entry["binding_held"])


if __name__ == "__main__":
    unittest.main()
