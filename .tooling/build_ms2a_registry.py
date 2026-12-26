"""Сборка реестра подтверждённых MAX-ссылок MS-2a из результатов GET-верификации."""
import json
import sys
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / ".tooling" / "ms2a"
OUT = ROOT / "reports" / "multisrc-ms2a-max-registry.json"

# url -> metadata. Волны: 15 + 15 каналов.
META = {
    "https://max.ru/id5027285419_gos": (1, "RU-MOS", "Московская область", "РСЧС", "пример TZ 1.1; известен из MAX-аудита 26.12"),
    "https://max.ru/id6671173115_gos": (1, "RU-SVE", "Свердловская область", "РСЧС", "пример TZ 1.1; известен из MAX-аудита 26.12"),
    "https://max.ru/mchs_astrakhan": (1, "RU-AST", "Астраханская область", "МЧС", "Telegram @mchs30: пост 11.11.2026 «Официальный канал … теперь в МАХ»"),
    "https://max.ru/id3328103193_gos": (1, "RU-VLA", "Владимирская область", "МЧС", "Telegram @mchs33: ссылки MAX в постах (RSS-зеркало)"),
    "https://max.ru/id3525143533_gos": (1, "RU-VLG", "Вологодская область", "МЧС", "Telegram @mchs35: ссылки MAX в постах (RSS-зеркало)"),
    "https://max.ru/mchs_bryansk": (1, "RU-BRY", "Брянская область", "МЧС", "поиск по публичному имени; описание страницы «Официальный канал ГУ МЧС России по Брянской области»"),
    "https://max.ru/mchs36": (1, "RU-VOR", "Воронежская область", "МЧС", "Telegram @mchs36: посты «Не теряй нас — мы в МАХ»"),
    "https://max.ru/id4027066486_gos": (1, "RU-KLU", "Калужская область", "МЧС", "Telegram @mchs40: ссылки MAX в постах (RSS-зеркало)"),
    "https://max.ru/mchs_10": (1, "RU-KR", "Республика Карелия", "МЧС", "MAX mchs_official: пересылка «МЧС Карелии»; ссылка max.ru/mchs_10"),
    "https://max.ru/id4401049191_gos": (1, "RU-KOS", "Костромская область", "МЧС", "MAX mchs_official: ссылка в посте «МЧС России, итоги за неделю»"),
    "https://max.ru/channel_mchskursk46": (1, "RU-KRS", "Курская область", "МЧС", "MAX mchs_official: ссылка в посте «МЧС России, итоги за неделю»"),
    "https://max.ru/id7710566322_gos": (1, "RU-MOW", "Москва", "МЧС", "MAX mchs_official / страница ГУ МЧС; описание и титул «МЧС Москвы»"),
    "https://max.ru/mchs_crimea": (1, "RU-CR", "Республика Крым", "МЧС", "поиск по публичному имени; описание «Официальный канал ГУ МЧС России по Республике Крым»"),
    "https://max.ru/mchs_murmansk": (1, "RU-MUR", "Мурманская область", "МЧС", "поиск по публичному имени; описание «Официальный канал ГУ МЧС России по Мурманской области»"),
    "https://max.ru/mchs52": (1, "RU-NIZ", "Нижегородская область", "МЧС", "Telegram @mchs52: подтверждён MAX-канал по имени; описание «Официальный канал ГУ МЧС …»"),
    "https://max.ru/id5836013273_gos": (2, "RU-PNZ", "Пензенская область", "МЧС", "Telegram @mchs58: пост 04.12.2026 «Подпишись в MAX на ГУ МЧС России по Пензенской области»"),
    "https://max.ru/mchsprikamia": (2, "RU-PER", "Пермский край", "МЧС", "MAX mchs_official: пересылка «МЧС Пермского края»; описание страницы"),
    "https://max.ru/id6672176609_gos": (2, "RU-SVE", "Свердловская область", "МЧС", "Telegram @mchs66: посты «Главное управление МЧС России по Свердловской области в MAX»"),
    "https://max.ru/mchs_smolensk": (2, "RU-SMO", "Смоленская область", "МЧС", "поиск по публичному имени; описание «Официальный канал ГУ МЧС России по Смоленской области»"),
    "https://max.ru/mchs31": (2, "RU-BEL", "Белгородская область", "МЧС", "Telegram @mchs31: ссылки MAX в постах (RSS-зеркало)"),
    "https://max.ru/mchs_54": (2, "RU-NVS", "Новосибирская область", "МЧС", "Telegram @mchs54: ссылки MAX в постах (RSS-зеркало)"),
    "https://max.ru/mchsdnr": (2, "RU-DNR", "Донецкая Народная Республика", "МЧС", "MAX mchs_official: пересылка «МЧС ДНР»"),
    "https://max.ru/id2466154948_gos": (2, "RU-KYA", "Красноярский край", "МЧС", "MAX mchs_official: пересылка «МЧС Красноярского края»"),
    "https://max.ru/id2721120700_gos": (2, "RU-KHA", "Хабаровский край", "МЧС", "MAX mchs_official: ссылка в посте «МЧС России, итоги за неделю»"),
    "https://max.ru/id6829009430_gos": (2, "RU-TAM", "Тамбовская область", "МЧС", "MAX mchs_official: ссылка в посте «МЧС России, итоги за неделю»"),
    "https://max.ru/Hinshtein": (2, "RU-KRS", "Курская область", "глава региона", "Telegram @gubernator_46: ссылка «Александр Хинштейн в своем канале в MAX»"),
    "https://max.ru/kurskadm": (2, "RU-KRS", "Курская область", "глава/правительство", "Telegram @gubernator_46: ссылка «Курская область на связи в MAX»; описание «Правительство Курской области»"),
    "https://max.ru/operativno31": (2, "RU-BEL", "Белгородская область", "оперштаб", "Telegram @operativno31: ссылка MAX в описании канала (RSS-зеркало)"),
    "https://max.ru/tularegion71": (2, "RU-TUL", "Тульская область", "глава/правительство", "Telegram @tularegion71: описание «MAX: max.ru/tularegion71» (RSS-зеркало)"),
    "https://max.ru/PushilinDenis": (2, "RU-DNR", "Донецкая Народная Республика", "глава региона", "MAX mchs_official: ссылка на канал главы ДНР в посте"),
}
TZ_CODES = set("RU-AST RU-BRY RU-VLA RU-VGG RU-VLG RU-VOR RU-DA RU-IVA RU-IN RU-KB RU-KGD RU-KL RU-KLU RU-KC RU-KR RU-KIR RU-KOS RU-KDA RU-CR RU-KRS RU-MO RU-MOW RU-MUR RU-NIZ RU-NGR RU-PNZ RU-PER RU-PSK RU-BA RU-SE RU-ROS RU-RYA RU-SAM RU-SPE RU-SAR RU-SVE RU-SEV RU-SMO RU-STA RU-UD RU-ULY RU-YAR".split())


def load_results():
    best = {}
    for f in sorted(BASE.glob("verified-*.json")):
        for r in json.loads(f.read_text(encoding="utf-8")):
            if "error" in r or not r.get("title"):
                continue
            if r.get("timestamps_count", 0) == 0:
                continue
            if "MAX — быстрое и легкое" in r["title"]:
                continue
            old = best.get(r["url"])
            if old is None or r.get("timestamps_count", 0) > old.get("timestamps_count", 0):
                best[r["url"]] = r
    return best


def main():
    sys.stdout.reconfigure(encoding="utf-8")
    best = load_results()
    now = datetime.now(timezone.utc)
    waves = {1: [], 2: []}
    for url, (wave, code, region_name, category, discovery) in META.items():
        r = best[url]
        latest = datetime.fromisoformat(r["latest_post_at"])
        age_h = (now - latest).total_seconds() / 3600
        entry = {
            "wave": wave,
            "id": url.rsplit("/", 1)[-1],
            "display_name": r["title"],
            "url": url,
            "region_code": code,
            "region_name": region_name,
            "category": category,
            "in_tz_1_1_list": code in TZ_CODES,
            "status": "confirmed_official",
            "verification_level": (
                "page_metadata_only"
                if "поиск по публичному имени" in discovery
                else "official_cross_link"
            ),
            "official_evidence": discovery,
            "description": r.get("description"),
            "followers": r.get("followers"),
            "observation_at_utc": r.get("fetched_at_utc"),
            "latest_post_at": r.get("latest_post_at"),
            "first_observed_post_at": r.get("oldest_visible_post_at"),
            "oldest_visible_post_at": r.get("oldest_visible_post_at"),
            "posts_on_page": r.get("timestamps_count"),
            "live_7d": age_h <= 168,
            "age_hours_at_observation": round(age_h, 2),
        }
        waves[wave].append(entry)
    ref = []
    ref_meta = {
        "https://max.ru/mchs_official": ("федеральный МЧС России", "не региональный источник; справочно"),
        "https://max.ru/agpsmchs": ("Академия ГПС МЧС России", "учебное заведение; не региональный источник оповещения"),
        "https://max.ru/id7107132620_gos": ("Всё о безопасности", "федеральный проект; не региональный источник; обнаружен в посте Тульской области"),
        "https://max.ru/channel_mchs_msk_center": ("МЧС Москвы по ЦАО", "окружной подканал; не включён в основную региональную волну"),
    }
    for url, (title, reason) in ref_meta.items():
        r = best.get(url)
        if r:
            ref.append({"url": url, "display_name": r["title"], "role": title, "reason": reason, "latest_post_at": r.get("latest_post_at"), "followers": r.get("followers")})
    trio = []
    for url, label in [("https://max.ru/LPRalarm", "LPRalarm"), ("https://max.ru/radar_lnr", "radar_lnr"), ("https://max.ru/crimea_radar82", "crimea_radar82")]:
        r = best.get(url)
        if r:
            trio.append({"id": label, "url": url, "status": "http200_public_active_not_enabled", "display_name": r["title"], "latest_post_at": r.get("latest_post_at"), "first_observed_post_at": r.get("oldest_visible_post_at"), "followers": r.get("followers")})
        else:
            trio.append({"id": label, "url": url, "status": "http404_not_confirmed_not_enabled"})
    covered = sorted({e["region_code"] for w in waves.values() for e in w})
    doc = {
        "marker": "TZ-MULTISRC-V3-6601",
        "step": "MS-2a",
        "generated_at_utc": now.isoformat(),
        "method": "публичный GET max.ru с User-Agent Python-urllib/3.13 (SSR-лента); без cookies/авторизации/ботов; Chrome UA отдаёт SPA без постов",
        "waves": [{"wave": n, "channels": waves[n]} for n in (1, 2)],
        "verified_channels_total": sum(len(v) for v in waves.values()),
        "covered_region_codes": covered,
        "tz_1_1_codes": sorted(TZ_CODES),
        "covered_tz_1_1_codes": sorted(set(covered) & TZ_CODES),
        "uncovered_tz_1_1_codes": sorted(TZ_CODES - set(covered)),
        "reference_only_not_in_waves": ref,
        "disabled_tier_max_status": trio,
        "announced_links_404": [
            {"url": "https://max.ru/mchs29", "region": "RU-ARK", "evidence": "Telegram @mchs29 (RSS-зеркало): пост 02.01.2026 «Мы переехали в MAX!» → max.ru/mchs29", "status": "HTTP404 at check; не подтверждён, не включать"},
            {"url": "https://max.ru/mchskursk46", "region": "RU-KRS", "evidence": "старый вариант имени; текущий подтверждённый — channel_mchskursk46", "status": "HTTP404"},
            {"url": "https://max.ru/radar_lnr", "region": "RU-LNR", "evidence": "известный disabled-tier id; MAX-эквивалент не подтверждён", "status": "HTTP404"},
        ],
        "not_verified_regions_note": "25 кодов списка ТЗ 1.1 не получили подтверждённую MAX-ссылку в этой волне; не выдумывать и не включать до ручной верификации.",
    }
    OUT.write_text(json.dumps(doc, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print("wrote", OUT, "total", doc["verified_channels_total"], "covered", len(covered), "tz", len(doc["covered_tz_1_1_codes"]), "uncovered", len(doc["uncovered_tz_1_1_codes"]))
    for n in (1, 2):
        print("WAVE", n, len(waves[n]))
        for e in waves[n]:
            print(" ", e["id"], "|", e["region_code"], "|", e["display_name"], "|", e["category"], "| latest", e["latest_post_at"], "| first", e["first_observed_post_at"])


if __name__ == "__main__":
    main()
