/* v02.5 «Страж» — надстройка поверх проверенного ядра v02.4. Данные/API только читаются. */
(function () {
  "use strict";
  const DATA = window.__V025_DATA;
  if (!DATA) return;
  const byId = (id) => document.getElementById(id);
  const escHtml = (v) => String(v ?? "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
  const nf = new Intl.NumberFormat("ru-RU");
  const TYPE_LABEL = { drone: "БПЛА", missile: "Ракетная опасность", air: "Воздушная тревога", aviation: "Авиационная опасность" };
  const KIND = { 1: "город", 2: "посёлок городского типа", 0: "населённый пункт" };
  const ZONE_LABEL = { "0-100": "0–100 км", "100-500": "100–500 км", "500-1000": "500–1000 км", ">1000": ">1000 км" };
  let roadsEnabled = false;
  try { roadsEnabled = localStorage.getItem("karta_panel_v026_roads") === "1"; } catch (_) {}
  const state = { selectedRoad: null, selectedCity: null, statsTab: "types", zone: null, corrUpdatedAt: null, roadsEnabled, corrActive: 0, corrEarly: 0, corrConfirmed: 0, foundCity: null, foundUntil: 0 };

  function initDom() {
    const top = document.querySelector(".top-right");
    if (top && !byId("confirmedChip")) top.insertAdjacentHTML("afterbegin", '<div class="chip v025-confirmed" id="confirmedChip" title="Активные события с сильным подтверждением источников">✓ Подтверждено: <b id="confirmedCount">0</b></div>');
    const hud = document.querySelector(".map-hud");
    if (hud && !byId("mapConfirmedChip")) {
      const counter = byId("counterChip");
      if (counter) counter.insertAdjacentHTML("afterend", '<div class="counter v025-confirmed" id="mapConfirmedChip">✓ Подтверждено: <b id="mapConfirmedCount">0</b></div>');
      const after = byId("mapConfirmedChip") || counter;
      if (after) after.insertAdjacentHTML("afterend", '<div id="citySearchBox" class="v025-city-search"><div class="v025-search-row"><input id="citySearchInput" type="search" placeholder="Поиск города…" aria-label="Поиск города" autocomplete="off"><button id="citySearchClear" type="button" aria-label="Очистить поиск">×</button></div><div id="citySearchResults" class="v025-results" hidden></div></div>');
    }
    const wrap = byId("mapWrap");
    if (wrap && !byId("roadsCanvas")) {
      byId("map").insertAdjacentHTML("afterend", '<canvas id="citiesCanvas" class="v026-cities-canvas" aria-hidden="true"></canvas><canvas id="roadsCanvas" class="v025-roads-canvas" aria-hidden="true"></canvas>');
      wrap.insertAdjacentHTML("beforeend", '<div id="v026Bar" class="v026-bar" role="toolbar" aria-label="Панель карты и угроз"><div class="v026-zoom"><button id="v026ZoomOut" type="button" aria-label="Отдалить карту" title="Отдалить">−</button><button id="v026ZoomIn" type="button" aria-label="Приблизить карту" title="Приблизить">+</button><button id="v026Overview" type="button" aria-label="Показать всю Россию" title="Вся Россия">⌂</button></div><button type="button" id="v026ChipActive" class="v026-chip v026-chip-active">АКТИВНЫЕ: <b id="v026ActiveCount">0</b></button><button type="button" id="v026ChipEarly" class="v026-chip v026-chip-early">РАННИЕ: <b id="v026EarlyCount">0</b></button><button type="button" id="v026ChipConfirmed" class="v026-chip v026-chip-confirmed">ПОДТВЕРЖДЁННЫЕ: <b id="v026ConfirmedCount">0</b></button></div><div id="roadInfo" class="v025-road-info" hidden></div><div id="cityCard" class="v025-city-card" hidden></div>');
    }
    const sheet = document.querySelector("#settingsOverlay .settings-sheet");
    const settingsHead = sheet && sheet.querySelector(".settings-head");
    if (settingsHead && !byId("v026RoadsToggle")) {
      settingsHead.insertAdjacentHTML("afterend", '<div class="v026-setting-row"><div><b>Слой трасс</b><small>Федеральные трассы на карте. По умолчанию выключен; включается этим тумблером.</small></div><label class="v026-switch"><input id="v026RoadsToggle" type="checkbox"><span></span></label></div>');
    }
    if (sheet && !byId("v027Help")) {
      sheet.insertAdjacentHTML("beforeend", '<details id="v027Help" class="v027-help"><summary>Справка · звук и голос (Д-22)</summary><p><b>Голос (TTS):</b> только НОВЫЕ события официального/активного типа, появившиеся после загрузки снапшота. Старые события и ранние сигналы — бип + визуал, без голоса.</p><p>Если русского системного голоса нет, TTS недоступен; лента и визуальные оповещения работают.</p></details>');
    }
    const breakdown = byId("statsBreakdown");
    if (breakdown && !byId("v025StatsTabs")) {
      breakdown.style.display = "none";
      breakdown.insertAdjacentHTML("beforebegin", '<div class="v025-stats-tabs" id="v025StatsTabs"><button class="btn active" type="button" data-v025tab="types">По типам</button><button class="btn" type="button" data-v025tab="regions">По регионам</button><button class="btn" type="button" data-v025tab="distance">Удалённость</button></div><div id="v025ZoneChips" class="v025-zones" hidden></div><div id="v025StatsView"></div>');
    }
  }

  // ---------- W-5: федеральные трассы на canvas (Path2D в мировых координатах камеры) ----------
  const roadPaths = new Map();
  let allRoadsPath = null;
  function buildRoadPaths() {
    allRoadsPath = new Path2D();
    for (const r of DATA.roads) {
      const p = new Path2D();
      for (const line of r.l) {
        if (line.length < 4) continue;
        p.moveTo(line[0], line[1]);
        for (let i = 2; i + 1 < line.length; i += 2) p.lineTo(line[i], line[i + 1]);
      }
      roadPaths.set(r.r, p);
      allRoadsPath.addPath(p);
    }
  }
  function drawRoads() {
    const cv = byId("roadsCanvas");
    if (!cv || !camera.model || !camera.pose) return;
    if (!state.roadsEnabled) {
      const c0 = cv.getContext("2d"); if (c0) { c0.setTransform(1, 0, 0, 1, 0, 0); c0.clearRect(0, 0, cv.width, cv.height); }
      return;
    }
    const m = camera.model, p = camera.pose, W = byId("mapWrap").clientWidth, H = byId("mapWrap").clientHeight;
    if (W <= 0 || H <= 0) return;
    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    const pw = Math.round(W * dpr), ph = Math.round(H * dpr);
    if (cv.width !== pw || cv.height !== ph) { cv.width = pw; cv.height = ph; }
    const ctx = cv.getContext("2d");
    if (!ctx) return;
    ctx.setTransform(1, 0, 0, 1, 0, 0);
    ctx.clearRect(0, 0, cv.width, cv.height);
    if (!allRoadsPath) buildRoadPaths();
    const s = m.scale(p), k = dpr * s;
    ctx.save();
    ctx.setTransform(k, 0, 0, k, dpr * (m.W / 2 - p.centerX * s), dpr * (m.H / 2 - p.centerY * s));
    ctx.lineJoin = "round";
    ctx.lineCap = "round";
    ctx.strokeStyle = "rgba(143,168,188,0.48)";
    ctx.lineWidth = 1.05 / s;
    ctx.stroke(allRoadsPath);
    const sel = state.selectedRoad && roadPaths.get(state.selectedRoad.r);
    if (sel) {
      ctx.strokeStyle = "rgba(6,19,31,0.92)";
      ctx.lineWidth = 4.6 / s;
      ctx.stroke(sel);
      ctx.strokeStyle = "#4cddf7";
      ctx.lineWidth = 2.4 / s;
      ctx.stroke(sel);
    }
    ctx.restore();
  }
  // ---------- P-4: города по эшелонам APK (порог logZoom; старт Z0 — чисто) ----------
  const CITY_MIN_LOG = { 1: 1.0, 2: 1.5, 3: 2.5, 4: 3.5, 5: 4.5 };
  function activeCityTier(logZoom) {
    let tier = 0;
    for (const t of [1, 2, 3, 4, 5]) if (logZoom + 1e-4 >= CITY_MIN_LOG[t]) tier = t;
    return tier;
  }
  function visibleCitiesAt(logZoom) {
    const tier = activeCityTier(logZoom);
    if (!tier) return [];
    return DATA.cities.filter((c) => c.t <= tier);
  }
  function drawCities() {
    const cv = byId("citiesCanvas");
    if (!cv || !camera.model || !camera.pose) return;
    const m = camera.model, p = camera.pose, W = byId("mapWrap").clientWidth, H = byId("mapWrap").clientHeight;
    if (W <= 0 || H <= 0) return;
    const dpr = Math.min(window.devicePixelRatio || 1, 2), pw = Math.round(W * dpr), ph = Math.round(H * dpr);
    if (cv.width !== pw || cv.height !== ph) { cv.width = pw; cv.height = ph; }
    const ctx = cv.getContext("2d");
    if (!ctx) return;
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.clearRect(0, 0, W, H);
    // Стартовый экран чистый: каталог НП показываем только после ручного зума/жеста,
    // а не из-за авто-приближения к тревоге при загрузке.
    const tier = camera.autoCancelled ? activeCityTier(p.logZoom) : 0;
    if (!tier) return;
    const cities = visibleCitiesAt(p.logZoom);
    const placed = new Set();
    ctx.textBaseline = "middle";
    ctx.font = "600 11px 'Segoe UI',Roboto,Arial,sans-serif";
    for (const c of cities) {
      const pt = m.worldToScreen(p, c.x, c.y);
      if (pt.x < -20 || pt.x > W + 20 || pt.y < -20 || pt.y > H + 20) continue;
      const r = c.t === 1 ? 4 : c.t === 2 ? 3.4 : c.t === 3 ? 2.8 : 2.1;
      ctx.beginPath(); ctx.arc(pt.x, pt.y, r, 0, Math.PI * 2);
      ctx.fillStyle = c.t <= 2 ? "#ffe2a6" : "#d7e9f7";
      ctx.fill();
      ctx.lineWidth = 1; ctx.strokeStyle = "rgba(6,17,27,.9)"; ctx.stroke();
      // Подпись — только для крупнейших эшелонов или если рядом свободно.
      const cell = Math.floor(pt.x / 78) + ":" + Math.floor(pt.y / 22);
      if ((c.t <= 2 || !placed.has(cell)) && !placed.has(cell)) {
        placed.add(cell);
        const label = c.n;
        ctx.font = c.t === 1 ? "700 12px 'Segoe UI',Roboto,Arial,sans-serif" : "600 11px 'Segoe UI',Roboto,Arial,sans-serif";
        ctx.lineWidth = 3; ctx.strokeStyle = "rgba(5,13,23,.92)"; ctx.strokeText(label, pt.x + 6, pt.y - 1);
        ctx.fillStyle = c.t === 1 ? "#fff4d6" : "#e6f4ff"; ctx.fillText(label, pt.x + 6, pt.y - 1);
      }
    }
    // П-8: найденный поиском город — крупная золотая плашка с пульсацией 45с.
    if (state.foundCity && Date.now() < state.foundUntil) {
      const found = DATA.cities.find((c) => c.n === state.foundCity);
      if (found) {
        const pt = m.worldToScreen(p, found.x, found.y);
        const pulse = 0.72 + 0.28 * Math.abs(Math.sin(Date.now() / 220));
        ctx.font = "800 16px 'Segoe UI',Roboto,Arial,sans-serif";
        const tw = ctx.measureText(found.n).width;
        const x = pt.x + 9, y = pt.y - 12;
        ctx.fillStyle = "rgba(8,22,35," + (0.82 + 0.14 * pulse) + ")";
        ctx.strokeStyle = "rgba(255,226,166," + pulse + ")";
        ctx.lineWidth = 2.2;
        const rr = 7, w = tw + 18, h = 28;
        ctx.beginPath(); ctx.moveTo(x + rr, y - 18); ctx.lineTo(x + w - rr, y - 18); ctx.quadraticCurveTo(x + w, y - 18, x + w, y - 18 + rr); ctx.lineTo(x + w, y - 18 + h - rr); ctx.quadraticCurveTo(x + w, y - 18 + h, x + w - rr, y - 18 + h); ctx.lineTo(x + rr, y - 18 + h); ctx.quadraticCurveTo(x, y - 18 + h, x, y - 18 + h - rr); ctx.lineTo(x, y - 18 + rr); ctx.quadraticCurveTo(x, y - 18, x + rr, y - 18); ctx.closePath(); ctx.fill(); ctx.stroke();
        ctx.fillStyle = "#ffe2a6"; ctx.textBaseline = "middle"; ctx.fillText(found.n, x + 9, y - 3);
      }
    }
  }
  function hitTestCity(x, y, threshold = 13) {
    if (!camera.model || !camera.pose || !camera.autoCancelled) return null;
    const m = camera.model, p = camera.pose; let best = null, bestD = threshold;
    for (const c of visibleCitiesAt(p.logZoom)) {
      const pt = m.worldToScreen(p, c.x, c.y);
      const d = Math.hypot(x - pt.x, y - pt.y);
      if (d < bestD) { bestD = d; best = c; }
    }
    return best;
  }
  function pointSegmentDistance(px, py, ax, ay, bx, by) {
    const dx = bx - ax, dy = by - ay, l2 = dx * dx + dy * dy;
    const t = l2 ? Math.max(0, Math.min(1, ((px - ax) * dx + (py - ay) * dy) / l2)) : 0;
    return Math.hypot(px - (ax + t * dx), py - (ay + t * dy));
  }
  function hitTestRoad(x, y, threshold = 11) {
    if (!camera.model || !camera.pose) return null;
    const m = camera.model, p = camera.pose;
    let best = null, bestD = threshold;
    for (const r of DATA.roads) {
      for (const line of r.l) {
        let prev = null;
        for (let i = 0; i + 1 < line.length; i += 2) {
          const pt = m.worldToScreen(p, line[i], line[i + 1]);
          if (prev) {
            const d = pointSegmentDistance(x, y, prev.x, prev.y, pt.x, pt.y);
            if (d < bestD) { bestD = d; best = r; }
          }
          prev = pt;
        }
      }
    }
    return best;
  }
  function renderRoadInfo() {
    const box = byId("roadInfo");
    if (!box) return;
    const r = state.selectedRoad;
    if (!r) { box.hidden = true; box.innerHTML = ""; return; }
    const regions = (r.g || []).map((c) => NAMES.get(c) || c).join(", ");
    const cities = (r.c || []).length ? r.c.map(escHtml).join(" · ") : "нет привязанных НП";
    box.hidden = false;
    box.innerHTML = '<button class="v025-close" type="button" id="roadInfoClose" aria-label="Закрыть трассу">✕</button><h3>' + escHtml(r.r) + (r.n ? " — " + escHtml(r.n) : "") + '</h3><div class="v025-kv"><span>Пересечения</span><span>' + escHtml((r.i || []).join(", ") || "—") + '</span><span>Регионы</span><span>' + escHtml(regions || "—") + '</span></div><div class="v025-cities"><b>Привязанные НП:</b> ' + cities + '</div>';
    const close = byId("roadInfoClose");
    if (close) close.onclick = () => { state.selectedRoad = null; renderRoadInfo(); drawRoads(); };
  }
  function selectRoad(r) { state.selectedRoad = r || null; renderRoadInfo(); drawRoads(); return !!r; }
  function onRoadTap(e) {
    if (!camera.model || !camera.pose || !gesture || gesture.dragged || performance.now() - gesture.start >= 650) return;
    const loc = pointerLocal(e), r = hitTestRoad(loc.x, loc.y);
    if (!r) return;
    state.selectedRoad = state.selectedRoad && state.selectedRoad.r === r.r ? null : r;
    renderRoadInfo();
    drawRoads();
    gesture.dragged = true; // не переключать фильтр региона под тапом по трассе
  }

  // ---------- W-7: города, поиск, карточка UTM/удалённость ----------
  function renderCityResults() {
    const input = byId("citySearchInput"), res = byId("citySearchResults");
    if (!input || !res) return;
    const q = input.value.trim().toLowerCase();
    if (q.length < 2) { res.hidden = true; res.innerHTML = ""; return; }
    const found = DATA.cities.filter((c) => c.n.toLowerCase().includes(q)).sort((a, b) => {
      const ap = a.n.toLowerCase().startsWith(q) ? 0 : 1, bp = b.n.toLowerCase().startsWith(q) ? 0 : 1;
      return ap - bp || a.t - b.t || (b.p || 0) - (a.p || 0) || a.n.localeCompare(b.n, "ru");
    }).slice(0, 8);
    if (!found.length) { res.hidden = false; res.innerHTML = '<div class="v025-result">Город не найден</div>'; return; }
    res.hidden = false;
    res.innerHTML = found.map((c) => '<button type="button" class="v025-result" data-city="' + escHtml(c.n) + '">' + escHtml(c.n) + '<small>' + KIND[c.k] + ' · ' + (c.p ? nf.format(c.p) + " чел." : "население —") + '</small></button>').join("");
    res.querySelectorAll("[data-city]").forEach((b) => { b.onclick = () => { const c = DATA.cities.find((x) => x.n === b.dataset.city); if (c) zoomToCity(c); }; });
  }
  function zoomToCity(c) {
    if (!c) return;
    state.selectedCity = c;
    state.foundCity = c.n;
    state.foundUntil = Date.now() + 45000;
    const res = byId("citySearchResults"); if (res) res.hidden = true;
    cancelAutoZoom();
    if (camera.model && camera.pose) animateCamera(camera.model.focusPoint(c.x, c.y, 10), 800);
  }
  function openCity(c, opts) {
    if (!c) return;
    state.selectedCity = c;
    if (opts && opts.focus) zoomToCity(c);
    const box = byId("cityCard");
    if (!box) return;
    const roads = (c.r || []).join(", ") || "—";
    box.hidden = false;
    box.innerHTML = '<button class="v025-close" type="button" id="cityCardClose" aria-label="Закрыть карточку города">✕</button><h3>' + escHtml(c.n) + '</h3><div class="v025-kv"><span>Тип</span><span>' + KIND[c.k] + '</span><span>Население</span><span>' + (c.p ? nf.format(c.p) + " чел." : "—") + '</span><span>Координаты</span><span>' + c.lat.toFixed(4) + '° с.ш., ' + c.lon.toFixed(4) + '° в.д.</span><span>UTM</span><span>' + escHtml(c.u) + '</span><span>Высота</span><span>' + (c.elev != null ? c.elev + " м н.у.м." : "—") + '</span><span>До границы РФ–Украина</span><span>' + c.d.toFixed(2) + ' км · ' + ZONE_LABEL[c.z] + '</span><span>Федеральные трассы</span><span>' + escHtml(roads) + '</span></div>';
    const close = byId("cityCardClose");
    if (close) close.onclick = () => { box.hidden = true; box.innerHTML = ""; state.selectedCity = null; };
  }

  // ---------- W-6: корроборация из snapshot_v2.json (основной поток/API не меняем) ----------
  const corrByKey = new Map();
  function eventKey(e) {
    const code = e.regionCode || e.region_code || "", type = e.dangerType || e.danger_type || "";
    const act = e.activatedAt || e.activated_at || "", place = String(e.place || "").trim().toLowerCase();
    return [code, type, act, place].join("|");
  }
  function corrInfo(e) {
    const ev = corrByKey.get(eventKey(e));
    if (!ev) return null;
    const c = ev.corroboration || {}, st = c.strength || "none";
    if (st === "none") return null;
    const types = Array.isArray(c.types) ? c.types : [];
    const n = Number(c.sources_count || ev.sources_count || (Array.isArray(c.sources) ? c.sources.length : 0) || (Array.isArray(ev.sources) ? ev.sources.length : 0) || types.length || 1);
    if (st === "strong") return { level: "strong", n, text: types.includes("official") ? "ПОДТВЕРЖДЕНО ОФИЦИАЛЬНО" : "ПОДТВЕРЖДЕНО " + n + " ИСТОЧНИКАМИ" };
    return { level: "weak", n, text: "ЧАСТИЧНО ПОДТВЕРЖДЕНО" };
  }
  async function loadCorroboration() {
    try {
      let base;
      try {
        const raw = (typeof settings !== "undefined" && settings && settings.remote_url) || "";
        base = raw ? new URL(raw, location.href) : new URL("snapshot_v2.json", location.href);
        if (/snapshot\.json$/i.test(base.pathname)) base.pathname = base.pathname.replace(/snapshot\.json$/i, "snapshot_v2.json");
        else if (!/snapshot_v2\.json$/i.test(base.pathname)) base = new URL("snapshot_v2.json", location.href);
      } catch (_) { base = new URL("snapshot_v2.json", location.href); }
      base.searchParams.set("v", String(Date.now()));
      const r = await fetch(base.href, { cache: "no-store" });
      if (!r.ok) throw new Error("HTTP " + r.status);
      const data = await r.json();
      if (!data || !Array.isArray(data.events)) return;
      corrByKey.clear();
      for (const ev of data.events) corrByKey.set(eventKey(ev), ev);
      // П-9: те же срезы, что APK: active events; early = active+confirmed_official;
      // confirmed = confirmed_official или strong corroboration с official.
      const rs = Array.isArray(data.r_signals) ? data.r_signals : [];
      state.corrActive = data.events.filter((e) => String(e.status || "").toLowerCase() === "active").length;
      state.corrEarly = rs.filter((s) => s.status === "active" || s.status === "confirmed_official").length;
      state.corrConfirmed = rs.filter((s) => s.status === "confirmed_official" || (s.corroboration && s.corroboration.strength === "strong" && Array.isArray(s.corroboration.types) && s.corroboration.types.includes("official"))).length;
      state.corrUpdatedAt = Date.now();
      updateCorrUi();
    } catch (e) { /* офлайн/локальный file: подтверждения просто отсутствуют, ядро работает */ }
  }
  function updateCorrUi() {
    let strong = 0;
    for (const ev of corrByKey.values()) if ((ev.status || "").toLowerCase() === "active" && ev.corroboration && ev.corroboration.strength === "strong") strong++;
    for (const id of ["confirmedCount", "mapConfirmedCount"]) { const el = byId(id); if (el) el.textContent = String(strong); }
    updateBar();
    renderFeed(); renderOverlay();
  }
  function updateBar() {
    const useV2 = state.corrUpdatedAt != null;
    const active = useV2 ? state.corrActive : (Array.isArray(state.active) ? state.active.length : 0);
    const earlyNode = byId("earlyCount");
    const earlyLegacy = earlyNode && earlyNode.style.display !== "none" ? (Number((earlyNode.textContent.match(/\d+/) || [0])[0]) || 0) : 0;
    const early = useV2 ? state.corrEarly : earlyLegacy;
    const conf = byId("v026ConfirmedCount"), act = byId("v026ActiveCount"), ear = byId("v026EarlyCount");
    if (act) act.textContent = String(active);
    if (ear) ear.textContent = String(early);
    if (conf) conf.textContent = String(useV2 ? state.corrConfirmed : (window.__v025 ? window.__v025.confirmedCount : 0));
  }

  // ---------- W-7: вкладки статистики и 4 зоны удалённости ----------
  function renderV025Stats() {
    if (!byId("v025StatsView")) return;
    const agg = aggregateStatistics(statsWindowHours);
    document.querySelectorAll("[data-v025tab]").forEach((b) => b.classList.toggle("active", b.dataset.v025tab === state.statsTab));
    let html = "";
    if (state.statsTab === "types") {
      const rows = Object.keys(TYPES).map((t) => [TYPE_LABEL[t] || t, agg.byType[t] || 0]);
      for (const l of Object.keys(LEVELS)) rows.push([LEVELS[l].title || l, agg.byLevel[l] || 0]);
      html = rows.map(([n, c]) => '<div class="v025-stat-row"><span>' + escHtml(n) + '</span><span>' + c + '</span></div>').join("");
    } else if (state.statsTab === "regions") {
      const rows = [...agg.regions.entries()].sort((a, b) => b[1].total - a[1].total || String(NAMES.get(a[0]) || a[0]).localeCompare(String(NAMES.get(b[0]) || b[0]), "ru"));
      html = rows.length ? rows.map(([code, g]) => '<div class="v025-stat-row"><span>' + escHtml(NAMES.get(code) || code) + '</span><span>' + g.total + '</span></div>').join("") : '<div class="stats-zero">За окно событий нет.</div>';
    } else {
      const zones = ["0-100", "100-500", "500-1000", ">1000"].map((z) => ({ z, n: 0, regions: new Set() }));
      const zm = new Map(zones.map((x) => [x.z, x]));
      const rows = statistics.filter((r) => r.received_at >= Date.now() - statsWindowHours * 3600000 && r.received_at <= Date.now() + 300000);
      let miss = 0;
      for (const r of rows) { const c = DATA.centers[r.region_code]; if (c && zm.has(c.z)) { const x = zm.get(c.z); x.n++; x.regions.add(r.region_code); } else miss++; }
      const chips = byId("v025ZoneChips"); chips.hidden = false;
      chips.innerHTML = zones.map((x) => '<button type="button" class="v025-zone' + (state.zone === x.z ? " active" : "") + '" data-zone="' + x.z + '">' + ZONE_LABEL[x.z] + ' <b>' + x.n + '</b></button>').join("");
      chips.querySelectorAll("[data-zone]").forEach((b) => { b.onclick = () => { state.zone = state.zone === b.dataset.zone ? null : b.dataset.zone; renderV025Stats(); }; });
      const zone = state.zone ? zm.get(state.zone) : null;
      if (zone) {
        const list = [...zone.regions].map((code) => [code, rows.filter((r) => r.region_code === code).length]).sort((a, b) => b[1] - a[1]);
        html = list.length ? list.map(([c, n]) => '<div class="v025-stat-row"><span>' + escHtml(NAMES.get(c) || c) + '</span><span>' + n + '</span></div>').join("") : '<div class="stats-zero">В зоне нет событий за окно.</div>';
      } else html = '<div class="v025-stats-note">Выберите зону, чтобы увидеть регионы. Сумма по зонам: ' + zones.reduce((a, x) => a + x.n, 0) + (miss ? " · без координат: " + miss : "") + ' = всего ' + agg.total + '.</div>';
      html += '<div class="v025-stats-note">Расстояние региона — от административного центра до границы РФ–Украина (та же метрика Д-10, что в APK). Окно: ' + agg.hours + ' ч.</div>';
    }
    byId("v025StatsView").innerHTML = html;
    if (state.statsTab !== "distance") byId("v025ZoneChips").hidden = true;
  }

  function patchFunctions() {
    const origCamera = renderCamera;
    renderCamera = function () { origCamera.apply(this, arguments); drawRoads(); drawCities(); };
    const origOverlay = renderOverlay;
    renderOverlay = function () {
      origOverlay.apply(this, arguments);
      updateBar();
      const overlay = byId("mapOverlay"), m = camera.model, p = camera.pose;
      if (!overlay || !m || !p) return;
      overlay.querySelectorAll(".v025-map-badge").forEach((x) => x.remove());
      const seen = new Set();
      for (const ev of corrByKey.values()) {
        if ((ev.status || "").toLowerCase() !== "active") continue;
        const info = corrInfo(ev); if (!info) continue;
        const code = ev.region_code, region = REGION_BY.get(code);
        let pt = null, city = ev.place ? findCity(ev.place) : null;
        if (city) pt = m.worldToScreen(p, city.x, city.y); else if (region && region.l) pt = m.worldToScreen(p, region.l[0], region.l[1]);
        if (!pt || !Number.isFinite(pt.x) || !Number.isFinite(pt.y) || pt.x < 0 || pt.x > m.W || pt.y < 0 || pt.y > m.H) continue;
        const k = code + "|" + Math.round(pt.x) + "|" + Math.round(pt.y); if (seen.has(k)) continue; seen.add(k);
        const el = document.createElement("div"); el.className = "v025-map-badge " + info.level;
        el.style.left = pt.x + "px"; el.style.top = (pt.y - (city ? 10 : 2)) + "px";
        el.textContent = info.level === "strong" ? "✓ " + (info.text.includes("ОФИЦИАЛЬНО") ? "офиц." : info.n + " ист.") : "✓ частично";
        overlay.appendChild(el);
      }
    };
    const origFeed = renderFeed;
    renderFeed = function () {
      origFeed.apply(this, arguments);
      const rows = [...document.querySelectorAll("#feedList .event-row")], list = visibleEvents();
      rows.forEach((row, i) => {
        const e = list[i]; if (!e) return; const info = corrInfo(e); if (!info) return;
        let el = row.querySelector(".v025-corr");
        if (!el) { el = document.createElement("span"); el.className = "v025-corr " + info.level; const sub = row.querySelector(".event-sub") || row.querySelector(".event-content") || row; sub.appendChild(el); }
        el.textContent = info.text;
      });
    };
    const origStats = renderStatistics;
    renderStatistics = function () { origStats.apply(this, arguments); renderV025Stats(); };
  }

  function bind() {
    const mw = byId("mapWrap");
    if (mw) {
      mw.addEventListener("pointerup", onRoadTap, true);
      mw.addEventListener("pointerup", (e) => {
        if (!camera.model || !camera.pose || !gesture || gesture.dragged || performance.now() - gesture.start >= 650) return;
        const loc = pointerLocal(e), c = hitTestCity(loc.x, loc.y);
        if (c) { openCity(c, { focus: false }); gesture.dragged = true; }
      }, true);
      // P-6: колесо над картой — зум к точке курсора; тач-жесты не затрагиваются.
      mw.addEventListener("wheel", (e) => {
        if (!camera.model || !camera.pose) return;
        const loc = pointerLocal(e); e.preventDefault();
        const f = e.deltaY < 0 ? Math.pow(1.18, Math.max(1, Math.min(4, Math.abs(e.deltaY) / 100))) : 1 / Math.pow(1.18, Math.max(1, Math.min(4, Math.abs(e.deltaY) / 100)));
        cancelAutoZoom();
        setCameraPose(camera.model.transform(camera.pose, loc.x, loc.y, 0, 0, f));
      }, { passive: false });
    }
    const rt = byId("v026RoadsToggle");
    if (rt) {
      rt.checked = state.roadsEnabled;
      rt.onchange = () => {
        state.roadsEnabled = rt.checked;
        try { localStorage.setItem("karta_panel_v026_roads", rt.checked ? "1" : "0"); } catch (_) {}
        if (!rt.checked) state.selectedRoad = null;
        renderRoadInfo(); drawRoads();
      };
    }
    const zi = byId("v026ZoomIn"), zo = byId("v026ZoomOut"), ov = byId("v026Overview");
    if (zi) zi.onclick = () => zoomBy(1.55);
    if (zo) zo.onclick = () => zoomBy(1 / 1.55);
    if (ov) ov.onclick = overviewAction;
    const input = byId("citySearchInput"), clear = byId("citySearchClear");
    if (input) {
      input.addEventListener("input", renderCityResults);
      input.addEventListener("keydown", (e) => {
        if (e.key === "Enter") { const first = document.querySelector("#citySearchResults [data-city]"); if (first) first.click(); }
        if (e.key === "Escape") { input.value = ""; renderCityResults(); }
      });
    }
    if (clear) clear.onclick = () => { if (input) { input.value = ""; renderCityResults(); input.focus(); } };
    document.querySelectorAll("[data-v025tab]").forEach((b) => { b.onclick = () => { state.statsTab = b.dataset.v025tab; if (state.statsTab !== "distance") state.zone = null; renderV025Stats(); }; });
    const si = byId("citySearchInput"); if (si) { si.addEventListener("focus", () => { if (si.value.trim().length >= 2) renderCityResults(); }); }
  }
  function initPwa() {
    if ("serviceWorker" in navigator && /^https?:$/.test(location.protocol)) {
      navigator.serviceWorker.register("./sw.js").catch(() => {});
    }
  }

  window.__v025 = {
    data: DATA,
    state,
    drawRoads,
    hitTestRoad,
    selectRoad,
    openCity,
    zoomToCity,
    drawCities,
    hitTestCity,
    visibleCitiesAt,
    activeCityTier,
    loadCorroboration,
    corrInfo,
    corrByKey,
    updateCorrUi,
    renderV025Stats,
    get roadsCount() { return DATA.roads.length; },
    get roadsEnabled() { return state.roadsEnabled; },
    get citiesCount() { return DATA.cities.length; },
    get confirmedCount() { let n = 0; for (const ev of corrByKey.values()) if ((ev.status || "").toLowerCase() === "active" && ev.corroboration && ev.corroboration.strength === "strong") n++; return n; },
    get corrLoaded() { return corrByKey.size; },
  };

  function start() {
    initDom();
    buildRoadPaths();
    patchFunctions();
    bind();
    initPwa();
    renderCamera();
    renderOverlay();
    renderFeed();
    renderV025Stats();
    loadCorroboration();
    setInterval(loadCorroboration, 30000);
    updateBar();
    setInterval(updateBar, 300);
    setInterval(() => { if (state.foundCity) { if (Date.now() >= state.foundUntil) state.foundCity = null; drawCities(); } }, 200);
    window.addEventListener("resize", () => requestAnimationFrame(drawRoads));
  }
  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", () => setTimeout(start, 0)); else setTimeout(start, 0);
})();
