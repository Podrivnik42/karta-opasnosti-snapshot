/* v02.5 «Страж» — надстройка поверх проверенного ядра v02.4. Данные/API только читаются. */
(function () {
  "use strict";
  const DATA = window.__V025_DATA;
  if (!DATA) return;
  const byId = (id) => document.getElementById(id);
  const escHtml = (v) => String(v ?? "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
  const nf = new Intl.NumberFormat("ru-RU");
  const TYPE_LABEL = { drone: "БПЛА", missile: "Ракетная опасность", air: "Воздушная тревога", aviation: "Авиационная опасность" };
  // v02.8 П-15: подписи типов НП — как в установленной карточке APK.
  const KIND = { 1: "город", 2: "ПГТ", 3: "населённый пункт", 0: "населённый пункт" };
  const ZONE_LABEL = { "0-100": "0–100 км", "100-500": "100–500 км", "500-1000": "500–1000 км", ">1000": ">1000 км" };
  let roadsEnabled = false;
  try { roadsEnabled = localStorage.getItem("karta_panel_v026_roads") === "1"; } catch (_) {}
  let riversEnabled = true;
  try { riversEnabled = localStorage.getItem("karta_panel_v028_rivers") !== "0"; } catch (_) {}
  const ROADS_VISIBLE_LOG_ZOOM = 4.8;
  const ROUTES_KEY = "karta_panel_v030_routes";
  let savedRoutes = [];
  try { savedRoutes = JSON.parse(localStorage.getItem(ROUTES_KEY) || "[]"); } catch (_) {}
  const validRouteRefs = new Set(DATA.roads.map((r) => r.r));
  const initialRoutes = Array.isArray(savedRoutes) ? savedRoutes.filter((ref) => validRouteRefs.has(ref)).slice(0, 64) : [];
  const state = { selectedRoad: initialRoutes.length ? DATA.roads.find((r) => r.r === initialRoutes[initialRoutes.length - 1]) : null, selectedRoads: initialRoutes, selectedCity: null, selectedRegion: null, statsTab: "types", zone: null, corrUpdatedAt: null, roadsEnabled, riversEnabled, corrActive: 0, corrEarly: 0, corrConfirmed: 0, foundCity: null, foundCityId: null, foundUntil: 0 };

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
      byId("map").insertAdjacentHTML("afterend", '<canvas id="riversCanvas" class="v028-rivers-canvas" aria-hidden="true"></canvas><canvas id="citiesCanvas" class="v026-cities-canvas" aria-hidden="true"></canvas><canvas id="roadsCanvas" class="v025-roads-canvas" aria-hidden="true"></canvas>');
      byId("map").insertAdjacentHTML("beforeend", '<path id="v028RegionOutline" class="v028-region-outline" fill="none"></path>');
      wrap.insertAdjacentHTML("beforeend", '<div id="v026Bar" class="v026-bar" role="toolbar" aria-label="Панель карты и угроз"><div class="v026-zoom"><button id="v026ZoomOut" type="button" aria-label="Отдалить карту" title="Отдалить">−</button><button id="v026ZoomIn" type="button" aria-label="Приблизить карту" title="Приблизить">+</button><button id="v026Overview" type="button" aria-label="Показать всю Россию" title="Вся Россия">⌂</button></div><button type="button" id="v026ChipActive" class="v026-chip v026-chip-active">АКТИВНЫЕ: <b id="v026ActiveCount">0</b></button><button type="button" id="v026ChipEarly" class="v026-chip v026-chip-early">РАННИЕ: <b id="v026EarlyCount">0</b></button><button type="button" id="v026ChipConfirmed" class="v026-chip v026-chip-confirmed">ПОДТВЕРЖДЁННЫЕ: <b id="v026ConfirmedCount">0</b></button></div><div id="roadInfo" class="v025-road-info" hidden></div><div id="cityCard" class="v025-city-card" hidden></div><div id="regionCard" class="v025-city-card v028-region-card" hidden></div>');
    }
    const sheet = document.querySelector("#settingsOverlay .settings-sheet");
    const settingsHead = sheet && sheet.querySelector(".settings-head");
    if (settingsHead && !byId("v026RoadsToggle")) {
      settingsHead.insertAdjacentHTML("afterend", '<div class="v026-setting-row"><div><b>Слой трасс</b><small>Федеральные трассы на карте. По умолчанию выключен; включается этим тумблером.</small></div><label class="v026-switch"><input id="v026RoadsToggle" type="checkbox"><span></span></label></div>');
      settingsHead.insertAdjacentHTML("afterend", '<div class="v026-setting-row"><div><b>Слой рек</b><small>Реки России на карте, как в APK. По умолчанию включён; выключение немедленно убирает слой.</small></div><label class="v026-switch"><input id="v028RiversToggle" type="checkbox" checked><span></span></label></div>');
      const roadsRow = byId("v026RoadsToggle") && byId("v026RoadsToggle").closest(".v026-setting-row");
      if (roadsRow && !byId("routePicker")) roadsRow.insertAdjacentHTML("afterend", '<details id="routePicker" class="v030-route-picker"><summary>Выбранные трассы <b id="routeSelectedCount">0</b></summary><div id="routePickerList" class="v030-route-list"></div></details>');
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
    const selected = selectedRouteSet();
    const roadsVisible = state.roadsEnabled && (p.logZoom + 1e-4 >= ROADS_VISIBLE_LOG_ZOOM);
    if (!roadsVisible && !selected.size) return;
    ctx.save();
    ctx.setTransform(k, 0, 0, k, dpr * (m.W / 2 - p.centerX * s), dpr * (m.H / 2 - p.centerY * s));
    ctx.lineJoin = "round";
    ctx.lineCap = "round";
    if (roadsVisible) {
      ctx.strokeStyle = "rgba(143,168,188,0.48)";
      ctx.lineWidth = 1.05 / s;
      ctx.stroke(allRoadsPath);
    }
    for (const r of DATA.roads) {
      if (!selected.has(r.r)) continue;
      const sel = roadPaths.get(r.r);
      if (!sel) continue;
      ctx.strokeStyle = "rgba(6,19,31,0.92)";
      ctx.lineWidth = 4.6 / s;
      ctx.stroke(sel);
      ctx.strokeStyle = "#4cddf7";
      ctx.lineWidth = 2.4 / s;
      ctx.stroke(sel);
    }
    ctx.restore();
  }
  // ---------- П-13: реки России, тот же ассет rivers_russia.json, что в APK (151; 28 магистралей) ----------
  const riverPaths = [];
  let riversBuilt = false;
  function buildRiverPaths() {
    riversBuilt = true; riverPaths.length = 0;
    for (const r of (DATA.rivers || [])) {
      const p = new Path2D(), minor = new Path2D(); let hasMinor = false;
      for (const line of r.l || []) {
        if (line.length < 4) continue;
        p.moveTo(line[0], line[1]);
        for (let i = 2; i + 1 < line.length; i += 2) p.lineTo(line[i], line[i + 1]);
      }
      riverPaths.push({ r, p, minor, hasMinor });
    }
  }
  function drawRivers() {
    const cv = byId("riversCanvas");
    if (!cv || !camera.model || !camera.pose) return;
    if (!state.riversEnabled) {
      const c0 = cv.getContext("2d"); if (c0) { c0.setTransform(1, 0, 0, 1, 0, 0); c0.clearRect(0, 0, cv.width, cv.height); }
      return;
    }
    const m = camera.model, p = camera.pose, W = byId("mapWrap").clientWidth, H = byId("mapWrap").clientHeight;
    if (W <= 0 || H <= 0) return;
    const dpr = Math.min(window.devicePixelRatio || 1, 2), pw = Math.round(W * dpr), ph = Math.round(H * dpr);
    if (cv.width !== pw || cv.height !== ph) { cv.width = pw; cv.height = ph; }
    const ctx = cv.getContext("2d"); if (!ctx) return;
    ctx.setTransform(1, 0, 0, 1, 0, 0); ctx.clearRect(0, 0, cv.width, cv.height);
    if (!riversBuilt) buildRiverPaths();
    const s = m.scale(p), k = dpr * s;
    ctx.save();
    ctx.setTransform(k, 0, 0, k, dpr * (m.W / 2 - p.centerX * s), dpr * (m.H / 2 - p.centerY * s));
    ctx.lineJoin = "round"; ctx.lineCap = "round";
    // Толщины/иерархия как в APK: магистраль 1.8 dp ярче, приток 0.9 dp приглушён.
    for (const x of riverPaths) if (x.r.m) { ctx.strokeStyle = "rgba(79,166,216,0.78)"; ctx.lineWidth = 1.8 / s; ctx.stroke(x.p); }
    for (const x of riverPaths) if (!x.r.m) { ctx.strokeStyle = "rgba(68,139,184,0.52)"; ctx.lineWidth = 0.9 / s; ctx.stroke(x.p); }
    ctx.restore();
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.textBaseline = "middle"; ctx.font = "600 10px 'Segoe UI',Roboto,Arial,sans-serif";
    for (const x of riverPaths) {
      if (!x.r.lab || (x.r.m ? p.logZoom < 1.0 : p.logZoom < 3.0)) continue;
      const pt = m.worldToScreen(p, x.r.lab[0], x.r.lab[1]);
      if (pt.x < 8 || pt.x > W - 8 || pt.y < 12 || pt.y > H - 12) continue;
      ctx.lineWidth = 3; ctx.strokeStyle = "rgba(5,15,25,.86)"; ctx.strokeText(x.r.n, pt.x, pt.y);
      ctx.fillStyle = "#8ed4f2"; ctx.fillText(x.r.n, pt.x, pt.y);
    }
  }
  // ---------- P-4: города по эшелонам APK (порог logZoom; старт Z0 — чисто) ----------
  const CITY_MIN_LOG = { 1: 1.0, 2: 1.5, 3: 2.5, 4: 3.5, 5: 4.5 };
  function activeCityTier(logZoom) {
    let tier = 0;
    for (const t of [1, 2, 3, 4, 5]) if (logZoom + 1e-4 >= CITY_MIN_LOG[t]) tier = t;
    return tier;
  }
  let cityLabelHits = [], cityDotHits = [], cityLabelTexts = [];
  function isCityOnMap(c) {
 return !c.minor && (!c.nat || c.k === 1 || c.k === 2 || (c.p || 0) >= 5000);
  }
  function visibleCitiesAt(logZoom) {
    const tier = activeCityTier(logZoom);
    if (!tier) return [];
    return DATA.cities.filter((c) => isCityOnMap(c) && c.t <= tier);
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
    cityLabelHits = []; cityDotHits = []; cityLabelTexts = [];
    // Стартовый экран чистый: каталог НП показываем только после ручного зума/жеста,
    // а не из-за авто-приближения к тревоге при загрузке.
    const tier = camera.autoCancelled ? activeCityTier(p.logZoom) : 0;
    if (!tier) return;
    const cities = visibleCitiesAt(p.logZoom);
    const onScreen = [];
    for (const c of cities) {
      const pt = m.worldToScreen(p, c.x, c.y);
      if (pt.x < -20 || pt.x > W + 20 || pt.y < -20 || pt.y > H + 20) continue;
      onScreen.push({ c, pt });
    }
    // 1.9: регион в скобках — ТОЛЬКО при одноимённой коллизии в видимом окне.
    const nameCounts = new Map();
    for (const x of onScreen) { const k = x.c.n.trim().toLowerCase(); nameCounts.set(k, (nameCounts.get(k) || 0) + 1); }
    function cityLabel(c) {
      const collides = (nameCounts.get(c.n.trim().toLowerCase()) || 0) > 1;
      return collides ? c.n + " (" + (c.rn || c.rc || "регион не определён") + ")" : c.n;
    }
    const placed = new Set();
    ctx.textBaseline = "middle";
    ctx.font = "600 11px 'Segoe UI',Roboto,Arial,sans-serif";
    for (const { c, pt } of onScreen) {
      const r = c.t === 1 ? 4 : c.t === 2 ? 3.4 : c.t === 3 ? 2.8 : 2.1;
      ctx.beginPath(); ctx.arc(pt.x, pt.y, r, 0, Math.PI * 2);
      ctx.fillStyle = c.t <= 2 ? "#ffe2a6" : "#d7e9f7";
      ctx.fill();
      ctx.lineWidth = 1; ctx.strokeStyle = "rgba(6,17,27,.9)"; ctx.stroke();
      cityDotHits.push({ c, x: pt.x, y: pt.y });
      // Подпись — только для крупнейших эшелонов или если рядом свободно.
      const cell = Math.floor(pt.x / 78) + ":" + Math.floor(pt.y / 22);
      if ((c.t <= 2 || !placed.has(cell)) && !placed.has(cell)) {
        placed.add(cell);
        const label = cityLabel(c);
        ctx.font = c.t === 1 ? "700 12px 'Segoe UI',Roboto,Arial,sans-serif" : "600 11px 'Segoe UI',Roboto,Arial,sans-serif";
        ctx.lineWidth = 3; ctx.strokeStyle = "rgba(5,13,23,.92)"; ctx.strokeText(label, pt.x + 6, pt.y - 1);
        ctx.fillStyle = c.t === 1 ? "#fff4d6" : "#e6f4ff"; ctx.fillText(label, pt.x + 6, pt.y - 1);
        const tw = ctx.measureText(label).width;
        // П-14: хит-зона самой подписи — не меньше 44 px по высоте (и 44 px по ширине для коротких имён).
        const hit = { c, left: pt.x + 2, right: pt.x + 2 + Math.max(44, tw + 12), top: pt.y - 22, bottom: pt.y + 22 };
        cityLabelHits.push(hit); cityLabelTexts.push({ id: c.id, text: label, ...hit });
      }
    }
    // П-8: найденный поиском город — крупная золотая плашка с пульсацией 45с.
    if (state.foundCity && Date.now() < state.foundUntil) {
      const found = DATA.cities.find((c) => state.foundCityId && c.id === state.foundCityId) || DATA.cities.find((c) => c.n === state.foundCity);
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
    // Сначала точка/ядро маркера (чтобы увеличенная 44 px хит-зона чужой подписи
    // не перехватывала тап по самой точке), затем подпись ≥44 px.
    let best = null, bestD = threshold;
    for (const h of cityDotHits) {
      const d = Math.hypot(x - h.x, y - h.y);
      if (d < bestD) { bestD = d; best = h.c; }
    }
    if (best) return best;
    for (let i = cityLabelHits.length - 1; i >= 0; i--) {
      const h = cityLabelHits[i];
      if (x >= h.left && x <= h.right && y >= h.top && y <= h.bottom) return h.c;
    }
    return best;
  }
  function pointSegmentDistance(px, py, ax, ay, bx, by) {
    const dx = bx - ax, dy = by - ay, l2 = dx * dx + dy * dy;
    const t = l2 ? Math.max(0, Math.min(1, ((px - ax) * dx + (py - ay) * dy) / l2)) : 0;
    return Math.hypot(px - (ax + t * dx), py - (ay + t * dy));
  }
  function selectedRouteSet() {
    return new Set(Array.isArray(state.selectedRoads) ? state.selectedRoads : []);
  }
  function persistRoutes() {
    try { localStorage.setItem(ROUTES_KEY, JSON.stringify(state.selectedRoads || [])); } catch (_) {}
  }
  function syncLegacyRoad() {
    const set = selectedRouteSet();
    state.selectedRoad = DATA.roads.filter((r) => set.has(r.r)).pop() || null;
  }
  function toggleRouteRef(ref) {
    const set = selectedRouteSet();
    if (set.has(ref)) set.delete(ref); else set.add(ref);
    state.selectedRoads = DATA.roads.filter((r) => set.has(r.r)).map((r) => r.r);
    syncLegacyRoad(); persistRoutes();
    if (typeof renderRoutePicker === "function") renderRoutePicker();
    renderRoadInfo(); drawRoads();
    return set.has(ref);
  }
  function hitTestRoad(x, y, threshold = 14) {
    if (!camera.model || !camera.pose) return null;
    const m = camera.model, p = camera.pose;
    const selected = selectedRouteSet();
    const roadsVisible = state.roadsEnabled && (p.logZoom + 1e-4 >= ROADS_VISIBLE_LOG_ZOOM);
    let best = null, bestD = threshold;
    for (const r of DATA.roads) {
      if (!roadsVisible && !selected.has(r.r)) continue;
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
  function buildRoutePicker() {
    const list = byId("routePickerList");
    if (!list || list.dataset.built === "1") return;
    list.innerHTML = DATA.roads.slice().sort((a, b) => String(a.r).localeCompare(String(b.r), "ru")).map((r) =>
      '<label class="v030-route-row"><input type="checkbox" data-route-ref="' + escHtml(r.r) + '"><span><b>' + escHtml(r.r) + '</b>' + (r.n ? ' — ' + escHtml(r.n) : '') + '</span></label>'
    ).join("");
    list.dataset.built = "1";
    list.addEventListener("change", (e) => {
      const cb = e.target && e.target.closest ? e.target.closest("input[data-route-ref]") : null;
      if (cb) toggleRouteRef(cb.dataset.routeRef);
    });
  }
  function renderRoutePicker() {
    const list = byId("routePickerList");
    if (!list) return;
    const set = selectedRouteSet();
    list.querySelectorAll("input[data-route-ref]").forEach((cb) => { cb.checked = set.has(cb.dataset.routeRef); });
    const count = byId("routeSelectedCount");
    if (count) count.textContent = String(set.size);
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
    if (close) close.onclick = () => {
      state.selectedRoads = []; syncLegacyRoad(); persistRoutes();
      renderRoutePicker(); renderRoadInfo(); drawRoads();
    };
  }
  function selectRoad(r) {
    state.selectedRoads = r ? [r.r] : [];
    syncLegacyRoad(); persistRoutes();
    if (typeof renderRoutePicker === "function") renderRoutePicker();
    renderRoadInfo(); drawRoads();
    return !!r;
  }
  function onRoadTap(e) {
    if (e.target && e.target.closest && e.target.closest(".v028-region-label,.beacon-label")) return;
    if (!camera.model || !camera.pose || !gesture || gesture.dragged || performance.now() - gesture.start >= 650) return;
    const loc = pointerLocal(e);
    // Приоритет как в APK: точка/подпись города и подпись региона ВАЖНЕЕ линии трассы под ними.
    if (hitTestCity(loc.x, loc.y) || hitTestRegionLabel(loc.x, loc.y)) return;
    const r = hitTestRoad(loc.x, loc.y);
    if (!r) return;
    toggleRouteRef(r.r);
    gesture.dragged = true; // не переключать фильтр региона под тапом по трассе
  }

  // ---------- W-7: города, поиск, карточка UTM/удалённость ----------
  function renderCityResults() {
    const input = byId("citySearchInput"), res = byId("citySearchResults");
    if (!input || !res) return;
    const q = input.value.trim().toLowerCase();
    if (q.length < 2) { res.hidden = true; res.innerHTML = ""; return; }
    const found = DATA.cities.filter((c) => isCityOnMap(c) && c.n.toLowerCase().includes(q)).sort((a, b) => {
      const ap = a.n.toLowerCase().startsWith(q) ? 0 : 1, bp = b.n.toLowerCase().startsWith(q) ? 0 : 1;
      return ap - bp || a.t - b.t || (b.p || 0) - (a.p || 0) || a.n.localeCompare(b.n, "ru") || a.lat - b.lat;
    }).slice(0, 8);
    if (!found.length) { res.hidden = false; res.innerHTML = '<div class="v025-result">Город не найден</div>'; return; }
    res.hidden = false;
    res.innerHTML = found.map((c) => '<button type="button" class="v025-result" data-city-id="' + escHtml(c.id) + '">' + escHtml(c.n) + '<small>' + escHtml(c.rn || "") + ' · ' + (KIND[c.k] || KIND[0]) + ' · ' + (c.p ? nf.format(c.p) + " чел." : "население —") + '</small></button>').join("");
    res.querySelectorAll("[data-city-id]").forEach((b) => { b.onclick = () => { const c = DATA.cities.find((x) => x.id === b.dataset.cityId); if (c) zoomToCity(c); }; });
  }
  function zoomToCity(c) {
    if (!c) return;
    state.selectedCity = c;
    state.foundCity = c.n;
    state.foundCityId = c.id;
    state.foundUntil = Date.now() + 45000;
    const res = byId("citySearchResults"); if (res) res.hidden = true;
    cancelAutoZoom();
    if (camera.model && camera.pose) animateCamera(camera.model.focusPoint(c.x, c.y, 10), 800);
  }
  function openCity(c, opts) {
    if (!c) return;
    state.selectedCity = c;
    if (opts && opts.focus) zoomToCity(c);
    closeRegionCard();
    const box = byId("cityCard");
    if (!box) return;
    const roads = (c.r || []).join(", ") || "—";
    const pop = c.p ? nf.format(c.p) : "—";
    const elev = c.elev != null ? "~" + c.elev + " м н.у.м." : "—";
    const rows = [
      ["Регион", c.rn || "—"], ["Эшелон", String(c.t ?? "—")], ["Тип НП", KIND[c.k] || KIND[0]], ["Население", pop],
      ["Координаты", Number(c.lat).toFixed(4) + ", " + Number(c.lon).toFixed(4)], ["Плоские координаты (UTM)", c.u || "—"],
      ["Высота", elev], ["До границы с Украиной", Number.isFinite(c.d) ? Number(c.d).toFixed(2) + " км" : "—"],
      ["Зона", c.z || "—"], ["Трассы", roads], ["Река", c.riv || "—"], ["Площадь", "—"],
    ];
    let html = '<button class="v025-close" type="button" id="cityCardClose" aria-label="Закрыть карточку города">✕</button><h3>' + escHtml(c.n) + '</h3><div class="v025-kv">';
    for (const [label, value] of rows) html += '<span>' + escHtml(label) + '</span><span>' + escHtml(value) + '</span>';
    html += '</div>';
    if (c.cond) html += '<div class="v028-note">Граница условная (в OSM не нанесена)</div>';
    const activeEvents = (Array.isArray(state.active) ? state.active : []).filter((e) => e && e.regionCode === c.rc && String(e.place || "").trim().toLowerCase() === c.n.trim().toLowerCase()).length;
    if (activeEvents > 0) html += '<button type="button" class="v028-events-link" id="cityCardEvents">События: ' + activeEvents + '</button>';
    box.hidden = false;
    box.innerHTML = html;
    const close = byId("cityCardClose");
    if (close) close.onclick = () => { box.hidden = true; box.innerHTML = ""; state.selectedCity = null; };
    const ev = byId("cityCardEvents");
    if (ev) ev.onclick = () => { if (typeof setFilter === "function") setFilter("all"); if (typeof clearFilter === "function") clearFilter(); };
  }

  // ---------- П-12 / П-15: региональные подписи по эшелонам, жёлтая граница и карточка 24/48 ----------
  function regionLabelMinLogZoom(rankIndex) { return rankIndex < 8 ? 1.0 : rankIndex < 30 ? 1.5 : 2.0; }
  function regionLabelVisible(c, logZoom, rankIndex) { return logZoom + 1e-4 >= regionLabelMinLogZoom(rankIndex); }
  function timeMs(v) { const t = typeof v === "number" ? v : Date.parse(v); return Number.isFinite(t) ? t : null; }
  function regionSpan(zone) { return ({ "0-100": "0–100", "100-500": "100–500", "500-1000": "500–1000", ">1000": ">1000" })[zone] || zone; }
  function zoneByDistance(d) { return d <= 100 ? "0-100" : d <= 500 ? "100-500" : d <= 1000 ? "500-1000" : ">1000"; }
  function zeroCounts() { return { drone: 0, air: 0, missile: 0, total: 0 }; }
  function addBucket(c, type) {
    const t = String(type || "").toLowerCase();
    if (t === "drone" || t === "fpv") c.drone++;
    else if (t === "air" || t === "aviation") c.air++;
    else if (t === "missile") c.missile++;
    else return false;
    c.total++; return true;
  }
  function earlyOfficial(s) {
    return s && (s.status === "confirmed_official" || (s.corroboration && s.corroboration.strength === "strong" && Array.isArray(s.corroboration.types) && s.corroboration.types.includes("official")));
  }
  function earlySignalsNow() { try { return window.__earlyPanel && Array.isArray(window.__earlyPanel.signals) ? window.__earlyPanel.signals : []; } catch (_) { return []; } }
  function activeEventsNow() { try { return Array.isArray(state.active) ? state.active : []; } catch (_) { return []; } }
  /**
   * П-12: чистый агрегатор как buildRegionCardData в APK. Боевые — ALERT из statistics
   * (время activated_at/occurred_at/received_at); ранние/подтверждённые — signals раннего слоя.
   * Три типа (БПЛА/воздушная/ракетная) × три статуса × окна 24/48 + разбивка по НП.
   */
  function regionCardData(code, now = Date.now()) {
    const from24 = now - 24 * 3600000, from48 = now - 48 * 3600000;
    const stats = (typeof statistics !== "undefined" && Array.isArray(statistics)) ? statistics : [];
    const eventTime = (r) => timeMs(r.occurredAt ?? r.activated_at ?? r.received_at);
    const events = stats.filter((r) => r.region_code === code && String(r.kind || "").toUpperCase() === "ALERT" && (eventTime(r) ?? 0) >= from48 && (eventTime(r) ?? 0) <= now);
    const early = earlySignalsNow().filter((s) => s.region === code && (timeMs(s.first_at) ?? 0) >= from48 && (timeMs(s.first_at) ?? 0) <= now && ["drone", "fpv", "aviation", "missile"].includes(String(s.type || "").toLowerCase()));
    function aggregate(from) {
      const out = { active: zeroCounts(), early: zeroCounts(), confirmed: zeroCounts() };
      for (const r of events) { const t = eventTime(r); if (t >= from && t <= now) addBucket(out.active, r.danger_type); }
      for (const s of early) { const t = timeMs(s.first_at); if (t >= from && t <= now) addBucket(earlyOfficial(s) ? out.confirmed : out.early, s.type); }
      return out;
    }
    const rowMap = new Map();
    const row = (name) => { if (!rowMap.has(name)) rowMap.set(name, { name, active24: 0, active48: 0, early24: 0, early48: 0, confirmed24: 0, confirmed48: 0 }); return rowMap.get(name); };
    for (const r of events) {
      const t = eventTime(r), name = String(r.place || "").trim() || "Без привязки к НП", x = row(name);
      x.active48++; if (t >= from24) x.active24++;
    }
    for (const s of early) {
      const t = timeMs(s.first_at), name = String(s.place || "").trim() || "Без привязки к НП", x = row(name), conf = earlyOfficial(s);
      if (conf) { x.confirmed48++; if (t >= from24) x.confirmed24++; } else { x.early48++; if (t >= from24) x.early24++; }
    }
    const inRegion = DATA.cities.filter((c) => c.rc === code);
    const placeDistances = new Map();
    for (const c of inRegion) { const k = c.n.trim().toLowerCase(); if (!placeDistances.has(k) || c.d < placeDistances.get(k)) placeDistances.set(k, c.d); }
    const nearest = inRegion.length ? inRegion.reduce((a, b) => a.d <= b.d ? a : b) : null;
    const settlements = [...rowMap.values()].map((x) => {
      const d = placeDistances.has(x.name.trim().toLowerCase()) ? placeDistances.get(x.name.trim().toLowerCase()) : null;
      return { ...x, total24: x.active24 + x.early24 + x.confirmed24, total48: x.active48 + x.early48 + x.confirmed48, distanceKm: d, borderZone: d == null ? null : zoneByDistance(d) };
    }).sort((a, b) => (a.distanceKm ?? Infinity) - (b.distanceKm ?? Infinity) || b.total48 - a.total48 || b.total24 - a.total24 || a.name.toLowerCase().localeCompare(b.name.toLowerCase(), "ru"));
    return { code, name: (typeof NAMES !== "undefined" && NAMES.get(code)) || code, aggregate24: aggregate(from24), aggregate48: aggregate(from48), settlements, borderZone: nearest ? zoneByDistance(nearest.d) : null, nearestSettlement: nearest ? nearest.n : null, nearestSettlementKm: nearest ? nearest.d : null };
  }
  function countLine(label, c) {
    return '<div class="v028-ag-row"><b>' + escHtml(label) + ' · всего ' + c.total + '</b><span>БПЛА: ' + c.drone + '   ·   Воздушная: ' + c.air + '   ·   Ракетная: ' + c.missile + '</span></div>';
  }
  function renderRegionCard(data) {
    const box = byId("regionCard"); if (!box) return;
    let html = '<button class="v025-close" type="button" id="regionCardClose" aria-label="Закрыть карточку региона">✕</button><h3>' + escHtml(data.name) + '</h3>';
    if (data.borderZone) html += '<div class="v028-region-sub">в зоне ' + escHtml(regionSpan(data.borderZone)) + ' км</div>';
    html += '<div class="v028-section">АГРЕГАТ · 24 / 48 Ч</div>';
    for (const [h, agg] of [[24, data.aggregate24], [48, data.aggregate48]]) {
      html += '<div class="v028-hours">' + h + ' ч</div>' + countLine("Активные", agg.active) + countLine("Ранние", agg.early) + countLine("Подтверждённые", agg.confirmed);
    }
    html += '<div class="v028-section">РАЗБИВКА ПО НП</div>';
    if (!data.settlements.length) html += '<div class="v028-empty">Нет данных за 24/48 ч</div>';
    else html += data.settlements.map((r) => {
      const zone = r.borderZone ? '<span class="v028-row-zone">' + escHtml(r.distanceKm != null ? Math.round(r.distanceKm) + ' км · ' : '') + escHtml('в зоне ' + regionSpan(r.borderZone) + ' км') + '</span>' : '';
      return '<div class="v028-settlement"><div class="v028-settlement-name"><b>' + escHtml(r.name) + '</b>' + zone + '</div><span>24 ч: ' + r.total24 + ' (активные ' + r.active24 + ' · ранние ' + r.early24 + ' · подтверждённые ' + r.confirmed24 + ')</span><span>48 ч: ' + r.total48 + ' (активные ' + r.active48 + ' · ранние ' + r.early48 + ' · подтверждённые ' + r.confirmed48 + ')</span></div>';
    }).join("");
    html += '<div class="v028-empty">Конец списка</div>';
    box.innerHTML = html; box.hidden = false;
    const close = byId("regionCardClose"); if (close) close.onclick = closeRegionCard;
  }
  function setRegionOutline(code) {
    const path = byId("v028RegionOutline"), r = code && typeof REGION_BY !== "undefined" ? REGION_BY.get(code) : null;
    if (!path) return;
    if (r) { path.setAttribute("d", r.d); path.style.display = "block"; } else { path.removeAttribute("d"); path.style.display = "none"; }
  }
  function closeRegionCard() {
    state.selectedRegion = null; setRegionOutline(null);
    const box = byId("regionCard"); if (box) { box.hidden = true; box.innerHTML = ""; }
  }
  function openRegion(code) {
    if (typeof REGION_BY === "undefined" || !REGION_BY.get(code)) return false;
    state.selectedRegion = code;
    const city = byId("cityCard"); if (city) { city.hidden = true; city.innerHTML = ""; state.selectedCity = null; }
    renderRegionCard(regionCardData(code)); setRegionOutline(code); renderOverlay();
    return true;
  }
  let regionLabelHits = [];
  function hitTestRegionLabel(x, y) {
    for (let i = regionLabelHits.length - 1; i >= 0; i--) { const h = regionLabelHits[i]; if (x >= h.left && x <= h.right && y >= h.top && y <= h.bottom) return h; }
    return null;
  }
  function renderRegionLabels(m, p, overlay) {
    if (typeof REGIONS === "undefined" || !overlay) return;
    regionLabelHits = [];
    const active = typeof activeCodes === "function" ? new Set(activeCodes()) : new Set();
    const ordered = [...REGIONS].filter((r) => r && r.c && r.l && r.n).sort((a, b) => (DATA.regionArea[b.c] || 0) - (DATA.regionArea[a.c] || 0));
    ordered.forEach((r, idx) => {
      if (!regionLabelVisible(r, p.logZoom, idx)) return;
      const s = m.worldToScreen(p, r.l[0], r.l[1]);
      if (s.x < -40 || s.x > m.W + 40 || s.y < -20 || s.y > m.H + 20) return;
      if (!active.has(r.c)) {
        const el = document.createElement("button"); el.type = "button"; el.className = "v028-region-label"; el.dataset.region = r.c; el.textContent = r.n;
        el.style.left = s.x.toFixed(1) + "px"; el.style.top = s.y.toFixed(1) + "px";
        el.title = r.n + " — открыть карточку региона"; el.onclick = (e) => { e.preventDefault(); e.stopPropagation(); openRegion(r.c); };
        overlay.appendChild(el);
        const b = el.getBoundingClientRect(), wr = byId("mapWrap").getBoundingClientRect();
        regionLabelHits.push({ code: r.c, left: b.left - wr.left, right: b.right - wr.left, top: b.top - wr.top, bottom: b.bottom - wr.top });
      }
    });
    // Существующие активные маячки-подписи регионов тоже кликабельны (не меняем их вид).
    overlay.querySelectorAll(".beacon-label").forEach((el) => {
      const txt = el.textContent.trim().toLowerCase(); const r = REGIONS.find((x) => x.n.trim().toLowerCase() === txt);
      if (!r) return; el.dataset.region = r.c; el.setAttribute("role", "button"); el.setAttribute("tabindex", "0");
      el.onclick = (e) => { e.preventDefault(); e.stopPropagation(); openRegion(r.c); };
      const b = el.getBoundingClientRect(), wr = byId("mapWrap").getBoundingClientRect();
      regionLabelHits.push({ code: r.c, left: b.left - wr.left, right: b.right - wr.left, top: b.top - wr.top, bottom: b.bottom - wr.top });
    });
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
    renderCamera = function () { origCamera.apply(this, arguments); drawRivers(); drawRoads(); drawCities(); };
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
      renderRegionLabels(m, p, overlay);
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
        if (e.target && e.target.closest && e.target.closest(".v028-region-label,.beacon-label")) return;
        if (!camera.model || !camera.pose || !gesture || gesture.dragged || performance.now() - gesture.start >= 650) return;
        const loc = pointerLocal(e), c = hitTestCity(loc.x, loc.y);
        if (c) { openCity(c, { focus: false }); gesture.dragged = true; }
      }, true);
      // Приоритет как в APK: город → подпись региона. DOM-подписи не перехватывают тап.
      mw.addEventListener("pointerup", (e) => {
        if (!camera.model || !camera.pose || !gesture || gesture.dragged || performance.now() - gesture.start >= 650) return;
        const loc = pointerLocal(e), h = hitTestRegionLabel(loc.x, loc.y);
        if (h) { openRegion(h.code); gesture.dragged = true; }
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
        renderRoadInfo(); drawRoads();
      };
    }
    const rvt = byId("v028RiversToggle");
    if (rvt) {
      rvt.checked = state.riversEnabled;
      rvt.onchange = () => {
        state.riversEnabled = rvt.checked;
        try { localStorage.setItem("karta_panel_v028_rivers", rvt.checked ? "1" : "0"); } catch (_) {}
        drawRivers();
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
    toggleRouteRef,
    renderRoutePicker,
    get selectedRoads() { return (state.selectedRoads || []).slice(); },
    get roadsVisibleLogZoom() { return ROADS_VISIBLE_LOG_ZOOM; },
    openCity,
    zoomToCity,
    drawCities,
    hitTestCity,
    visibleCitiesAt,
    activeCityTier,
    isCityOnMap,
    drawRivers,
    openRegion,
    closeRegionCard,
    regionCardData,
    regionLabelVisible,
    renderRegionLabels,
    hitTestRegionLabel,
    get regionLabelHits() { return regionLabelHits; },
    get riversCount() { return (DATA.rivers || []).length; },
    get riversEnabled() { return state.riversEnabled; },
    get cityLabelHits() { return cityLabelHits; },
    get cityDotHits() { return cityDotHits; },
    get cityLabelTexts() { return cityLabelTexts; },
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
    buildRoutePicker();
    renderRoutePicker();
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
    window.addEventListener("resize", () => requestAnimationFrame(() => { drawRivers(); drawRoads(); drawCities(); }));
  }
  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", () => setTimeout(start, 0)); else setTimeout(start, 0);
})();
