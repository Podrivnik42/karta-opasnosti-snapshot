"""ТЗ-6 B3: суточные срезы 06:00/18:00 по времени региона (астрономические)."""
from datetime import datetime, timedelta, timezone
from pathlib import Path
import sys
import unittest

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from astronomical_slices import (  # noqa: E402
    ALL_CODES,
    REGION_TIMEZONES,
    SCHEDULE,
    attach_chip_entities,
    astronomical_slice,
    chip_slices,
    zone_for,
)


class ChipSlicesTest(unittest.TestCase):
    def test_same_instant_different_region_timezones(self):
        now = datetime(2026, 12, 30, 17, 30, tzinfo=timezone.utc)  # 00:30 31.12 НСК
        cases = {
            "RU-NVS": ("Asia/Novosibirsk", "2026-12-30T18:00:00+07:00", "18:00"),
            "RU-MOW": ("Europe/Moscow", "2026-12-30T18:00:00+03:00", "18:00"),
            "RU-KGD": ("Europe/Kaliningrad", "2026-12-30T18:00:00+02:00", "18:00"),
            "RU-KAM": ("Asia/Kamchatka", "2026-12-30T18:00:00+12:00", "18:00"),
            "RU-CHU": ("Asia/Anadyr", "2026-12-30T18:00:00+12:00", "18:00"),
            "RU-SVE": ("Asia/Yekaterinburg", "2026-12-30T18:00:00+05:00", "18:00"),
        }
        for code, (tz, slice_at, label) in cases.items():
            got = astronomical_slice(now, code)
            self.assertEqual(got["tz"], tz, code)
            self.assertEqual(got["slice_at"], slice_at, code)
            self.assertEqual(got["label"], label, code)
            self.assertEqual(got["schedule"], SCHEDULE, code)
            self.assertEqual(got["region_code"], code, code)

    def test_boundaries_are_exact_at_0600_and_1800(self):
        def nvs(hhmmss: str) -> datetime:
            return datetime.fromisoformat(f"2026-12-31T{hhmmss}+07:00")

        self.assertEqual(astronomical_slice(nvs("05:59:59"), "RU-NVS")["label"], "18:00")
        self.assertEqual(astronomical_slice(nvs("06:00:00"), "RU-NVS")["label"], "06:00")
        self.assertEqual(astronomical_slice(nvs("17:59:59"), "RU-NVS")["label"], "06:00")
        self.assertEqual(astronomical_slice(nvs("18:00:00"), "RU-NVS")["label"], "18:00")
        self.assertEqual(astronomical_slice(nvs("23:59:59"), "RU-NVS")["label"], "18:00")
        before = astronomical_slice(nvs("05:00:00"), "RU-NVS")
        self.assertEqual(before["slice_at"], "2026-12-30T18:00:00+07:00")

    def test_by_region_has_all_89_regions_and_unknown_falls_back(self):
        self.assertEqual(len(ALL_CODES), 89)
        # 85 субъектов справочника + 4 территории с полигонами (ДНР, ЛНР, Херсонская, Запорожская).
        self.assertEqual(len(REGION_TIMEZONES), 89)
        slices = chip_slices(datetime(2026, 12, 30, 17, 30, tzinfo=timezone.utc))
        self.assertEqual(slices["schedule"], "06:00/18:00")
        self.assertEqual(set(slices["by_region"]), set(ALL_CODES))
        self.assertEqual(zone_for("RU-XXX").key, "Asia/Novosibirsk")
        self.assertEqual(zone_for(None).key, "Asia/Novosibirsk")
        self.assertEqual(zone_for("ru-mow").key, "Europe/Moscow")

    def test_attach_chip_entities_sets_empty_rhb_and_tz5(self):
        snap = {"schema_version": 2, "events": []}
        tz5 = {"schema": "tz5.ui.v1", "daily_defense_reports": []}
        out = attach_chip_entities(snap, now=datetime(2026, 12, 30, 17, 30, tzinfo=timezone.utc), tz5_reports=tz5)
        self.assertIn("rhb_report", out)
        self.assertIsNone(out["rhb_report"])
        self.assertEqual(out["chip_slices"]["schedule"], "06:00/18:00")
        self.assertEqual(out["tz5_reports"], tz5)
        empty = attach_chip_entities({"schema_version": 2})
        self.assertIsNone(empty["rhb_report"])
        self.assertNotIn("tz5_reports", empty)

    def test_timezones_have_fixed_offsets_no_dst(self):
        winter = datetime(2026, 1, 15, 12, 0, tzinfo=timezone.utc)
        summer = datetime(2026, 7, 15, 12, 0, tzinfo=timezone.utc)
        for code in ALL_CODES:
            tz = zone_for(code)
            self.assertEqual(tz.utcoffset(winter), tz.utcoffset(summer), code)

    def test_cross_check_with_kotlin_fixture(self):
        # Тот же момент и те же регионы, что в Kotlin-тесте Tz6ChipsTest (DEMO-фикстура).
        now = datetime(2026, 12, 30, 17, 30, tzinfo=timezone.utc)
        self.assertEqual(astronomical_slice(now, "RU-KAM")["label"], "18:00")
        # Через 3 часа (20:30Z) у Камчатки уже 08:30 31.12 → срез 06:00.
        later = now + timedelta(hours=3)
        self.assertEqual(astronomical_slice(later, "RU-KAM")["label"], "06:00")
        self.assertEqual(astronomical_slice(later, "RU-KAM")["slice_at"], "2026-12-31T06:00:00+12:00")


if __name__ == "__main__":
    unittest.main()
