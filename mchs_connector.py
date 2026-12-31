# -*- coding: utf-8 -*-
"""
mchs_connector.py — коннектор «Карта опасности» v0.4 (городские события + новые территории)
t.me/s/<канал> -> парсер -> snapshot.json (массив записей, канон МЧС)

v0.4 (задача B, 23.12.2026):
- фильтр [SKIP-OCCLUDED] удалён; механизм общего [SKIP] оставлен для будущих территорий;
- городские события: place=название города для перечисленных городов и place=null для области;
  из одного поста создаётся либо только городской, либо только областной уровень;
- ключ дедупликации: (region_code, danger_type, activated_at, place);
- два новых канала ЛНР/ДНР и Херсон/Запорожье (mode names), новые формулировки БПЛА/ФПВ/МРШ;
- отбой города гасит только город, отбой области не трогает активные города;
- TTL, activated_at и отчёт channels_report.json сохранены.

TODO(v0.4): официальные MAX-каналы новых территорий (РСЧС ЛНР max.ru/LPRalarm,
Минрегбез Запорожья, Херсон — служба 109) здесь НЕ читаются — известное ограничение.

Запуск:
    python mchs_connector.py --out snapshot.json
    python mchs_connector.py --raw "Тамбовская область Ракетная опасность 🔎 Радар⚡️Россия"
Зависимости: только стандартная библиотека Python 3.8+.
"""
import re, json, sys, argparse, urllib.request, urllib.error
from pathlib import Path
from datetime import datetime, timezone, timedelta

import max_adapter
import corroboration as corr

TZ = timezone(timedelta(hours=3))


def _canonical_activated_at(dt, time_text, now):
    """activated_at снапшота: ISO-8601 с явным +03:00 (время каналов)."""
    if dt is not None:
        if dt.tzinfo is None:
            dt = dt.replace(tzinfo=TZ)
        return dt.astimezone(TZ).isoformat(timespec="seconds")
    if time_text:
        try:
            hour, minute = (int(part) for part in time_text.split(":"))
            candidate = now.astimezone(TZ).replace(hour=hour, minute=minute, second=0, microsecond=0)
            if candidate > now:
                candidate -= timedelta(days=1)
            return candidate.isoformat(timespec="seconds")
        except (TypeError, ValueError):
            return None
    return None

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

# [SKIP] — общий защитный механизм для будущих территорий без полигона в APK.
# В v0.9.4 полигоны новых территорий уже есть (задачи A/C), поэтому они разрешены.
NEW_TERRITORIES = {"RU-DNR", "RU-LNR", "RU-KHER", "RU-ZAP"}
ALLOWED_REGIONS = set(ISO_BY_CODE.values()) | {"RU-KK"} | NEW_TERRITORIES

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
    "gubernator_46": {"mode": "names", "source": "Губернатор Курской области (@gubernator_46)", "source_type": "official"},
    "tularegion71": {"mode": "names", "source": "Тульская область (@tularegion71)"},
    # LPR1 22.12.2026 перешёл на имена без подчёркивания после lpr1.
    # Старый lpr1_bryansk_alarm формально отвечал HTTP 200, но владелец сети
    # объявил прежние региональные каналы не относящимися к ресурсу.
    "lpr1Bryansk_alarm": {"mode": "names", "source": "Брянск тревога (@lpr1Bryansk_alarm)"},
    # Новые территории: один канал на пару территорий, строгий scope по разрешённым кодам.
    "Lpr1LDPR_alarm": {
        "mode": "names",
        "source": "ЛНР/ДНР оповещения (@Lpr1LDPR_alarm)",
        "allowed_regions": ("RU-DNR", "RU-LNR"),
    },
    "lpr1Kherson_alarm": {
        "mode": "names",
        "source": "Херсон/Запорожье оповещения (@lpr1Kherson_alarm)",
        "allowed_regions": ("RU-ZAP", "RU-KHER"),
    },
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
|RU-TOM томск|RU-BU буря|RU-SA якут|RU-PRI приморск\w*\s+край|RU-PRI приморь|RU-KHA хабаровск|RU-AMU амурск
|RU-KAM камчатск|RU-MAG магадан|RU-SAK сахалин|RU-ZAB забайкал|RU-YEV еврейск
|RU-CHU чукотк|RU-KH хакас|RU-TY тыв|RU-LNR лнр|RU-LNR лднр|RU-LNR луганск\w*\s+народн|RU-DNR днр|RU-DNR донецк\w*\s+народн|RU-ZAP запорожск\w*\s+област|RU-ZAP запорожь|RU-KHER херсон
|RU-ROS ростовск|RU-AST астраханск"""

REGION_MAP = [
    (iso, re.compile(root.strip(), re.I))
    for iso, root in (pair.split(maxsplit=1) for pair in REGION_ROOTS.strip().split("|"))
]

# Словарь населённых пунктов для городского уровня v0.4: (ISO-регион, канон place, regex).
# В new-territories каналах город в тексте важнее областной метки: из поста с городами
# создаются только городские события, областное (place=null) не создаётся.
# Сначала проверяются более длинные названия (Приморский Посад раньше Приморска).
_PLACE_PATTERNS = [
    # Белгородская область — только Шебекино и Новая Таволжанка (решение владельца).
    ("RU-BEL", "Шебекино", r"шебекин\w*"),
    ("RU-BEL", "Новая Таволжанка", r"(?:нов\w*\s+)?таволжанк\w*"),
    # Ростовская область: Донецк Ростовский не должен становиться ДНР-городом.
    ("RU-ROS", "Донецк Ростовский", r"донецк\s+ростовск\w*"),
    # Донецкая Народная Республика.
    ("RU-DNR", "Донецк", r"донецк(?:а|е|у|ом)?"),
    ("RU-DNR", "Макеевка", r"макеев\w*"),
    ("RU-DNR", "Горловка", r"горлов\w*"),
    ("RU-DNR", "Мариуполь", r"мариупол\w*"),
    ("RU-DNR", "Енакиево", r"енакиев\w*"),
    ("RU-DNR", "Шахтёрск", r"шахт[её]рск\w*"),
    ("RU-DNR", "Торез", r"торез\w*"),
    ("RU-DNR", "Снежное", r"снежн\w*"),
    ("RU-DNR", "Харцызск", r"харцызск\w*"),
    ("RU-DNR", "Иловайск", r"иловайск\w*"),
    ("RU-DNR", "Амвросиевка", r"амвросиевк\w*"),
    ("RU-DNR", "Старобешево", r"старобешев\w*"),
    ("RU-DNR", "Тельманово", r"тельманов\w*"),
    ("RU-DNR", "Новоазовск", r"новоазовск\w*"),
    ("RU-DNR", "Волноваха", r"волновах\w*"),
    ("RU-DNR", "Дзержинск", r"дзержинск\w*"),
    ("RU-DNR", "Артёмовск", r"арт[её]мовск\w*"),
    ("RU-DNR", "Дебальцево", r"дебальцев\w*"),
    ("RU-DNR", "Углегорск", r"углегорск\w*"),
    ("RU-DNR", "Спартак", r"спартак\w*"),
    ("RU-DNR", "Красногоровка", r"красногоров\w*"),
    ("RU-DNR", "Кировское", r"кировское"),
    ("RU-DNR", "Юнокоммунаровск", r"юнокоммунаровск\w*"),
    ("RU-DNR", "Новая Полтавка", r"нов\w*\s+полтавк\w*"),
    ("RU-DNR", "Корсунь", r"корсун\w*"),
    ("RU-DNR", "Карло", r"карло"),
    ("RU-DNR", "Гольмовский", r"гольмовск\w*"),
    ("RU-DNR", "Зайцево", r"зайцев\w*"),
    ("RU-DNR", "Мангуш", r"мангуш\w*"),
    ("RU-DNR", "Урзуф", r"урзуф\w*"),
    ("RU-DNR", "Воздвиженка", r"воздвиженк\w*"),
    ("RU-DNR", "Прогресс", r"прогресс\w*"),
    # Луганская Народная Республика.
    ("RU-LNR", "Луганск", r"луганск(?:а|е|у|ом)?"),
    ("RU-LNR", "Алчевск", r"алчевск\w*"),
    ("RU-LNR", "Стаханов", r"стаханов\w*"),
    ("RU-LNR", "Брянка", r"брянк\w*"),
    ("RU-LNR", "Кировск", r"кировск\w*"),
    ("RU-LNR", "Первомайск", r"первомайск\w*"),
    ("RU-LNR", "Красный Луч", r"красн\w*\s+луч\w*"),
    ("RU-LNR", "Антрацит", r"антрацит\w*"),
    ("RU-LNR", "Ровеньки", r"ровеньк\w*"),
    ("RU-LNR", "Свердловск", r"свердловск\w*"),
    ("RU-LNR", "Краснодон", r"краснодон\w*"),
    ("RU-LNR", "Молодогвардейск", r"молодогвардейск\w*"),
    ("RU-LNR", "Суходольск", r"суходольск\w*"),
    ("RU-LNR", "Лисичанск", r"лисичанск\w*"),
    ("RU-LNR", "Северодонецк", r"северодонецк\w*"),
    ("RU-LNR", "Рубежное", r"рубежн\w*"),
    ("RU-LNR", "Сватово", r"сватов\w*"),
    ("RU-LNR", "Кременная", r"кременн\w*"),
    ("RU-LNR", "Старобельск", r"старобельск\w*"),
    ("RU-LNR", "Лутугино", r"лутугин\w*"),
    ("RU-LNR", "Зимогорье", r"зимогор\w*"),
    ("RU-LNR", "Перевальск", r"перевальск\w*"),
    ("RU-LNR", "Счастье", r"счасть\w*"),
    ("RU-LNR", "Новосветловка", r"новосветловк\w*"),
    ("RU-LNR", "Изварино", r"изварин\w*"),
    ("RU-LNR", "Родаково", r"родаков\w*"),
    ("RU-LNR", "Тепличный", r"тепличн\w*"),
    ("RU-LNR", "Мирный", r"мирн(?:ый|ого|ому|ом)"),
    ("RU-LNR", "Роскошное", r"роскошн\w*"),
    ("RU-LNR", "Белое", r"белое"),
    ("RU-LNR", "Алмазная", r"алмазн\w*"),
    ("RU-LNR", "Зоринск", r"зоринск\w*"),
    ("RU-LNR", "Белокуракино", r"белокуракин\w*"),
    ("RU-LNR", "Троицкое", r"троицк\w*"),
    ("RU-LNR", "Запорожское", r"запорожское"),
    ("RU-LNR", "Марковка", r"марковк\w*"),
    ("RU-LNR", "Беловодск", r"беловодск\w*"),
    ("RU-LNR", "Новопсков", r"новопсков\w*"),
    ("RU-LNR", "Новоайдар", r"новоайдар\w*"),
    ("RU-LNR", "Трехизбенка", r"трехизбенк\w*"),
    ("RU-LNR", "Придорожное", r"придорожн\w*"),
    ("RU-LNR", "Хрящеватое", r"хр[ея]щеват\w*"),
    ("RU-LNR", "Горское", r"горское"),
    ("RU-LNR", "Новотошковское", r"новотошковск\w*"),
    ("RU-LNR", "Попасная", r"попасн\w*"),
    ("RU-LNR", "Тарасовка", r"тарасовк\w*"),
    ("RU-LNR", "Фрунзе", r"фрунзе"),
    ("RU-LNR", "Свистуновка", r"свистуновк\w*"),
    ("RU-LNR", "Шовкуновка", r"шовкуновк\w*"),
    ("RU-LNR", "Подгоровка", r"подгоровк\w*"),
    ("RU-LNR", "Курячевка", r"курячевк\w*"),
    # Запорожская область.
    ("RU-ZAP", "Мелитополь", r"мелитопол\w*"),
    ("RU-ZAP", "Бердянск", r"бердян\w*"),
    ("RU-ZAP", "Токмак", r"токмак\w*"),
    ("RU-ZAP", "Васильевка", r"васильевк\w*"),
    ("RU-ZAP", "Акимовка", r"акимовк\w*"),
    ("RU-ZAP", "Приморский Посад", r"приморск\w*\s+посад\w*"),
    ("RU-ZAP", "Приморск", r"приморск(?:а|е|у|ом)?"),
    ("RU-ZAP", "Приазовское", r"приазовск\w*"),
    ("RU-ZAP", "Владимировка", r"владимировк\w*"),
    ("RU-ZAP", "Новобогдановка", r"новобогданов\w*"),
    ("RU-ZAP", "Терпенье", r"терпень\w*"),
    ("RU-ZAP", "Вознесенка", r"вознесенк\w*"),
    ("RU-ZAP", "Астраханка", r"астраханк\w*"),
    ("RU-ZAP", "Мирное", r"мирное"),
    ("RU-ZAP", "Энергодар", r"энергодар\w*"),
    ("RU-ZAP", "Молочанск", r"молочанск\w*"),
    ("RU-ZAP", "Осипенко", r"осипенк\w*"),
    ("RU-ZAP", "Червоное Поле", r"червон\w*\s+пол\w*"),
    ("RU-ZAP", "Каменка-Днепровская", r"каменк\w*\s*[-–—]?\s*днепровск\w*"),
    ("RU-ZAP", "Днепрорудное", r"днепрорудн\w*"),
    ("RU-ZAP", "Пологи", r"полог\w*"),
    ("RU-ZAP", "Бановка", r"бановк\w*"),
    ("RU-ZAP", "Строгановка", r"строгановк\w*"),
    ("RU-ZAP", "Орловка", r"орловк\w*"),
    ("RU-ZAP", "Инзовка", r"инзовк\w*"),
    ("RU-ZAP", "Новоконстантиновка", r"новоконстантиновк\w*"),
    ("RU-ZAP", "Розовка", r"розовк\w*"),
    ("RU-ZAP", "Работино", r"работин\w*"),
    ("RU-ZAP", "Новопокровка", r"новопокровк\w*"),
    ("RU-ZAP", "Андреевка", r"андреевк\w*"),
    ("RU-ZAP", "Дмитровка", r"дмитровк\w*"),
    ("RU-ZAP", "Грозовое", r"грозов\w*"),
    ("RU-ZAP", "Широкое", r"широк\w*"),
    ("RU-ZAP", "Гладкое", r"гладк\w*"),
    ("RU-ZAP", "Малоандроновка", r"малоандроновк\w*"),
    ("RU-ZAP", "Верхние Криница", r"верхн\w*\s+криниц\w*"),
    ("RU-ZAP", "Лесное", r"лесное"),
    ("RU-ZAP", "Великая Белозерка", r"велик\w*\s+белозерк\w*"),
    ("RU-ZAP", "Менчикуры", r"менчикур\w*"),
    ("RU-ZAP", "Веселое", r"веселое"),
    # Херсонская область.
    ("RU-KHER", "Херсон", r"херсон(?:а|е|у|ом)?"),
    ("RU-KHER", "Геническ", r"геническ\w*"),
    ("RU-KHER", "Новая Каховка", r"нов\w*\s+каховк\w*"),
    ("RU-KHER", "Каховка", r"каховк\w*"),
    ("RU-KHER", "Чонгар", r"чонгар\w*"),
    ("RU-KHER", "Каланчак", r"каланч\w*"),
    ("RU-KHER", "Хорлы", r"хорл\w*"),
    ("RU-KHER", "Скадовск", r"скадовск\w*"),
    ("RU-KHER", "Чаплынка", r"чаплынк\w*|чаплинк\w*"),
    ("RU-KHER", "Алешки", r"алешк\w*|олешк\w*"),
    ("RU-KHER", "Берислав", r"берислав\w*"),
    ("RU-KHER", "Новая Маячка", r"нов\w*\s+маячк\w*"),
    ("RU-KHER", "Голая Пристань", r"гол\w*\s+пристан\w*"),
    ("RU-KHER", "Новотроицкое", r"новотроицк\w*"),
    ("RU-KHER", "Новоалексеевка", r"новоалексеевк\w*"),
    ("RU-KHER", "Рыково", r"рыков\w*"),
    ("RU-KHER", "Генгорка", r"генгорк\w*"),
    ("RU-KHER", "Счастливцево", r"счастливцев\w*"),
    ("RU-KHER", "Стрелковое", r"стрелков\w*"),
    ("RU-KHER", "Атамань", r"атаман\w*"),
    ("RU-KHER", "Семихатка", r"семихатк\w*"),
    ("RU-KHER", "Казачьи Лагери", r"казачьи\s+лагер\w*"),
    ("RU-KHER", "Благодатное", r"благодатн\w*"),
    ("RU-KHER", "Корчма", r"корчм\w*"),
    ("RU-KHER", "Радостное", r"радостн\w*"),
    ("RU-KHER", "Софиевка", r"софиевк\w*"),
    ("RU-KHER", "Чкалово", r"чкалов\w*"),
    ("RU-KHER", "Новониколаевка", r"новониколаевк\w*"),
    ("RU-KHER", "Грушевка", r"грушевк\w*"),
    ("RU-KHER", "Преображенка", r"преображенк\w*|приображенк\w*"),
    ("RU-KHER", "Григоровка", r"григоровк\w*"),
    ("RU-KHER", "Лазурное", r"лазурн\w*"),
    ("RU-KHER", "Ясная Поляна", r"ясн\w*\s+полян\w*"),
    ("RU-KHER", "Старолукьяновка", r"старолукьяновк\w*"),
    ("RU-KHER", "Аскания Нова", r"аскани\w*\s+нов\w*"),
    ("RU-KHER", "Заозёрное", r"заоз[её]рн\w*"),
]

PLACE_RULES = sorted(
    [
        (region, place, re.compile(r"(?<!\w)(?:" + pattern + r")(?!\w)", re.I))
        for region, place, pattern in _PLACE_PATTERNS
    ],
    key=lambda item: len(item[1]),
    reverse=True,
)

DANGER_PATTERNS = [
    ("drone", "attack", re.compile(
        r"опасност\w*\s+атаки\s+(?:бпла|беспилотн\w+)", re.I)),
    ("drone", "attack", re.compile(
        r"угроз\w*(?:\s+[а-яё\w]+){0,2}\s+атаки\s+(?:бпла|беспилотн\w+)", re.I)),
    ("drone", "attack", re.compile(
        r"(?:опасност|тревог)\w*\s+по\s+[^.!?\n]{0,45}?(?:бпла|фпв|мрш)", re.I)),
    ("drone", "attack", re.compile(r"опасност\w*\s+(?:бпла|фпв|мрш)\b", re.I)),
    ("drone", "warning", re.compile(r"беспилотн\w*\s+опасност\w*", re.I)),
    ("drone", "warning", re.compile(r"внимани\w*\s+по\s+[^.!?\n]{0,30}?бпла", re.I)),
    ("drone", "warning", re.compile(r"внимани\w*\s+бпла", re.I)),
    ("missile", None, re.compile(r"ракетн\w*\s+опасност\w*", re.I)),
    # «авиационная ракетная бомбовая опасность» — составная; отбой должен снять оба типа.
    ("missile", None, re.compile(
        r"авиационн\w*\s+ракетн\w*(?:\s+бомбов\w*)?\s+опасност\w*", re.I)),
    ("air", "warning", re.compile(r"воздушн\w*\s+тревог\w*", re.I)),
    ("air", "warning", re.compile(r"воздушн\w*\s+опасност\w*", re.I)),
    ("aviation", None, re.compile(r"авиационн\w*(?:\s+[а-яё\w]+){0,4}\s+опасност\w*", re.I)),
    ("aviation", None, re.compile(r"бомбов\w*\s+опасност\w*", re.I)),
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
POST_ID_RE = re.compile(r'data-post="([^"]+)"')


def _build_alive_mchs():
    """Живые каналы ГУ МЧС: подтверждены разведкой 21-22.12.2026 (есть посты в t.me/s).
    Коды без постов (канал не существует или оповещения в Max) исключены."""
    alive_codes = [11, 28, 29, 30, 31, 32, 33, 34, 35, 36, 39, 40, 46, 51, 52, 54, 55, 58, 66, 77, 86]
    return {f"mchs{c}": {"mode": "single", "region_code": ISO_BY_CODE[f"{c:02d}"],
                         "source": f"ГУ МЧС @mchs{c} (автопоиск)"} for c in alive_codes}


def build_candidates():
    """Только живые каналы: подтверждённые МЧС + агрегаторы."""
    channels = _build_alive_mchs()
    channels.update({k: dict(v) for k, v in CHANNELS_SPECIAL.items()})
    channels.update(_build_max_official_channels())
    return channels


def _build_max_official_channels():
    """Включённые (enabled=true) official MAX-каналы боевого слоя из реестра."""
    path = Path(__file__).resolve().with_name("source_registry.json")
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return {}
    out = {}
    for source in data.get("sources", []):
        if (source.get("network") == "max" and source.get("role") == "official"
                and source.get("enabled") and "battle" in source.get("layers", [])):
            cfg = {
                "mode": "names",
                "source": source.get("display_name") or source["id"],
                "source_type": "official",
                "network": "max",
                "url": source["url"],
                "parser": "max_html",
            }
            regions = source.get("regions") or []
            if len(regions) == 1 and regions[0] != "*":
                cfg["region_code"] = regions[0]
            if regions and "*" not in regions:
                # Волна MAX-A: каждый региональный канал ограничен своими
                # регионами, как в staging; иначе возможны чужие регионы.
                cfg["allowed_regions"] = list(regions)
            cfg["binding_scope"] = source.get("binding_scope") or (
                "local" if source.get("region_wide") is False else "region"
            )
            cfg["region_wide"] = source.get("region_wide", True)
            cfg["context_only"] = (
                bool(source.get("context_only"))
                or source.get("subtype") == "official_informational"
            )
            cfg["auto_alerts"] = source.get("auto_alerts", True)
            cfg["subtype"] = source.get("subtype")
            cfg["source_group"] = source.get("source_group")
            out[source["id"]] = cfg
    return out


def _detect_regions(text, allowed_regions=None):
    """ISO-коды упомянутых территорий-целей.
    Упоминания вида «от ЛНР» / «из ...» — источник угрозы, а не цель оповещения,
    поэтому они не считаются регионом события. allowed_regions ограничивает scope
    специализированных каналов новых территорий."""
    seen = []
    for iso, pat in REGION_MAP:
        if allowed_regions is not None and iso not in allowed_regions:
            continue
        if iso in seen:
            continue
        for match in pat.finditer(text):
            prefix = text[max(0, match.start() - 18):match.start()]
            if re.search(r"(?:\bот|\bиз|\bсо\s+стороны)\s*$", prefix, re.I):
                continue  # «от ЛНР» — направление/источник, не регион-цель
            seen.append(iso)
            break
    return seen


def _detect_places(text, allowed_regions=None):
    """Города/населённые пункты из словаря -> [(канон place, ISO-регион)].

    Длинные названия имеют приоритет (Приморский Посад > Приморск,
    Донецк Ростовский > Донецк), а занятые ими символы исключают короткие совпадения.
    """
    occupied = [False] * len(text)
    found = []
    for region, place, pat in PLACE_RULES:
        for match in pat.finditer(text):
            start, end = match.span()
            if any(occupied[start:end]):
                continue
            if _is_district_adjective(match.group(0), place):
                continue  # «Мелитопольский район» — не отдельный город Мелитополь
            for index in range(start, end):
                occupied[index] = True
            if allowed_regions is not None and region not in allowed_regions:
                continue
            item = (place, region)
            if item not in found:
                found.append(item)
    return found


_ADJECTIVE_ENDINGS = (
    "ский", "ская", "ское", "ские", "ского", "скому", "ским", "ских", "ской", "скую",
    "цкий", "цкая", "цкое", "цкие", "ный", "ная", "ное", "ные", "ного", "ному", "ным", "ных",
)


def _is_district_adjective(matched, canonical_place):
    """Отличает районное прилагательное от самого названия города.
    Канон сам может быть прилагательным («Мирный», «Приазовское») — тогда совпадение
    с каноном принимается, а чужое окончание вроде «Мелитопольский» отбрасывается."""
    matched_word = matched.lower().split()[-1]
    canonical_word = canonical_place.lower().split()[-1]
    if matched_word == canonical_word:
        return False
    return any(matched_word.endswith(end) and not canonical_word.endswith(end)
               for end in _ADJECTIVE_ENDINGS)


def _find_dangers(segment):
    """Все канонические пары (danger_type, level) в сегменте, без дублей."""
    found = []
    for danger_type, level, pat in DANGER_PATTERNS:
        if pat.search(segment):
            # Как эталон: missile/aviation в сыром разборе имеют level=None;
            # attack подставляется только в consolidate() для контракта снапшота/APK.
            item = (danger_type, level)
            if item not in found:
                found.append(item)
    return found


def parse_post(text, default_region=None, allowed_regions=None):
    """Пост -> события с place (город) или place=None (область).

    Правило без надвоения: если в контексте поста для региона перечислены конкретные
    города/населённые пункты — создаются только городские события этого региона;
    если город не перечислен — только одно областное событие place=None.
    Городское и областное события для одного региона из одного поста не появляются.
    """
    text = re.sub(r"\s+", " ", text.strip())
    if not text:
        return []
    post_places = _detect_places(text, allowed_regions)
    post_regions = _detect_regions(text, allowed_regions)
    context_regions = []
    events = []
    seen_events = set()
    for seg in re.split(r"(?<=[.!?])\s+|\n+", text.strip()):
        seg = seg.strip()
        if not seg or NOISE.search(seg):
            continue
        seg_regions = _detect_regions(seg, allowed_regions)
        if seg_regions:
            context_regions = list(seg_regions)
        found = _find_dangers(seg)
        if not found:
            continue
        cancel = bool(CANCEL_BEFORE.search(seg)) or bool(re.match(r"^\s*(отбой|отмен\w+)", seg, re.I))
        tm = TIME_PAT.search(seg)
        time_str = f"{int(tm.group(1)):02d}:{tm.group(2)}" if tm else None
        # Как эталон: regions_raw/note заполняется только при явной конструкции «в <...>»;
        # иначе None (не подменяем весь сегмент, чтобы не выдавать это за регион).
        note = m.group(1).strip() if (m := IN_RE.search(seg)) else None

        # Города ищем в самом сегменте; для многофразовых постов вроде
        # «ЛНР. Опасность БПЛА. В границах ... городов ...» берём список из всего поста.
        places = _detect_places(seg, allowed_regions) or post_places
        regions = list(seg_regions)
        for place, region in places:
            if region not in regions:
                regions.append(region)
        if not regions and not places and context_regions:
            regions = list(context_regions)
        if not regions and not places:
            regions = list(post_regions)  # сигнал в одном предложении, территория в следующем
        if not regions and default_region:
            regions = [default_region]
        if not regions:
            # Как эталонный парсер: синтаксически распознанный сигнал без территории
            # возвращаем с region_code=None (--raw/диагностика); consolidate его отбросит.
            regions = [None]

        for danger_type, level in found:
            for iso in regions:
                city_names = [place for place, region in places if region == iso]
                targets = city_names if city_names else [None]  # город ИЛИ область, но не оба
                for place in targets:
                    event = {
                        "region_code": iso,
                        "danger_type": danger_type,
                        "level": level,
                        "status": "cancel" if cancel else "active",
                        "time": time_str,
                        "regions_raw": note,
                        "place": place,
                        # v0.10.45: только для слоя формулировок; классификация выше не меняется.
                        "_source_text": text[:4000],
                    }
                    marker = (iso, danger_type, level, event["status"], place, time_str)
                    if marker not in seen_events:
                        seen_events.add(marker)
                        events.append(event)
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
                if dt.tzinfo is None:
                    dt = dt.replace(tzinfo=TZ)
            except ValueError:
                dt = None
        msgs.append((dt, text))
    return msgs


def fetch_channel_message_records(channel):
    """Посты t.me/s с post_id, datetime и текстом (для РХБ-парсера и дедупа)."""
    url = f"https://t.me/s/{channel}"
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
    try:
        html = urllib.request.urlopen(req, timeout=20).read().decode("utf-8", "ignore")
    except urllib.error.HTTPError as e:
        raise RuntimeError(f"HTTP {e.code}")
    records = []
    for block in html.split(MSG_WRAP)[1:]:
        m_text = DIV_RE.search(block)
        if not m_text:
            continue
        text = TAG_RE.sub(" ", m_text.group(1)).strip()
        dt = None
        m_time = TIME_RE.search(block)
        if m_time:
            try:
                dt = datetime.fromisoformat(m_time.group(1))
                if dt.tzinfo is None:
                    dt = dt.replace(tzinfo=TZ)
            except ValueError:
                dt = None
        m_post = POST_ID_RE.search(block)
        post_id = m_post.group(1).rsplit("/", 1)[-1] if m_post else None
        records.append({
            "post_id": post_id,
            "datetime": dt.isoformat() if dt is not None else None,
            "text": text,
        })
    return records


def fetch_channel_posts(channel):
    return [text for _, text in fetch_channel_messages(channel)]


def consolidate(events, cfg, now=None):
    """Активные/отбой -> активное состояние по ключу (регион, тип, place).

    Отбой города гасит только этот город. Отбой области (place=None) гасит областную
    запись и НЕ трогает активные городские события региона. Пост со временем старше
    TTL_MIN исключается (отбой мог вылететь из окна последних постов).
    События должны приходить в хронологическом порядке (старые -> новые).
    """
    now = now or datetime.now(TZ)
    if now.tzinfo is None:
        now = now.replace(tzinfo=TZ)
    now = now.astimezone(TZ)
    now_utc = now.astimezone(timezone.utc)
    state = {}
    for dt, e in events:
        place = e.get("place")
        key = (e["region_code"], e["danger_type"], place)
        if e["status"] == "cancel":
            if place is None:
                # Областной отбой: область целиком, но только если городские события
                # этого региона не активны — их отдельные записи не удаляем.
                state.pop(key, None)
            else:
                state.pop(key, None)
        else:
            state[key] = (dt, e)
    out = []
    for (rc, _dtype, place), (dt, e) in state.items():
        if rc is None:
            continue  # событие без региона не попадает в снапшот
        if dt is not None and (now_utc - dt.astimezone(timezone.utc)).total_seconds() > TTL_MIN * 60:
            continue  # сигнал истёк: активный пост старше TTL, отбоя не дождались
        level = normalize_event_level(e)  # missile/aviation: канона уровней нет -> максимальный
        out.append({"region_code": rc, "danger_type": e["danger_type"], "level": level,
                    "status": "active", "updated_at": now.isoformat(timespec="seconds"),
                    "activated_at": _canonical_activated_at(dt, e["time"], now),
                    "place": place, "source": cfg["source"], "note": e["regions_raw"],
                    "_source_text": e.get("_source_text")})
    return out


def scan_channel(channel, cfg):
    entry = {"channel": channel, "mode": cfg["mode"], "posts": 0, "events": 0, "regions": 0, "status": "ok"}
    try:
        if cfg.get("network") == "max":
            page = max_adapter.fetch_max_html(cfg["url"], channel=channel)
            posts = max_adapter.parse_max_posts(page)
            _MAX_RINGS.setdefault(channel, max_adapter.MaxPostRing()).merge(posts)
            messages = [(p["at"], p["text"]) for p in posts]
            records = posts
        else:
            records = fetch_channel_message_records(channel)
            messages = [
                (datetime.fromisoformat(r["datetime"]) if r.get("datetime") else None, r.get("text") or "")
                for r in records
            ]
    except Exception as ex:
        entry["status"] = "not_found" if "404" in str(ex) else "error"
        entry["error"] = str(ex)
        return [], entry
    entry["posts"] = len(messages)
    source_name = cfg.get("source") or cfg.get("display_name") or channel
    for record in records:
        if record.get("post_id") is not None and record.get("text"):
            _RHB_POSTS.append({
                "post_id": record.get("post_id"),
                "datetime": record.get("datetime", record.get("at")),
                "text": record.get("text") or "",
                "source_name": source_name,
            })
    events = []
    context_only = (
        bool(cfg.get("context_only"))
        or cfg.get("subtype") == "official_informational"
    )
    binding_scope = cfg.get("binding_scope") or (
        "local" if cfg.get("region_wide") is False else "region"
    )
    binding_held = 0
    entry["context_only"] = context_only
    entry["binding_scope"] = binding_scope
    # t.me/s отдаёт новые посты первыми. Для отбоя и актуального activated_at
    # разбираем хронологически: старые -> новые.
    messages.sort(key=lambda item: item[0].timestamp() if item[0] is not None else float("-inf"))
    for dt, text in messages:
        if context_only:
            continue  # context-only: пост виден в отчёте, но не создаёт алертов/бейджей
        for e in parse_post(
            text,
            default_region=cfg.get("region_code"),
            allowed_regions=cfg.get("allowed_regions"),
        ):
            if binding_scope == "local" and not e.get("place"):
                # П-5.2: без карты район→города region-wide для локальных
                # ЕДДС/районных каналов не выпускаем; событие удерживается.
                binding_held += 1
                continue
            events.append((dt, e))
    items = consolidate(events, cfg)
    # Решение владельца RSV-OK-2312: official для всех mchsNN и gubernator_46; остальные — aggregator.
    source_type = "official" if channel.startswith("mchs") or cfg.get("source_type") == "official" else "aggregator"
    for item in items:
        item["source_type"] = source_type
    entry["events"] = len(events)
    entry["regions"] = len(items)
    entry["binding_held"] = binding_held
    if entry["posts"] == 0:
        entry["status"] = "empty"
    return items, entry


_MAX_RINGS = {}
_RHB_POSTS = []


LEVEL_ORDER = {"warning": 0, "attack": 1}
# Канонический порядок сигналов в словаре и эталонном DANGER_PATTERNS:
# drone → missile → air → aviation. Нужен, чтобы составная авиационная
# ракетная бомбовая опасность в снапшоте шла missile → aviation (и TTS APK
# произносил фразы в этом же порядке), а не по алфавиту.
DANGER_ORDER = {"drone": 0, "missile": 1, "air": 2, "aviation": 3}


def source_priority(source):
    """Чем меньше число — тем выше доверие источника при дедупликации."""
    s = source.lower()
    if "мчс" in s or "mchs" in s:
        return 0  # официальный канал ГУ МЧС
    if any(k in s for k in (
        "оперштаб", "губернатор", "тревога", "область",
        "opstab", "gubernator", "head-",
    )):
        return 1  # официальные/полуофициальные региональные
    if "радар" in s or "radar" in s:
        return 2  # мониторинговая сеть «Радар»
    return 3      # прочие агрегаторы


def normalize_event_level(event):
    """Единое правило уровня для сырых событий и consolidate: None -> attack.

    Для missile/aviation канонического warning-уровня нет; это правило уже
    применялось в consolidate(). Здесь оно вынесено для staging/дедупа без
    изменения сырого parse_post-контракта.
    """
    return event.get("level") or "attack"


def dedup_event_stream(events):
    """Дедуп сырого потока событий, включая off/cancel, без изменения входа.

    Ключ: регион, тип, нормализованный уровень, статус, place, время события.
    При совпадении остаётся источник с более высоким приоритетом (МЧС выше
    главы/агрегатора); при равном приоритете — первое событие в порядке входа.
    Это дополняет dedup() активного снапшота, который не видит отмены.
    """
    best = {}
    order = []
    for index, event in enumerate(events):
        normalized = dict(event)
        normalized["level"] = normalize_event_level(normalized)
        source = " ".join(
            str(normalized.get(key) or "")
            for key in ("source", "source_group", "channel_id")
        )
        key = (
            normalized.get("region_code"),
            normalized.get("danger_type"),
            normalized.get("level"),
            normalized.get("status"),
            normalized.get("place"),
            normalized.get("occurred_at") or normalized.get("activated_at"),
        )
        priority = source_priority(source)
        if key not in best:
            best[key] = (priority, index, normalized)
            order.append(key)
        elif priority < best[key][0]:
            best[key] = (priority, index, normalized)
    return [best[key][2] for key in order]


def dedup(items, role_lookup=None):
    """Ключ дедупликации v0.4: (region_code, danger_type, activated_at, place).
    Приоритет источника: МЧС > губернатор/оперштаб > Радар > прочие;
    при равном приоритете — более серьёзный уровень."""
    best = {}
    roles_by_key = {}
    for it in items:
        key = (
            it["region_code"],
            it["danger_type"],
            it.get("activated_at"),
            it.get("place"),
        )
        if role_lookup is not None:
            role = corr.resolve_role(it, role_lookup)
            if role:
                roles_by_key.setdefault(key, set()).add(role)
        cur = best.get(key)
        if cur is None:
            best[key] = it
            continue
        p_new, p_cur = source_priority(it["source"]), source_priority(cur["source"])
        if p_new < p_cur:
            best[key] = it
        elif p_new == p_cur and LEVEL_ORDER.get(it["level"], 0) > LEVEL_ORDER.get(cur["level"], 0):
            best[key] = it
    out = []
    for key, it in best.items():
        if role_lookup is not None:
            it = dict(it)
            it["corroboration"] = corr.corroborate(roles_by_key.get(key, set()))
        out.append(it)
    return sorted(
        out,
        key=lambda x: (
            x["region_code"],
            DANGER_ORDER.get(x["danger_type"], 99),
            x.get("place") or "",
            x.get("activated_at") or "",
        ),
    )


def build_snapshot(channels=None, out="snapshot.json", report=None, refresh_mod_reports=True):
    channels = channels or build_candidates()
    _RHB_POSTS.clear()
    role_lookup = {}
    try:
        registry = json.loads((Path(__file__).resolve().with_name("source_registry.json")).read_text(encoding="utf-8"))
        role_lookup = corr.roles_lookup(registry)
    except (OSError, ValueError) as ex:
        print(f"[CORROBORATION] реестр ролей недоступен: {type(ex).__name__}: {ex}; fallback по source_type")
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
    dedup_items = dedup(items, role_lookup=role_lookup)
    # snapshot.json — legacy-контракт без corroboration; snapshot_v2.events — с ним.
    legacy_items = [{k: v for k, v in it.items() if k not in ("corroboration", "_source_text")} for it in dedup_items]
    with open(out, "w", encoding="utf-8") as f:
        json.dump(legacy_items, f, ensure_ascii=False, indent=2)
    print(f"[OK] {out}: активных сигналов {len(dedup_items)} после дедупликации "
          f"(до: {len(items)}, формат: массив записей)")
    # Слой 2 «Ранний сигнал»: отдельный sidecar + versioned enriched snapshot.
    # snapshot.json остаётся прежним массивом официальных событий для старых клиентов.
    try:
        import early_signals as es
        import shutil
        root = Path(__file__).resolve().parent
        sources, filters = es.load_config(root)
        places = json.loads((root / "cities-hot-points.json").read_text(encoding="utf-8"))["cities"]
        out_dir = Path(out).resolve().parent
        out_dir.mkdir(parents=True, exist_ok=True)
        store_dir = out_dir / ".early-store-tmp"
        shutil.rmtree(store_dir, ignore_errors=True)
        store_dir.mkdir(parents=True, exist_ok=True)
        try:
            for source in sources["sources"]:
                if source.get("enabled"):
                    es.collect_source(source, store_dir)
            early = es.build_from_store(store_dir, sources["sources"], filters, places, official=dedup_items)
        finally:
            shutil.rmtree(store_dir, ignore_errors=True)
        (out_dir / "r_signals.json").write_text(json.dumps(early, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        # v0.10.45: source_text — исходные слова источника для живой лексики (только v2).
        for it in dedup_items:
            text = it.pop("_source_text", None)
            it["source_text"] = text.strip()[:4000] if isinstance(text, str) and text.strip() else None
        # Д-10: добавочные border_distance_km/border_zone только в snapshot_v2.events[].
        # legacy snapshot.json (выше) остаётся прежним; r_signals не участвуют.
        try:
            from border_distance import enrich_events_with_border
            v2_events = enrich_events_with_border(dedup_items)
        except Exception as border_ex:
            print(f"[BORDER] слой расстояний не рассчитан: {type(border_ex).__name__}: {border_ex}")
            v2_events = dedup_items
        enriched = {"schema_version": 2, "generated_at": early["generated_at"], "events": v2_events,
                    "r_signals": early["r_signals"], "stats": early["stats"]}
        # ТЗ-6 B3: суточные срезы 06:00/18:00 по времени региона (чипы) + сущности чипов.
        try:
            from astronomical_slices import attach_chip_entities
            # Честный fallback: если источник недоступен, не подменяем его
            # пустотой/выдумкой, а сохраняем прежний проверенный снимок слоя.
            previous = {}
            try:
                previous = json.loads((out_dir / "snapshot_v2.json").read_text(encoding="utf-8"))
            except (OSError, ValueError):
                previous = {}
            prev_rhb_report = previous.get("rhb_report")
            prev_rhb_background = previous.get("rhb_background")
            tz5_payload = None
            tz5_path = root / "tz5_reports.json"
            # ТЗ-MO-REFRESH: сводки МО обновляются при каждом запуске коннектора.
            # Сбой канала не роняет снапшот: refresh_tz5_reports сам пишет одну
            # строку в лог и оставляет прежний tz5_reports.json нетронутым.
            if refresh_mod_reports:
                try:
                    from mod_reports_refresh import refresh_tz5_reports
                    refresh_tz5_reports(tz5_path)
                except Exception as refresh_ex:
                    print(f"[TZ5] refresh не выполнен: {type(refresh_ex).__name__}: {refresh_ex}")
            if tz5_path.is_file():
                tz5_payload = json.loads(tz5_path.read_text(encoding="utf-8"))
            else:
                # Первый запуск при недоступном канале: не оставляем чип без
                # прежних проверенных сводок, но и не подменяем их пустотой.
                fallback_tz5 = root / "ui/src/main/resources/tz5_reports.json"
                if fallback_tz5.is_file():
                    tz5_payload = json.loads(fallback_tz5.read_text(encoding="utf-8"))
            rhb_posts = list(_RHB_POSTS)
            mo_ok = True
            if refresh_mod_reports:
                try:
                    from mod_reports_refresh import fetch_mod_russia_posts
                    mo_posts, _ = fetch_mod_russia_posts(max_age_hours=120, max_pages=18)
                    for post in mo_posts:
                        rhb_posts.append({**post, "source_name": "Минобороны России"})
                except Exception as rhb_ex:
                    mo_ok = False
                    print(f"[RHB] посты МО не получены: {type(rhb_ex).__name__}: {rhb_ex}")
            from rhb_reports import build_rhb_report
            rhb_report = build_rhb_report(rhb_posts)
            if not rhb_report and not mo_ok and prev_rhb_report:
                rhb_report = prev_rhb_report
                print("[RHB] источник недоступен; сохранён прежний rhb_report")
            if rhb_report:
                print(f"[RHB] записей {len(rhb_report['history'])}; последняя {rhb_report['source_time']} {rhb_report['status']}")
            else:
                print("[RHB] РХБ-строк не найдено; rhb_report пустой")
            rhb_background = None
            if refresh_mod_reports:
                try:
                    from rhb_background import fetch_rhb_background
                    rhb_background = fetch_rhb_background(valid_hours=24)
                    if rhb_background:
                        print(f"[RHB] слой 1: постов {rhb_background['stats']['count']}; последний замер {rhb_background['measured_at']}")
                    else:
                        print("[RHB] слой 1: ФИАЦ вернул пустой список постов")
                except Exception as bg_ex:
                    print(f"[RHB] слой 1 ФИАЦ недоступен: {type(bg_ex).__name__}: {bg_ex}")
            if rhb_background is None and prev_rhb_background:
                rhb_background = prev_rhb_background
                print(f"[RHB] слой 1: сохранён прежний снимок (замер {rhb_background.get('measured_at')})")
            from rhb_background import build_rhb_events
            rhb_events = build_rhb_events(v2_events)
            attach_chip_entities(
                enriched,
                tz5_reports=tz5_payload,
                rhb_report=rhb_report,
                rhb_background=rhb_background,
                rhb_events=rhb_events,
            )
        except Exception as chips_ex:
            print(f"[CHIPS] сущности чипов не добавлены: {type(chips_ex).__name__}: {chips_ex}")
            enriched.setdefault("rhb_report", None)
        (out_dir / "snapshot_v2.json").write_text(json.dumps(enriched, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        print(f"[EARLY] r_signals={len(early['r_signals'])}; snapshot_v2.json + r_signals.json")
    except Exception as ex:
        # Ошибка слоя 2 не должна ронять официальный боевой снапшот.
        print(f"[EARLY] слой 2 не опубликован: {type(ex).__name__}: {ex}")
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
