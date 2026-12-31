import copy
import json
import unittest
from pathlib import Path

import early_signals as es
import mchs_connector as mc
import source_registry as sr

ROOT = Path(__file__).resolve().parents[1]


class SourceRegistryTest(unittest.TestCase):
    def setUp(self):
        self.data = sr.load_registry(ROOT / "source_registry.json")
        self.by_id = {s["id"]: s for s in self.data["sources"]}

    def test_registry_is_valid(self):
        self.assertEqual([], sr.validate_registry(self.data))
        self.assertEqual(92, len(self.data["sources"]))
        self.assertEqual(43, sum(s["role"] == "official" for s in self.data["sources"]))
        self.assertEqual(29, sum(s["role"] == "primary" for s in self.data["sources"]))
        self.assertEqual(14, sum(s["role"] == "aggregator" for s in self.data["sources"]))
        self.assertEqual(6, sum(s["role"] == "control" for s in self.data["sources"]))

    def test_every_source_has_role_and_trust_score_with_initial_values(self):
        for s in self.data["sources"]:
            self.assertIn(s["role"], {"primary", "official", "aggregator", "control"}, s["id"])
            self.assertIsInstance(s["trust_score"], int, s["id"])
            self.assertNotIsInstance(s["trust_score"], bool, s["id"])
            self.assertTrue(0 <= s["trust_score"] <= 100, s["id"])
            if s["role"] == "official":
                self.assertEqual(70, s["trust_score"], s["id"])
        for sid in ("lpr1Bryansk_alarm", "Lpr1LDPR_alarm", "lpr1Kherson_alarm",
                    "lpr1_Belgorod_alarm", "lpr1_Kursk_alarm", "lpr1_LDPR_alarm",
                    "lpr1_Kherson_alarm", "lpr1_Crimea_Alarm", "LPRalarm"):
            self.assertEqual("primary", self.by_id[sid]["role"], sid)
            self.assertEqual(80, self.by_id[sid]["trust_score"], sid)
        for sid in ("radar_russia_monitor", "bplarussiaru", "radarrussiia", "radar_plus_bpla",
                    "radar_ru_russiaa", "radar_moscoww", "radar_peterburg", "radar_rostovv",
                    "radar_bryanskk", "radar_ru_smolensk", "radarb31"):
            self.assertEqual("aggregator", self.by_id[sid]["role"], sid)
            self.assertEqual(0, self.by_id[sid]["trust_score"], sid)
        self.assertEqual("aggregator", self.by_id["locatorru"]["role"])
        self.assertEqual(50, self.by_id["locatorru"]["trust_score"])
        for sid in ("bplarussia_web", "maxln_web", "bplaalert_web", "bpla911_web",
                    "nc1_airports", "nc2_map_aggregator"):
            self.assertEqual("control", self.by_id[sid]["role"], sid)
            self.assertEqual(50, self.by_id[sid]["trust_score"], sid)
        self.assertEqual(50, self.by_id["BelgorodDRONE"]["trust_score"])
        self.assertEqual(0, sum(s["role"] == "official" and s["trust_score"] != 70 for s in self.data["sources"]))

    def test_ids_and_urls_unique(self):
        ids = [s["id"] for s in self.data["sources"]]
        urls = [s["url"] for s in self.data["sources"]]
        self.assertEqual(len(ids), len(set(ids)))
        self.assertEqual(len(urls), len(set(urls)))

    def test_owner_approved_first_wave_classification(self):
        self.assertEqual("community", self.by_id["lpr1Bryansk_alarm"]["source_type"])
        self.assertIn("early", self.by_id["lpr1Bryansk_alarm"]["layers"])
        self.assertIn("battle", self.by_id["lpr1Bryansk_alarm"]["layers"])
        self.assertEqual(["lpr1_Bryansk_alarm"], self.by_id["lpr1Bryansk_alarm"]["aliases"])
        self.assertEqual("https://t.me/s/lpr1Bryansk_alarm", self.by_id["lpr1Bryansk_alarm"]["url"])
        for sid in ("tularegion71", "gusev_36", "gubernator_46"):
            self.assertEqual("official", self.by_id[sid]["source_type"], sid)
            self.assertEqual(60, self.by_id[sid]["poll_seconds"], sid)
        self.assertEqual(120, self.by_id["lpr1Bryansk_alarm"]["poll_seconds"])

    def test_control_role_and_control_layers_are_control_only(self):
        controls = {s["id"] for s in self.data["sources"] if s["role"] == "control"}
        self.assertEqual(
            {"bplarussia_web", "maxln_web", "bplaalert_web", "bpla911_web",
             "nc1_airports", "nc2_map_aggregator"},
            controls,
        )
        control_only = {s["id"] for s in self.data["sources"] if s["layers"] == ["control"]}
        self.assertEqual(
            controls | {"radarrussiia", "radar_plus_bpla", "locatorru", "vrv_radar", "locatorru_max"},
            control_only,
        )
        for sid in control_only:
            s = self.by_id[sid]
            self.assertEqual(["control"], s["layers"])
            self.assertEqual(21600, s["poll_seconds"])
            self.assertNotIn("battle", s["layers"])
            self.assertNotIn("early", s["layers"])
        for sid in ("radarrussiia", "radar_plus_bpla", "locatorru", "vrv_radar", "locatorru_max"):
            self.assertEqual("aggregator", self.by_id[sid]["role"], sid)

    def test_nc1_and_nc2_registered_as_control_corroboration_sources(self):
        nc1 = self.by_id["nc1_airports"]
        nc2 = self.by_id["nc2_map_aggregator"]
        for s in (nc1, nc2):
            self.assertEqual("control", s["role"])
            self.assertEqual(["control"], s["layers"])
            self.assertEqual(21600, s["poll_seconds"])
            self.assertNotIn("battle", s["layers"])
            self.assertNotIn("early", s["layers"])
            self.assertIn("корроборац", s["notes"])
            self.assertIn("самостоятельных событий не создаёт", s["notes"])
        self.assertIn("±60", nc1["notes"])
        self.assertIn("квант 5 мин", nc2["notes"])
        self.assertEqual("https://gdeletit.ru/", nc2["url"])
        self.assertIn("gdeletit.ru", nc2["display_name"])
        # Два NC-* control зарегистрированы; остальные новые записи — верифицированные wave3-каналы.
        self.assertEqual(2, len([s for s in self.data["sources"] if s["id"].startswith("nc")]))

    def test_wave3a_verified_primary_and_official_entries(self):
        lpr_ids = ("lpralarm_crimea", "lpralarm_krasnodar", "lpralarm_rostov",
                   "lpralarm_belgorod", "lpralarm_kursk", "lpralarm_bryansk",
                   "lpralarm_orlov", "lpralarm_voronezh", "lpralarm_kherson_zaporozhye",
                   "lpralarm_lnr_dnr")
        for sid in lpr_ids:
            s = self.by_id[sid]
            self.assertEqual("primary", s["role"], sid)
            self.assertEqual("community", s["source_type"], sid)
            self.assertEqual(80, s["trust_score"], sid)
            self.assertEqual(["early"], s["layers"], sid)
            self.assertEqual(120, s["poll_seconds"], sid)
            self.assertFalse(s["enabled"], sid)
            self.assertTrue(s["url"].startswith("https://max.ru/join/"), sid)
        self.assertEqual(["RU-KHER", "RU-ZAP"], self.by_id["lpralarm_kherson_zaporozhye"]["regions"])
        self.assertEqual(["RU-LNR", "RU-DNR"], self.by_id["lpralarm_lnr_dnr"]["regions"])
        for sid, regions in (("id3328480152_gos", ["RU-VLA"]), ("id2721208619_gos2", ["RU-KHA"]), ("opovspb", ["RU-SPE"])):
            s = self.by_id[sid]
            self.assertEqual("official", s["role"], sid)
            self.assertEqual("official", s["source_type"], sid)
            self.assertEqual(70, s["trust_score"], sid)
            self.assertEqual(["battle"], s["layers"], sid)
            self.assertEqual(60, s["poll_seconds"], sid)
            self.assertEqual(regions, s["regions"], sid)
            self.assertTrue(s["enabled"], sid)
        # Не прошли п.1–2: Харьковский join вернул общую заглавную, Рязань без URL.
        self.assertNotIn("lpralarm_kharkiv", self.by_id)
        self.assertNotIn("rschs_31", self.by_id)

    def test_wave3b_verified_entries_and_duplicate_control(self):
        self.assertEqual("official", self.by_id["id5027285419_gos"]["role"])
        self.assertEqual(70, self.by_id["id5027285419_gos"]["trust_score"])
        self.assertTrue(self.by_id["id5027285419_gos"]["enabled"])
        district = ("info_bpla_borisovka", "info_bpla_grayvoron", "CHUrazovo", "p_volokonovka",
                    "info_bpla_yaruga_rakitnoe", "Info_bpla_Shebekino", "info_bpla_volokonovka")
        for sid in district:
            s = self.by_id[sid]
            self.assertEqual("primary", s["role"], sid)
            self.assertEqual("official", s["source_type"], sid)
            self.assertEqual(70, s["trust_score"], sid)
            self.assertEqual(["early"], s["layers"], sid)
            self.assertEqual(["RU-BEL"], s["regions"], sid)
            self.assertTrue(s["enabled"], sid)
        for sid in ("vrv_radar", "locatorru_max"):
            s = self.by_id[sid]
            self.assertEqual("aggregator", s["role"], sid)
            self.assertEqual("community", s["source_type"], sid)
            self.assertEqual(50, s["trust_score"], sid)
            self.assertEqual(["control"], s["layers"], sid)
            self.assertEqual(21600, s["poll_seconds"], sid)
            self.assertFalse(s["enabled"], sid)
        self.assertEqual("https://max.ru/locatorru", self.by_id["locatorru_max"]["url"])
        # Дубль-контроль: rschs_31 не создан; существующий mchs31 остаётся единственной записью.
        self.assertNotIn("rschs_31", self.by_id)
        self.assertEqual("mchs31", next(s["id"] for s in self.data["sources"] if s["id"] == "mchs31"))
        # MS-2b: районные и 4 official MAX включены (enabled=true), агрегаторы-контроль — нет.
        self.assertTrue(all(self.by_id[sid]["enabled"] for sid in district))
        self.assertFalse(any(self.by_id[sid]["enabled"] for sid in ("vrv_radar", "locatorru_max")))

    def test_wave_maxa_13_channels_match_staging_config_and_production_fields(self):
        staging = json.loads(
            (ROOT / ".tooling/maxa-wave1/staging/config.json").read_text(encoding="utf-8-sig")
        )
        self.assertEqual(13, len(staging["channels"]))
        candidates = mc.build_candidates()
        for channel in staging["channels"]:
            slug = channel["candidate_id"].split(":", 1)[1]
            sid = "max_" + slug
            s = self.by_id[sid]
            self.assertEqual("max", s["network"], sid)
            self.assertEqual("official", s["source_type"], sid)
            self.assertEqual("official", s["role"], sid)
            self.assertEqual(70, s["trust_score"], sid)
            self.assertEqual(["battle"], s["layers"], sid)
            self.assertEqual({"battle": "max_html"}, s["parser_profiles"], sid)
            self.assertTrue(s["enabled"], sid)
            self.assertEqual(60, s["poll_seconds"], sid)
            self.assertEqual(channel["url"], s["url"], sid)
            self.assertEqual(channel["name"], s["display_name"], sid)
            self.assertEqual([channel["region_code"]], s["regions"], sid)
            self.assertEqual(channel["source_group"], s["source_group"], sid)
            self.assertEqual(channel["subtype"], s["subtype"], sid)
            self.assertEqual(channel["candidate_id"], s["candidate_id"], sid)
            expected_scope = channel.get("binding_scope") or (
                "local" if channel.get("region_wide") is False else "region"
            )
            expected_context = bool(channel.get("context_only")) or channel["subtype"] == "official_informational"
            self.assertEqual(expected_scope, s["binding_scope"], sid)
            self.assertEqual(expected_scope != "local", s["region_wide"], sid)
            self.assertEqual(expected_context, s["context_only"], sid)
            self.assertEqual(not expected_context, s["auto_alerts"], sid)
            cfg = candidates[sid]
            self.assertEqual(channel["url"], cfg["url"], sid)
            self.assertEqual("official", cfg["source_type"], sid)
            self.assertEqual([channel["region_code"]], cfg["allowed_regions"], sid)
            self.assertEqual(expected_scope, cfg["binding_scope"], sid)
            self.assertEqual(expected_context, cfg["context_only"], sid)
        for sid in ("max_id9403026819_gos2", "max_id9403026819_gos", "max_channel_eddsklim"):
            self.assertEqual("local", self.by_id[sid]["binding_scope"], sid)
            self.assertIs(False, self.by_id[sid]["region_wide"], sid)
        self.assertIs(True, self.by_id["max_hinshtein"]["context_only"])
        self.assertIs(False, self.by_id["max_hinshtein"]["auto_alerts"])
        self.assertEqual("official_informational", self.by_id["max_hinshtein"]["subtype"])

    def test_poll_policy_and_layer_invariants(self):
        for s in self.data["sources"]:
            if "control" in s["layers"]:
                self.assertEqual(21600, s["poll_seconds"], s["id"])
            elif s["source_type"] == "official":
                self.assertEqual(60, s["poll_seconds"], s["id"])
            else:
                self.assertEqual(120, s["poll_seconds"], s["id"])
            self.assertEqual(set(s["layers"]), set(s["parser_profiles"]), s["id"])
            if s["role"] in {"primary", "official"}:
                self.assertTrue(set(s["layers"]) <= {"battle", "early"}, s["id"])
            if s["role"] == "control":
                self.assertEqual(["control"], s["layers"], s["id"])

    def test_legacy_connector_and_early_pool_are_covered(self):
        for sid in mc.build_candidates():
            self.assertIn(sid, self.by_id, f"connector source {sid} missing in registry")
        sources, _filters = es.load_config(ROOT)
        for src in sources["sources"]:
            self.assertIn(src["id"], self.by_id, f"early source {src['id']} missing in registry")
        self.assertEqual("community", self.by_id["lpr1_Belgorod_alarm"]["source_type"])
        self.assertFalse(self.by_id["LPRalarm"]["enabled"])
        self.assertFalse(self.by_id["radar_lnr"]["enabled"])
        self.assertFalse(self.by_id["crimea_radar82"]["enabled"])
        self.assertEqual(["RU-LNR", "RU-DNR"], self.by_id["lpr1_LDPR_alarm"]["regions"])
        self.assertEqual(["RU-KRS"], self.by_id["lpr1_Kursk_alarm"]["regions"])

    def test_legacy_field_mapping_is_preserved(self):
        # Старые поля snapshot/early не удаляются: реестр хранит их в legacy.
        self.assertEqual(
            "Губернатор Курской области (@gubernator_46)",
            self.by_id["gubernator_46"]["legacy"]["battle_source"],
        )
        self.assertEqual("official", self.by_id["gubernator_46"]["legacy"]["battle_source_type"])
        self.assertEqual("aggregator", self.by_id["radarrussiia"]["legacy"]["battle_source_type"])
        self.assertEqual("Курская область", self.by_id["gubernator_46"]["legacy"]["early_label"])
        self.assertEqual(
            "ГУ МЧС @mchs11 (автопоиск)", self.by_id["mchs11"]["legacy"]["battle_source"]
        )

    def test_validator_rejects_duplicate_id(self):
        bad = copy.deepcopy(self.data)
        bad["sources"].append(copy.deepcopy(bad["sources"][0]))
        errors = sr.validate_registry(bad)
        self.assertTrue(any("duplicate id" in e for e in errors), errors)

    def test_validator_rejects_duplicate_url(self):
        bad = copy.deepcopy(self.data)
        bad["sources"][1]["url"] = bad["sources"][0]["url"]
        errors = sr.validate_registry(bad)
        self.assertTrue(any("duplicate url" in e for e in errors), errors)

    def test_validator_rejects_control_in_battle_layer(self):
        bad = copy.deepcopy(self.data)
        next(s for s in bad["sources"] if s["id"] == "nc1_airports")["layers"] = ["battle"]
        errors = sr.validate_registry(bad)
        self.assertTrue(any("control role must have exactly" in e for e in errors), errors)

    def test_validator_rejects_missing_or_invalid_role_and_trust_score(self):
        bad = copy.deepcopy(self.data)
        del bad["sources"][0]["role"]
        del bad["sources"][1]["trust_score"]
        bad["sources"][2]["role"] = "boss"
        bad["sources"][3]["trust_score"] = 101
        bad["sources"][4]["trust_score"] = -1
        bad["sources"][5]["trust_score"] = "70"
        bad["sources"][6]["trust_score"] = True
        errors = sr.validate_registry(bad)
        self.assertTrue(any("missing required field role" in e for e in errors), errors)
        self.assertTrue(any("missing required field trust_score" in e for e in errors), errors)
        self.assertTrue(any("unknown role 'boss'" in e for e in errors), errors)
        self.assertGreaterEqual(sum("trust_score must be integer 0..100" in e for e in errors), 4, errors)

    def test_validator_rejects_bad_poll_interval(self):
        bad = copy.deepcopy(self.data)
        next(s for s in bad["sources"] if s["id"] == "tularegion71")["poll_seconds"] = 120
        errors = sr.validate_registry(bad)
        self.assertTrue(any("poll_seconds" in e for e in errors), errors)

    def test_validator_rejects_unknown_network_and_parser(self):
        bad = copy.deepcopy(self.data)
        bad["sources"][0]["network"] = "icq"
        bad["sources"][0]["parser_profiles"] = {"unknown": "x"}
        errors = sr.validate_registry(bad)
        self.assertTrue(any("unknown network" in e for e in errors), errors)
        self.assertTrue(any("parser_profiles keys must equal layers" in e for e in errors), errors)

    def test_validator_rejects_missing_required_field(self):
        bad = copy.deepcopy(self.data)
        del bad["sources"][0]["clear_rule"]
        errors = sr.validate_registry(bad)
        self.assertTrue(any("missing required field clear_rule" in e for e in errors), errors)

    def test_validator_rejects_bad_alias_collision(self):
        bad = copy.deepcopy(self.data)
        next(s for s in bad["sources"] if s["id"] == "lpr1Bryansk_alarm")["aliases"] = ["mchs11"]
        errors = sr.validate_registry(bad)
        self.assertTrue(any("collides with source id" in e for e in errors), errors)


if __name__ == "__main__":
    unittest.main()
