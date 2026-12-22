# -*- coding: utf-8 -*-
"""
mchs_connector.py — коннектор «Карта опасности» (v0.5, разведка: ГУ МЧС + агрегаторы)
t.me/s/<канал> -> парсер -> snapshot.json (массив записей, канон МЧС)

v0.5:
- перебор кандидатов mchs01..mchs92 с привязкой кода ОКАТО -> ISO-региона (mode single);
- агрегаторы (сеть «Радар», «БПЛА Россия» и др., mode names): посты содержат НАЗВАНИЯ
  регионов словами -> мульти-парсер по словарю корней названий (все субъекты + новые регионы);
- отчёт channels_report.json.
После чистки мёртвых каналов оставить только живые и вернуть обычный 5-минутный цикл.

Запуск:
    python mchs_connector.py --out snapshot.json
    python mchs_connector.py --raw "Тамбовская область Ракетная опасность 🔎 Радар⚡️Россия"
Зависимости: только стандартная библиотека Python 3.8+.
"""
import re, json, sys, argparse, urllib.request, urllib.error
from datetime import datetime, timezone, timedelta

TZ = timezone(timedelta(hours=3))

# Код ОКАТО -> ISO-код полигона в regions.json (для каналов mchs<код>)
ISO_MAP = ("01 RU-AD,02 RU-BA,03 RU-BU,04 RU-AL,05 RU-DA,06 RU-IN,07 RU-KB,08 RU-KL,09 RU-KC,"
           "10 RU-KR,11 RU-KO,12 RU-ME,13 RU-MO,14 RU-SA,15 RU-SE,16 RU-TA,17 RU-TY,18 RU-UD,"
           "19 RU-KH,20 RU-CE,21 RU-CU,22 RU-ALT,23 RU-KDA,24 RU-KYA,25 RU-PRI,26 RU-STA,"
           "27 RU-KHA,28 RU-AMU,29 RU-ARK,30 RU-AST,31 RU-BEL,32 RU-BRY,33 RU-VLA,34 RU-VGG,35 RU-VLG,"
           "36 RU-VOR,37 RU-IVA,38 RU-IRK,39 RU-KGD,40 RU-KLU,41 RU-KAM,42 RU-KEM,43 RU-KIR,"
           "44 RU-KOS,45 RU-KGN,46 RU-KRS,47 RU-LEN,48 RU-LIP,49 RU-MAG,50 RU-MOS,51 RU-MUR,"
           "52 RU-NIZ,53 RU-NGR,54 RU-NVS,55 RU-OMS,56 RU-ORE,57 RU-ORL,58 RU-PNZ,59 RU-PER,"
           "60 RU-PSK,61 RU-ROS,62 RU-RYA,63 RU-SAM,64 RU-SAR,65 RU-SAK,66 RU-SVE,67 RU-SMO,"
           "68 RU-TAM,69 RU-TVE,70 RU-TOM,71 RU-TUL,72 RU-TYU,73 RU-ULY,75 RU-ZAB,76 RU-YAR,"
           "77 RU-MOW,78 RU-SPE,79 RU-YEV,83 RU-NEN,86 RU-KHM,87 RU-YAN,89 RU-CHU,91 RU-CR,92 RU-SEV")
ISO_BY_CODE = dict(pair.split() for pair in ISO_MAP.split(","))

# Все регионы, для которых есть полигон в assets/regions.json APK (85 кодов):
# 84 кода ISO_MAP + RU-KK. Записи с кодами без полигона (RU-KHER, RU-ZAP, RU-DNR, RU-LNR)
# в снапшот не попадают: строгий парсер APK при неизвестном region_code отбрасывает всю ленту.
ALLOWED_REGIONS = set(ISO_BY_CODE.values()) | {"RU-KK"}

# Особые имена каналов (не mchs<код>); mode=names — мульти-парсер по названиям регионов
CHANNELS_SPECIAL = {
    "radar_russia_monitor": {"mode": "names", "source": "Радар⚡️Россия (@radar_russia_monitor)"},
    "bplarussiaru": {"mode": "names", "source": "БПЛА Россия (@bplarussiaru)"},
    "radarrussiia": {"mode": "names", "source": "Радар Россия (@radarrussiia)"},
    "radar_plus_bpla": {"mode": "names", "source": "Радар+ БПЛА (@radar_plus_bpla)"},
    "radar_ru_russiaa": {"mode": "names", "source": "Радар Россия (@radar_ru_russiaa)"},
    "radar_moscoww": {"mode": "names", "source": "Радар Москва (@radar_moscoww)"},
    "radar_peterburg": {"mode": "names", "source": "Радар СПб (@radar_peterburg)"},
    "radar_rostovv": {"mode": "names", "source": "Радар Ростов (@radar_rostovv)"},
    "radar_bryanskk": {"mode": "names", "source": "Радар Брянск (@radar_bryanskk)"},
    "radar_ru_smolensk": {"mode": "names", "source": "Радар Смоленск (@radar_ru_smolensk)"},
    "radarb31": {"mode": "names", "source": "Радар Брянск (@radarb31)"},
    "operativno31": {"mode": "names", "source": "Оперштаб Белгородской области (@operativno31)"},
    "gusev_36": {"mode": "names", "source": "Гусев Воронеж (@gusev_36)"},
    "gubernator_46": {"mode": "names", "source": "Губернатор Курской области (@gubernator_46)"},
    "lpr1_bryansk_alarm": {"mode": "names", "source": "Брянск тревога (@lpr1_bryansk_alarm)"},
    "tularegion71": {"mode": "names", "source": "Тульская область (@tularegion71)"},
}

# Словарь корней названий регионов -> ISO-код полигона в regions.json (для мульти-парсера).
# Несколько корней через |. Регистр не важен, подстрочное совпадение по телу поста.
REGION_ROOTS = r"""RU-BEL белгородск
|RU-BRY брянск|RU-VLA владимирск|RU-VGG волгоградск|RU-VLG волого|RU-VOR воронежск
|RU-IVA иванов|RU-KLU калужск|RU-KLU калуга|RU-KOS костром|RU-KRS курск|RU-LIP липецк
|RU-MOW москва|RU-MOS московск|RU-ORL орловск|RU-RYA рязанск|RU-SMO смоленск
|RU-TAM тамбов|RU-TVE тверск|RU-TVL тверь|RU-TUL тульск|RU-YAR ярославск
|RU-BA башкортостан|RU-ME марий|RU-MO мордовия|RU-TA татарстан|RU-UD удмурт
|RU-CU чуваш|RU-KIR кировск|RU-NIZ нижегородск|RU-ORE оренбург|RU-PNZ пензенск|RU-PEN пенза
|RU-PER пермск|RU-PER пермский|RU-SAM самарск|RU-SAM самара|RU-SAR саратовск|RU-SAR саратов
|RU-ULY ульяновск|RU-KR карели|RU-KO коми|RU-ARK архангельск|RU-KGD калининградск
|RU-LEN ленинградск|RU-MUR мурманск|RU-NGR новгородск|RU-PSK псков|RU-SPE петербург
|RU-NEN ненецк|RU-AD адыге|RU-KL калмык|RU-KDA краснодарск|RU-KDA кубан|RU-CR крым
|RU-SEV севастопол|RU-DA дагестан|RU-IN ингуш|RU-KB кабардино|RU-KC карачаево|RU-SE осетия
|RU-STA ставропольск|RU-CE чечн|RU-CHE челябинск|RU-KGN курганск|RU-SVE свердловск
|RU-TYU тюменск|RU-KHM ханты|RU-YAN ямало|RU-ALT алтайск|RU-AL республик\w*\s+алтай
|RU-KYA красноярск|RU-IRK иркутск|RU-KEM кузбасс|RU-KEM кемеровск|RU-NVS новосибирск|RU-OMS омск
|RU-TOM томск|RU-BU буря|RU-SA якут|RU-PRI приморск|RU-KHA хабаровск|RU-AMU амурск
|RU-KAM камчатск|RU-MAG магадан|RU-SAK сахалин|RU-ZAB забайкал|RU-YEV еврейск
|RU-CHU чукотк|RU-KH хакас|RU-TY тыв|RU-LNR лнр|RU-DNR днр|RU-ZAP запорож|RU-KHER херсон
|RU-ROS ростовск|RU-AST астраханск"""

REGION_MAP = [
    (iso, re.compile(root.strip(), re.I))
    for iso, root in (pair.split(maxsplit=1) for pair in REGION_ROOTS.strip().split("|"))
]

DANGER_PATTERNS = [
    ("drone", "attack", re.compile(
        r"опасност\w+\s+атаки\s+бпла"
        r"|опасност\w+\s+атаки\s+беспилотн\w+\s+(?:летательн\w+\s+)?(?:аппарат\w*|средств\w*)"
        r"|опасност\w+\s+атаки\s+беспилотн\w+\s+воздушн\w+\s+судов", re.I)),
    ("drone", "attack", re.compile(r"угроз\w+\s+атаки\s+бпла", re.I)),
    ("drone", "warning", re.compile(r"беспилотн\w+\s+опасност\w*", re.I)),
    ("drone", "attack", re.compile(r"опасност\w+\s+по\s+бпла", re.I)),
    ("drone", "warning", re.compile(r"внимани\w+\s+по\s+бпла", re.I)),
    ("missile", None, re.compile(r"ракетн\w+\s+опасност\w*", re.I)),
    ("air", "warning", re.compile(r"воздушн\w+\s+тревог\w*", re.I)),
    ("air", "warning", re.compile(r"воздушн\w+\s+опасност\w*", re.I)),
    ("aviation", None, re.compile(r"авиационн\w+(?:\s+[а-яё\w]+){0,3}\s+опасност\w*", re.I)),
    ("aviation", None, re.compile(r"бомбов\w+\s+опасност\w*", re.I)),
]
CANCEL_BEFORE = re.compile(r"(?:отбой|отмен\w+)[^.:!?\n]*?(опасност\w+|угроз\w+|тревог\w+)", re.I)
TIME_PAT = re.compile(r"\b([01]?\d|2[0-3])[:.]([0-5]\d)\b")
NOISE = re.compile(r"план\s+«?\s*ковер|ковра", re.I)
DIV_RE = re.compile(r'tgme_widget_message_text[^>]*>(.*?)</div>', re.S)
TAG_RE = re.compile(r"<[^>]+>")
IN_RE = re.compile(r"\bв\s+([А-ЯЁ][^.,!:]{4,120}?)(?=\s+\d{1,2}:\d{2}\b|\s*[.!?]|$)")

SCAN_DELAY_SEC = 1.5   # пауза между каналами в разведочном прогоне

# TTL сигнала (минуты): если последний активный пост по региону старше этого срока,
# сигнал исключается из снапшота (отбой мог вылететь из окна последних постов).
# Посты-напоминания («опасность сохраняется») обновляют время жизни.
TTL_MIN = 120

MSG_WRAP = "tgme_widget_message_wrap"
TIME_RE = re.compile(r'datetime="([^"]+)"')


def _build_alive_mchs():
    """Живые каналы ГУ МЧС: подтверждены разведкой 21-22.12.2026 (есть посты в t.me/s).
    Коды без постов (канал не существует или оповещения в Max) исключены."""
    alive_codes = [11, 28, 29, 30, 31, 32, 33, 34, 35, 36, 39, 40, 46, 51, 52, 54, 55, 58, 66, 77, 86]
    return {f"mchs{c}": {"mode": "single", "region_code": ISO_BY_CODE[f"{c:02d}"],
                         "source": f"ГУ МЧС @mchs{c} (автопоиск)"} for c in alive_codes}


def build_candidates():
    """Только живые каналы: подтверждённые МЧС + агрегаторы."""
    channels = _build_alive_mchs()
    channels.update({k: {"mode": v["mode"], "source": v["source"]}
                     for k, v in CHANNELS_SPECIAL.items()})
    return channels


def _detect_regions(text):
    """Возвращает список ISO-кодов регионов, упомянутых в тексте (по словарю корней)."""
    seen = []
    for iso, pat in REGION_MAP:
        if pat.search(text) and iso not in seen:
            seen.append(iso)
    return seen


# Маркеры оккупированных территорий (Запорожская/Херсонская обл.): пост с таким маркером
# пропускается целиком до маппинга по словарю: имена населённых пунктов (Приморск и т.п.)
# совпадают с названиями российских регионов -> ложные срабатывания.
OCCLUDED_MARKERS = ("Мелитополь", "Бердянск", "Акимовка", "Геническ", "Токмак", "Энергодар",
                    "Мариуполь", "Каменка-Днепровская", "Запорожск")

def parse_post(text, default_region=None):
    """Пост -> события. Для single-канала события без региона получают default_region."""
    marker_hit = next((m for m in OCCLUDED_MARKERS if m in text), None)
    if marker_hit:
        print(f"      [SKIP-OCCLUDED] маркер: {marker_hit} — пост про оккуп. территорию, пропущен")
        return []
    events = []
    for seg in re.split(r"(?<=[.!?])\s+|\n+", text.strip()):
        if not seg.strip() or NOISE.search(seg):
            continue
        found = [(d, l) for d, l, p in DANGER_PATTERNS if p.search(seg)]
        if not found:
            continue
        cancel = bool(CANCEL_BEFORE.search(seg)) or bool(re.match(r"^\s*(отбой|отмен\w+)", seg, re.I))
        tm = TIME_PAT.search(seg)
        time_str = f"{int(tm.group(1)):02d}:{tm.group(2)}" if tm else None
        isos = _detect_regions(seg)
        if not isos:
            isos = [default_region]
        note = m.group(1).strip() if (m := IN_RE.search(seg)) else seg[:120]
        for d, l in found:
            for iso in isos:
                events.append({"region_code": iso, "danger_type": d, "level": l,
                               "status": "cancel" if cancel else "active",
                               "time": time_str, "regions_raw": note})
    return events


def fetch_channel_messages(channel):
    """Список (datetime|None, текст) по постам в веб-превью канала."""
    url = f"https://t.me/s/{channel}"
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
    try:
        html = urllib.request.urlopen(req, timeout=20).read().decode("utf-8", "ignore")
    except urllib.error.HTTPError as e:
        raise RuntimeError(f"HTTP {e.code}")
    msgs = []
    for block in html.split(MSG_WRAP)[1:]:  # каждый пост — свой блок разметки
        m_text = DIV_RE.search(block)
        if not m_text:
            continue
        text = TAG_RE.sub(" ", m_text.group(1)).strip()
        dt = None
        m_time = TIME_RE.search(block)
        if m_time:
            try:
                dt = datetime.fromisoformat(m_time.group(1))
            except ValueError:
                dt = None
        msgs.append((dt, text))
    return msgs


def fetch_channel_posts(channel):
    return [text for _, text in fetch_channel_messages(channel)]


def consolidate(events, cfg, now=None):
    """Активные/отбой -> активное состояние. Отбой снимает парный активный сигнал того же типа.
    Сигнал со временем поста старше TTL_MIN исключается (отбой мог вылететь из окна постов)."""
    now = now or datetime.now(TZ)
    state = {}
    for dt, e in events:
        key = e["region_code"]
        if e["status"] == "cancel":
            state.pop(key, None)
        else:
            state[key] = (dt, e)
    out = []
    for rc, (dt, e) in state.items():
        if rc is None:
            continue  # событие без региона не попадает в снапшот
        if dt is not None and (now - dt).total_seconds() > TTL_MIN * 60:
            continue  # сигнал истёк: активный пост старше TTL, отбоя не дождались
        level = e["level"] or "attack"  # missile/aviation: канона уровней нет -> максимальный
        out.append({"region_code": rc, "danger_type": e["danger_type"], "level": level,
                    "status": "active", "updated_at": now.isoformat(timespec="seconds"),
                    "activated_at": dt.astimezone(TZ).strftime("%H:%M") if dt else e["time"],
                    "source": cfg["source"], "note": e["regions_raw"]})
    return out


def scan_channel(channel, cfg):
    entry = {"channel": channel, "mode": cfg["mode"], "posts": 0, "events": 0, "regions": 0, "status": "ok"}
    try:
        texts = fetch_channel_posts(channel)
    except Exception as ex:
        entry["status"] = "not_found" if "404" in str(ex) else "error"
        entry["error"] = str(ex)
        return [], entry
    entry["posts"] = len(texts)
    events = []
    for dt, text in fetch_channel_messages(channel):
        for e in parse_post(text, default_region=cfg.get("region_code")):
            events.append((dt, e))
    items = consolidate(events, cfg)
    entry["events"] = len(events)
    entry["regions"] = len(items)
    if entry["posts"] == 0:
        entry["status"] = "empty"
    return items, entry


LEVEL_ORDER = {"warning": 0, "attack": 1}


def source_priority(source):
    """Чем меньше число — тем выше доверие источника при дедупликации."""
    s = source.lower()
    if "мчс" in s:
        return 0  # официальный канал ГУ МЧС
    if any(k in s for k in ("оперштаб", "губернатор", "тревога", "область")):
        return 1  # официальные/полуофициальные региональные
    if "радар" in s:
        return 2  # мониторинговая сеть «Радар»
    return 3      # прочие агрегаторы


def dedup(items):
    """Один (регион, тип сигнала) — одна запись. Приоритет: МЧС > губернатор/оперштаб >
    Радар > прочие; при равном приоритете — более серьёзный уровень."""
    best = {}
    for it in items:
        key = (it["region_code"], it["danger_type"])
        cur = best.get(key)
        if cur is None:
            best[key] = it
            continue
        p_new, p_cur = source_priority(it["source"]), source_priority(cur["source"])
        if p_new < p_cur:
            best[key] = it
        elif p_new == p_cur and LEVEL_ORDER.get(it["level"], 0) > LEVEL_ORDER.get(cur["level"], 0):
            best[key] = it
    return sorted(best.values(), key=lambda x: (x["region_code"], x["danger_type"]))


def build_snapshot(channels=None, out="snapshot.json", report=None):
    channels = channels or build_candidates()
    items = []
    report_rows = []
    for i, (ch, cfg) in enumerate(channels.items()):
        if i and SCAN_DELAY_SEC:
            import time
            time.sleep(SCAN_DELAY_SEC)
        ch_items, entry = scan_channel(ch, cfg)
        items.extend(ch_items)
        report_rows.append(entry)
        print(f"[{entry['status'].upper():9}] @{ch:22} {entry['mode']:6} постов {entry['posts']:3} "
              f"событий {entry['events']:3} регионов {entry['regions']:2} {entry.get('error', '')}")
    dropped = [it for it in items if it.get("region_code") not in ALLOWED_REGIONS]
    if dropped:
        codes = sorted({it["region_code"] for it in dropped if it["region_code"]})
        print(f"[SKIP] скрыто {len(dropped)} записей без полигона в regions.json: {', '.join(codes)}")
    items = [it for it in items if it.get("region_code") in ALLOWED_REGIONS]
    dedup_items = dedup(items)
    with open(out, "w", encoding="utf-8") as f:
        json.dump(dedup_items, f, ensure_ascii=False, indent=2)
    print(f"[OK] {out}: активных сигналов {len(dedup_items)} после дедупликации "
          f"(до: {len(items)}, формат: массив записей)")
    if report:
        rep = {"generated_at": datetime.now(TZ).isoformat(timespec="seconds"), "channels": report_rows}
        with open(report, "w", encoding="utf-8") as f:
            json.dump(rep, f, ensure_ascii=False, indent=1)
        print(f"[OK] {report}: каналов {len(report_rows)}, с данными "
              f"{sum(1 for r in report_rows if r['status'] == 'ok')}")
    return dedup_items


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("--channel", help="один канал (без @)")
    ap.add_argument("--out", default="snapshot.json")
    ap.add_argument("--report", default="channels_report.json", help="отчёт разведки (или '' чтобы не писать)")
    ap.add_argument("--raw", help="проверка одной строки текста поста")
    args = ap.parse_args()
    if args.raw:
        print(json.dumps(parse_post(args.raw), ensure_ascii=False, indent=2))
    elif args.channel:
        cands = build_candidates()
        if args.channel not in cands:
            sys.exit(f"канал {args.channel} не найден среди кандидатов")
        build_snapshot({args.channel: cands[args.channel]}, args.out)
    else:
        build_snapshot(out=args.out, report=args.report or None)
