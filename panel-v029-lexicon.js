/* v02.9: живой лексикон уведомлений. Единственный источник строк — тот же notification_lexicon.json, что в APK. */
(function () {
  "use strict";
  const LEXICON = {"version":1,"kind_order":["air_defense","fpv","recon_drone","missile","aero","strike_drone"],"kinds":{"strike_drone":{"variants":[{"text":"ударный дрон","source":["ударный дрон","ударные дроны","ударный бпла","ударные бпла"]},{"text":"БПЛА летит на {target}","source":["бпла летит на","бпла летит","дрон летит","бпла курс","бпла в направлении","дроны в направлении"]},{"text":"группа БПЛА","source":["группа бпла","группа дронов","групповой налёт","массированный налёт"]},{"text":"камикадзе","source":["дрон-камикадзе","дроны-камикадзе","камикадзе"]}]},"recon_drone":{"variants":[{"text":"разведывательный дрон","source":["разведывательный дрон","разведывательные дроны","разведывательный бпла","разведдрон"]},{"text":"разведка","source":["разведка","разведку","ведёт разведку","ведут разведку"]},{"text":"глаз","source":["глаз","глаза"]}]},"fpv":{"variants":[{"text":"FPV-дроны","source":["fpv-дроны","fpv-дрона","fpv-дроном","фпв-дроны","фпв-дрона"]},{"text":"FPV","source":["fpv","фпв"]}]},"missile":{"variants":[{"text":"ракетная опасность","source":["ракетная опасность","ракетной опасности","ракетная атака","ракетный удар"]},{"text":"пуск крылатых","source":["пуск крылатых","крылатых ракет","крылатая ракета","крылатые ракеты","пуск ракет"]}]},"aero":{"variants":[{"text":"аэродинамическая тревога","source":["аэродинамическая тревога","аэродинамическая опасность"]},{"text":"воздушная тревога","source":["воздушная тревога","воздушная опасность","авиационная опасность","авиационной опасности"]}]},"air_defense":{"variants":[{"text":"сработала ПВО","source":["сработала пво","пво сработала","работает пво"]},{"text":"цели подавлены","source":["цели подавлены","цель подавлена","подавлены цели","подавлены и сбиты","сбиты и подавлены"]},{"text":"перехват","source":["перехват","перехвачена","перехвачены","перехвачен"]}]}},"tts_templates":{"early":"Ранний сигнал. {region}. {variant}. Не подтверждено","confirmed":"{region}. {variant}. Подтверждено официально","battle":"Внимание! {region}. {variant}"}};
  const KINDS = LEXICON.kinds;
  const ORDER = LEXICON.kind_order;
  const STATUS_ORD = { early: 0, confirmed: 1, battle: 2 };
  const DANGER_ORD = { drone: 0, missile: 1, air: 2, aviation: 3 };
  const TARGET_PATTERNS = [
    /бпла\s+(?:летит|курс(?:ом)?|в\s+направлении|направляется)\s+(?:на\s+|в\s+направлении\s+|в\s+сторону\s+)?([А-ЯЁA-Z][А-ЯЁA-Zа-яёa-z0-9_\-]+)/iu,
    /дрон[а-яё]*\s+(?:летит|курс(?:ом)?|в\s+направлении)\s+(?:на\s+|в\s+направлении\s+|в\s+сторону\s+)?([А-ЯЁA-Z][А-ЯЁA-Zа-яёa-z0-9_\-]+)/iu,
  ];

  function norm(value) {
    if (value == null) return null;
    const s = String(value).toLowerCase().replace(/ё/g, "е").replace(/\u00a0/g, " ").trim();
    return s || null;
  }
  function javaHash(value) {
    const s = String(value == null ? "" : value);
    let h = 0;
    for (let i = 0; i < s.length; i++) h = (Math.imul(h, 31) + s.charCodeAt(i)) | 0;
    return h;
  }
  function longHash(value) {
    const n = Number(value);
    if (Number.isFinite(n)) return (Math.trunc(n) | 0);
    return javaHash(value);
  }
  function floorMod(a, b) { return ((a % b) + b) % b; }
  function sentenceCase(value) {
    const s = String(value || "").trim();
    return s ? s.charAt(0).toLocaleUpperCase("ru-RU") + s.slice(1) : s;
  }
  function resolveKind(defaultKind, sourceText) {
    const lower = norm(sourceText);
    if (!lower) return defaultKind;
    for (const kind of ORDER) {
      if (KINDS[kind].variants.some((v) => (v.source || []).some((x) => { const n = norm(x); return n && lower.includes(n); }))) return kind;
    }
    return defaultKind;
  }
  function targetFrom(sourceText) {
    if (!sourceText) return null;
    const text = String(sourceText).replace(/\u00a0/g, " ");
    for (const pattern of TARGET_PATTERNS) {
      const match = pattern.exec(text);
      if (match && match[1]) {
        const target = match[1].trim().replace(/[.,!?;:]+$/u, "");
        if (target) return target;
      }
    }
    return null;
  }
  function resolveVariant(template, sourceText, place) {
    if (!template.includes("{target}")) return template;
    const target = targetFrom(sourceText) || (place == null ? "" : String(place).trim());
    return target ? template.replace("{target}", target) : null;
  }
  function choose(defaultKind, status, seed, sourceText, place) {
    const kind = resolveKind(defaultKind, sourceText);
    const variants = KINDS[kind].variants;
    const lower = norm(sourceText);
    if (lower) {
      for (const v of variants) {
        if ((v.source || []).some((x) => { const n = norm(x); return n && lower.includes(n); })) {
          const text = resolveVariant(v.text, sourceText, place);
          if (text) return { kind, text, fromSource: true };
        }
      }
    }
    const start = floorMod((seed + STATUS_ORD[status] * 31) | 0, variants.length);
    for (let offset = 0; offset < variants.length; offset++) {
      const v = variants[(start + offset) % variants.length];
      const text = resolveVariant(v.text, sourceText, place);
      if (text) return { kind, text, fromSource: false };
    }
    throw new Error("no usable lexicon variant for " + kind);
  }
  function defaultKindEarly(type) {
    return ({ drone: "strike_drone", recon: "recon_drone", fpv: "fpv", missile: "missile", aviation: "aero" })[type] || "strike_drone";
  }
  function defaultKindDanger(type) {
    return ({ drone: "strike_drone", missile: "missile", air: "aero", aviation: "aero" })[type] || "strike_drone";
  }
  function earlyConfirmed(signal) {
    if (!signal) return false;
    if (signal.status === "confirmed_official") return true;
    const c = signal.corroboration;
    return !!(c && c.strength === "strong" && Array.isArray(c.types) && c.types.includes("official"));
  }
  function earlyPhrase(signal) {
    const status = earlyConfirmed(signal) ? "confirmed" : "early";
    return choose(defaultKindEarly(signal.type), status, javaHash(signal.id), signal.source_text, signal.place);
  }
  function battlePhrase(event) {
    const idHash = longHash(event.id);
    const seedBase = (Math.imul(idHash, 31) + Math.imul(javaHash(event.regionCode), 17) + (DANGER_ORD[event.dangerType] || 0)) | 0;
    return choose(defaultKindDanger(event.dangerType), "battle", seedBase, event.source_text, event.place);
  }
  function speechText(status, region, phrase) {
    const template = LEXICON.tts_templates[status];
    return template.replace("{region}", String(region || "").trim()).replace("{variant}", sentenceCase(phrase.text));
  }
  function earlySpeechText(signal) {
    return speechText(earlyConfirmed(signal) ? "confirmed" : "early", regionName(signal.region), earlyPhrase(signal));
  }
  function battleSpeechUtterance(event, isMine, cityName) {
    let text = speechText("battle", event.regionName, battlePhrase(event));
    if (cityName && String(cityName).trim()) text += ". " + String(cityName).trim() + ".";
    return { text, pitch: isMine ? 0.66 : 0.8, rate: 0.95, lang: "ru-RU", eventId: event.id };
  }
  function feedBody(phrase) { return sentenceCase(phrase.text).replace(/\.+$/u, "") + "."; }
  function feedEarly(signal) { return feedBody(earlyPhrase(signal)); }
  function feedBattle(event) { return event && event.kind === "ALERT" ? feedBody(battlePhrase(event)) : null; }
  function escapeHtml(value) {
    return String(value == null ? "" : value).replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
  }
  function regionName(code) {
    try { return (typeof NAMES !== "undefined" && NAMES.get(code)) || String(code || ""); } catch (_) { return String(code || ""); }
  }
  function decorateBattleFeed() {
    try {
      document.querySelectorAll("#feedList .event-row").forEach((row) => {
        if (row.querySelector(".v029-lex-body")) return;
        const id = Number(row.dataset.id);
        const event = Array.isArray(history) ? history.find((x) => x.id === id) : null;
        if (!event || event.kind !== "ALERT") return;
        const body = feedBattle(event);
        if (!body) return;
        const host = row.querySelector(".event-content") || row;
        host.insertAdjacentHTML("beforeend", '<span class="v029-lex-body">' + escapeHtml(body) + "</span>");
      });
    } catch (_) { /* оформление не должно ломать ленту */ }
  }
  const api = {
    version: LEXICON.version,
    kinds: KINDS,
    kindOrder: ORDER,
    normalize: norm,
    resolveKind,
    choose,
    earlySpeechText,
    battleSpeechUtterance,
    feedEarly,
    feedBattle,
    earlyPhrase,
    battlePhrase,
    speechText,
    javaHash,
    get ttsStatus() { return !!(window.speechSynthesis && window.SpeechSynthesisUtterance); },
  };
  window.__v029Lexicon = api;

  // Боевой TTS: та же формула «Внимание! {регион}. {разновидность}», что в APK.
  if (typeof speechUtterance === "function") {
    speechUtterance = function (event, isMine, cityName) { return api.battleSpeechUtterance(event, isMine, cityName); };
  }
  // Тело боевой системной ленты; заголовок/тип/регион остаются структурными.
  if (typeof renderFeed === "function") {
    const baseRenderFeed = renderFeed;
    renderFeed = function () {
      const result = baseRenderFeed.apply(this, arguments);
      decorateBattleFeed();
      return result;
    };
  }
})();
