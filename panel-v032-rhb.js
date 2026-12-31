/* v02.12: чип РХБ ОБСТАНОВКА. Боевой результат — только из snapshot.rhb_report;
   пустой отчёт показывает ровно одну строку «нет данных по сводке за период». */
(function () {
  'use strict';
  var RHB_CHIP_VISIBLE_WHEN_EMPTY = true;
  var RHB_TTS_ENABLED = false; // до боевых данных голос не включаем
  var W = { version: '02.13', visibleWhenEmpty: RHB_CHIP_VISIBLE_WHEN_EMPTY, ttsEnabled: RHB_TTS_ENABLED,
    _open: false, hasData: false, report: null, remoteReport: null, fixture: null, lastStatus: null,
    background: null, events: [], generatedAt: null, lastMaterialAt: null, regionCode: null,
    selectedCityId: null, radiusKm: 50 };
  window.__rhb = W;
  function byId(id) { return document.getElementById(id); }
  function esc(v) { return String(v == null ? '' : v).replace(/[&<>"']/g, function (c) { return ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c]; }); }
  function settings() { try { return window.__panelDebug && window.__panelDebug.settings || null; } catch (_) { return null; } }
  function isDemo() { var s = settings(); return !!(s && s.source_mode === 'DEMO'); }
  function data() { return window.__v025 && window.__v025.data ? window.__v025.data : null; }
  function validRegion(code) { var d = data(); return !!(d && code && d.centers && d.centers[code]); }
  function region() {
    var s = window.__v025 && window.__v025.state;
    if (s && validRegion(s.selectedRegion)) return s.selectedRegion;
    try { if (typeof settings !== 'undefined' && validRegion(settings.my_region_code)) return settings.my_region_code; } catch (_) {}
    return 'RU-NVS';
  }
  function citiesFor(code) {
    var d = data(); if (!d) return [];
    var all = (d.cities || []).filter(function (c) { return c.rc === code && !c.minor && c.lat != null && c.lon != null; });
    all.sort(function (a, b) { return (Number(b.p) || 0) - (Number(a.p) || 0); });
    var top = all.slice(0, 15);
    var center = d.centers && d.centers[code] ? d.centers[code].n : null;
    if (center && !top.some(function (c) { return c.n === center; })) {
      var c0 = all.find(function (c) { return c.n === center; });
      if (c0) { if (top.length >= 15) top.pop(); top.unshift(c0); }
    }
    return top;
  }
  function storage(key, value) {
    try { if (value === undefined) return localStorage.getItem(key); localStorage.setItem(key, value); return value; }
    catch (_) { return null; }
  }
  function selectedCityId(code, cities) {
    var id = storage('rhb-city:' + code);
    if (id && cities.some(function (c) { return c.id === id; })) return id;
    var d = data(), center = d && d.centers && d.centers[code] ? d.centers[code].n : null;
    var c0 = cities.find(function (c) { return c.n === center; }) || cities[0];
    return c0 ? c0.id : null;
  }
  function pickCity(code, id) { if (!id) return; storage('rhb-city:' + code, id); sync(); }
  function haversineKm(aLat, aLon, bLat, bLon) {
    var R = 6371.0088, toRad = Math.PI / 180;
    var dLat = (bLat - aLat) * toRad, dLon = (bLon - aLon) * toRad;
    var s = Math.sin(dLat / 2) * Math.sin(dLat / 2) + Math.cos(aLat * toRad) * Math.cos(bLat * toRad) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
    return 2 * R * Math.atan2(Math.sqrt(s), Math.sqrt(1 - s));
  }
  function normalizeBackground(r) {
    if (!r || typeof r !== 'object' || !Array.isArray(r.posts)) return null;
    var posts = [];
    r.posts.forEach(function (p) {
      if (!p || !p.name || !isFinite(Number(p.lat)) || !isFinite(Number(p.lon))) return;
      var value = Number(p.value_mkr_h); if (!isFinite(value)) return;
      posts.push({ id: String(p.id || p.name), name: String(p.name), lat: Number(p.lat), lon: Number(p.lon),
        value_mkr_h: value, value_usv_h: isFinite(Number(p.value_usv_h)) ? Number(p.value_usv_h) : value / 100,
        measured_at: String(p.measured_at || ''), date: String(p.date || ''), time: String(p.time || '') });
    });
    if (!posts.length) return null;
    var stats = r.stats && typeof r.stats === 'object' ? r.stats : {};
    return { source: String(r.source || 'Росгидромет (ФИАЦ)'), measured_at: String(r.measured_at || ''),
      measured_at_iso: String(r.measured_at_iso || ''), fetched_at: String(r.fetched_at || ''),
      unit: String(r.unit || 'мкР/ч'), normal_limit_mkr: Number(r.normal_limit_mkr) || 35,
      stats: { count: Number(stats.count) || posts.length, min_mkr: Number(stats.min_mkr), max_mkr: Number(stats.max_mkr),
        median_mkr: Number(stats.median_mkr), above_norm: Number(stats.above_norm) || 0 }, posts: posts };
  }
  function normalizeEvents(items) {
    if (!Array.isArray(items)) return [];
    return items.filter(function (x) { return x && typeof x === 'object'; }).map(function (x) {
      return { region_code: x.region_code || null, danger_type: x.danger_type || 'chemical', level: x.level || null,
        status: x.status || null, place: x.place || null, occurred_at: x.occurred_at || null,
        source: x.source || null, quote: x.quote || '' };
    });
  }
  function fmtDate(value) {
    var d = value ? new Date(value) : null;
    if (!d || isNaN(d.getTime())) return '—';
    return String(d.getDate()).padStart(2, '0') + '.' + String(d.getMonth() + 1).padStart(2, '0') + '.' + d.getFullYear();
  }
  function fmtKm(value) { return (Math.round(Number(value) * 10) / 10).toString().replace('.', ',') + ' км'; }
  function cityPosts(city) {
    if (!city || !W.background) return [];
    return W.background.posts.map(function (p) { return { p: p, d: haversineKm(city.lat, city.lon, p.lat, p.lon) }; })
      .sort(function (a, b) { return a.d - b.d; });
  }
  function normStatus(v) { return v === 'нормальная' || v === 'не нормальная' ? v : null; }
  function rhbTimeMs(value) {
    var m = /^(\d{2})\.(\d{2})\.(\d{4})\s+(\d{2}):(\d{2})/.exec(String(value || ''));
    return m ? Date.UTC(Number(m[3]), Number(m[2]) - 1, Number(m[1]), Number(m[4]), Number(m[5])) : 0;
  }
  function normalize(r) {
    if (!r || typeof r !== 'object') return null;
    var status = normStatus(r.status);
    if (!status || !r.source_time || !r.source_name) return null;
    var hist = [];
    if (Array.isArray(r.history)) r.history.forEach(function (h) {
      if (!h || !normStatus(h.status) || !h.slice || !h.source_time || !h.source_name) return;
      hist.push({ slice: String(h.slice), source_time: String(h.source_time), status: h.status,
        source_name: String(h.source_name) });
    });
    return { source_time: String(r.source_time), source_name: String(r.source_name), status: status,
      quote: String(r.quote == null ? '' : r.quote), history: hist };
  }
  function ingest(text) {
    try { var root = typeof text === 'string' ? JSON.parse(text) : text;
      W.remoteReport = normalize(root && root.rhb_report);
      W.background = normalizeBackground(root && root.rhb_background);
      W.events = normalizeEvents(root && root.rhb_events);
      W.generatedAt = root && root.generated_at || null;
      W.lastMaterialAt = W.generatedAt;
    } catch (_) { W.remoteReport = null; W.background = null; W.events = []; }
    sync(); return W.remoteReport;
  }
  function refresh() {
    return fetch('snapshot_v2.json', { cache: 'no-store' }).then(function (r) {
      if (!r.ok) throw new Error('snapshot_v2 ' + r.status);
      return r.json();
    }).then(function (root) {
      W.remoteReport = normalize(root && root.rhb_report);
      W.background = normalizeBackground(root && root.rhb_background);
      W.events = normalizeEvents(root && root.rhb_events);
      W.generatedAt = root && root.generated_at || null;
      W.lastMaterialAt = W.generatedAt;
      W.error = null; sync(); return W.remoteReport;
    }).catch(function (err) {
      W.error = String(err && err.message || err); sync(); throw err;
    });
  }
  function setFixture(report) {
    if (report && typeof report === 'object' && (report.rhb_report !== undefined || report.rhb_background !== undefined)) {
      W.fixture = normalize(report.rhb_report);
      W.fixtureBackground = normalizeBackground(report.rhb_background);
      W.fixtureEvents = normalizeEvents(report.rhb_events);
    } else {
      W.fixture = normalize(report);
    }
    sync(); return W.fixture;
  }
  function current() { return isDemo() ? W.fixture : W.remoteReport; }
  function currentBackground() { return isDemo() ? (W.fixtureBackground || null) : W.background; }
  function currentEvents() { return isDemo() ? (W.fixtureEvents || []) : W.events; }
  function ttsText(report) {
    var r = normalize(report); if (!r) return null;
    var text = 'РХБ обстановка: ' + r.status;
    return r.status === 'не нормальная' ? 'Внимание! ' + text : text;
  }
  function ensureUi() {
    var box = byId('tz5Chips'); if (!box) return false;
    if (!RHB_CHIP_VISIBLE_WHEN_EMPTY && !current()) {
      var old = byId('rhbChip'); if (old) old.remove();
      var oldS = byId('rhbScreen'); if (oldS) oldS.remove(); W._open = false; return false;
    }
    if (!byId('rhbChip')) {
      var b = document.createElement('button'); b.type = 'button'; b.className = 'tz5-chip'; b.id = 'rhbChip';
      b.textContent = 'РХБ ОБСТАНОВКА'; b.setAttribute('aria-label', 'РХБ ОБСТАНОВКА');
      b.addEventListener('click', function (ev) { ev.preventDefault(); ev.stopPropagation(); toggle(); });
      box.appendChild(b);
    }
    if (!byId('rhbScreen')) {
      var sec = document.createElement('section'); sec.id = 'rhbScreen';
      sec.className = 'tz5-screen rhb-screen hidden'; sec.setAttribute('aria-label', 'РХБ ОБСТАНОВКА');
      sec.innerHTML = '<div class="tz5-inner"><header class="tz5-head"><button type="button" class="tz5-back" id="rhbBack">← Назад</button><h2>РХБ ОБСТАНОВКА</h2><div class="tz5-head-actions"><button type="button" class="tz5-action tz5-refresh" id="rhbRefresh" aria-label="Обновить РХБ" title="Обновить РХБ">↻</button><button type="button" class="tz5-action" id="rhbExport">ВЫГРУЗИТЬ СТАТИСТИКУ</button></div></header><div id="rhbBody"></div></div>';
      document.body.appendChild(sec);
      byId('rhbBack').addEventListener('click', close);
      var rb = byId('rhbRefresh');
      if (rb) rb.addEventListener('click', function () {
        if (rb.disabled) return;
        rb.disabled = true; rb.classList.add('spin');
        refresh().catch(function () {}).finally(function () { rb.disabled = false; rb.classList.remove('spin'); });
      });
      var eb = byId('rhbExport');
      if (eb) eb.addEventListener('click', function () {
        var text = exportText();
        var stamp = new Date().toISOString().slice(0, 10).replace(/-/g, '');
        if (window.downloadTextFile) window.downloadTextFile('karta-opasnosti_rhb_' + stamp + '.txt', text);
      });
    }
    return true;
  }
  function render() {
    var body = byId('rhbBody'); if (!body) return;
    var r = current(), bg = currentBackground(), events = currentEvents();
    var code = region(); W.regionCode = code;
    var d = data(), regionTitle = d && d.centers && d.centers[code] ? d.centers[code].n : code;
    var cities = citiesFor(code), cityId = selectedCityId(code, cities), city = cities.find(function (c) { return c.id === cityId; }) || cities[0];
    W.selectedCityId = cityId || null;
    W.hasData = !!r || !!bg || events.length > 0; W.report = r; W.background = bg; W.events = events;
    if (!r && !bg && !events.length) {
      body.innerHTML = '<div class="tz5-card"><div class="tz5-warn">нет данных по сводке за период</div></div>'; return;
    }
    var out = '<div class="tz5-section">ОБЩАЯ ОБСТАНОВКА · ' + esc(regionTitle) + '</div><div class="tz5-card rhb-general">';
    if (bg) {
      var st = bg.stats;
      out += '<div class="tz5-mini">РАДИАЦИОННЫЙ ФОН</div>';
      out += '<div class="tz5-main">Фон по постам Росгидромета по состоянию на ' + esc(bg.measured_at) + '</div>';
      out += '<div class="tz5-sub">Постов: ' + esc(st.count) + '; МЭД ' + esc(st.min_mkr) + '–' + esc(st.max_mkr) + ' мкР/ч; медиана ' + esc(st.median_mkr) + '; выше ' + esc(bg.normal_limit_mkr) + ' мкР/ч: ' + esc(st.above_norm) + '</div>';
      out += '<div class="tz5-muted">Ориентир нормы: 0,30 мкЗв/ч (~' + esc(bg.normal_limit_mkr) + ' мкР/ч) — справочно; слой 1, ' + esc(bg.source) + '.</div>';
    } else {
      out += '<div class="tz5-mini">РАДИАЦИОННЫЙ ФОН</div><div class="tz5-warn">нет данных по радиационному фону</div>';
    }
    out += '<div class="rhb-sep"></div><div class="tz5-mini">РХБ-СОБЫТИЯ</div>';
    if (r) {
      out += '<div class="tz5-main">' + esc(r.status) + '</div>';
      out += '<div class="tz5-sub">Источник: ' + esc(r.source_name) + ' · время сводки: ' + esc(r.source_time) + '</div>';
      if (r.quote) out += '<blockquote class="rhb-quote">' + esc(r.quote) + '</blockquote>';
      if (r.history.length) {
        var hist = r.history.slice().sort(function (a, b) { return rhbTimeMs(b.source_time) - rhbTimeMs(a.source_time); });
        out += '<div class="rhb-history">';
        hist.forEach(function (h) { out += '<div class="rhb-hist"><b>' + esc(h.slice) + '</b> · ' + esc(h.source_time) + ' · ' + esc(h.status) + ' · ' + esc(h.source_name) + '</div>'; });
        out += '</div>';
      }
    } else {
      var lastMaterial = W.lastMaterialAt ? fmtDate(W.lastMaterialAt) : '—';
      out += '<div class="tz5-warn">изменений не зафиксировано по состоянию на ' + esc(lastMaterial) + '</div>';
    }
    if (events.length) {
      out += '<div class="rhb-events">';
      events.forEach(function (e) { out += '<div class="rhb-hist"><b>' + esc(e.danger_type) + '</b> · ' + esc(e.place || e.region_code || '—') + ' · ' + esc(e.status || '—') + (e.quote ? '<br><span class="tz5-muted">' + esc(e.quote) + '</span>' : '') + '</div>'; });
      out += '</div>';
    }
    out += '</div>';

    out += '<div class="tz5-section">ВЫБРАННЫЙ ГОРОД</div>';
    if (!cities.length) {
      out += '<div class="tz5-card"><div class="tz5-warn">города региона не найдены</div></div>';
    } else {
      out += '<div class="tz5-card rhb-city-current">';
      if (city) {
        out += '<div class="weather-current-title">' + esc(city.n) + '</div>';
        if (!bg) {
          out += '<div class="tz5-warn">нет данных о постах Росгидромета</div>';
        } else {
          var all = cityPosts(city), near = all.filter(function (x) { return x.d <= W.radiusKm; }), nearest = all[0];
          if (!near.length && nearest) {
            out += '<div class="tz5-warn">посты наблюдения в радиусе ' + W.radiusKm + ' км отсутствуют; ближайший пост: ' + esc(nearest.p.name) + ', ' + fmtKm(nearest.d) + '</div>';
          } else if (near.length) {
            out += '<div class="tz5-sub">Постов в радиусе ' + W.radiusKm + ' км: ' + near.length + '</div>';
            near.slice(0, 6).forEach(function (x) {
              out += '<div class="rhb-post"><b>' + esc(x.p.name) + '</b> · ' + esc(x.p.value_mkr_h) + ' мкР/ч (' + esc(x.p.value_usv_h) + ' мкЗв/ч) · ' + fmtKm(x.d) + ' · замер ' + esc((x.p.date + ' ' + x.p.time).trim() || x.p.measured_at) + '</div>';
            });
          }
          if (nearest && near.length) out += '<div class="tz5-muted">Ближайший пост: ' + esc(nearest.p.name) + ', ' + fmtKm(nearest.d) + '</div>';
        }
      }
      out += '</div><div class="weather-city-list rhb-city-list">';
      cities.forEach(function (x) {
        var active = city && x.id === city.id, nearR = bg ? cityPosts(x).filter(function (q) { return q.d <= W.radiusKm; }) : [], nearestX = bg ? cityPosts(x)[0] : null;
        var line = !bg ? 'нет данных по постам' : (nearR.length ? ('постов в радиусе ' + W.radiusKm + ' км: ' + nearR.length + (nearestX ? ' · ближайший ' + fmtKm(nearestX.d) : '')) : (nearestX ? 'в радиусе ' + W.radiusKm + ' км постов нет · ближайший ' + fmtKm(nearestX.d) : 'постов нет'));
        out += '<button type="button" class="weather-city' + (active ? ' selected' : '') + '" data-rhb-city="' + esc(x.id) + '"><b>' + esc(x.n) + '</b><span>' + esc(line) + '</span></button>';
      });
      out += '</div>';
    }
    body.innerHTML = out;
  }
  function maybeSpeak() {
    if (!RHB_TTS_ENABLED || !W.hasData) return; // подготовлено, но до боевых данных не включаем
    var r = W.report; if (!r || r.status === W.lastStatus) return;
    W.lastStatus = r.status;
    try { if (window.speechSynthesis && window.SpeechSynthesisUtterance) window.speechSynthesis.speak(new SpeechSynthesisUtterance(ttsText(r))); } catch (_) {}
  }
  function sync() {
    if (!ensureUi()) return;
    var r = current(), bg = currentBackground(), events = currentEvents();
    W.hasData = !!r || !!bg || events.length > 0; W.report = r; W.background = bg; W.events = events;
    var chip = byId('rhbChip'); if (chip) chip.textContent = 'РХБ ОБСТАНОВКА'; // свёрнуто — только название
    if (W._open) { render(); maybeSpeak(); }
  }
  function open() {
    sync(); if (!byId('rhbChip')) return; W._open = true;
    var s = byId('rhbScreen'); if (s) s.classList.remove('hidden');
    try { window.__weather && window.__weather.close && window.__weather.close(); } catch (_) {}
    try { window.__tz5 && window.__tz5.close && window.__tz5.close(); } catch (_) {}
    render(); maybeSpeak();
  }
  function close() { W._open = false; var s = byId('rhbScreen'); if (s) s.classList.add('hidden'); }
  function toggle() { if (W._open) close(); else open(); }
  function exportText() {
    var r = current(), bg = currentBackground(), events = currentEvents(), lines = ['РХБ ОБСТАНОВКА'];
    if (!r && !bg && !events.length) {
      lines.push('данных: 0'); lines.push('нет данных по сводке за период'); lines.push('ИСТОЧНИК: —');
      return lines.join('\n');
    }
    lines.push('ОБЩАЯ ОБСТАНОВКА · ' + (W.regionCode || '—'));
    if (bg) {
      lines.push('РАДИАЦИОННЫЙ ФОН: фон по постам Росгидромета по состоянию на ' + bg.measured_at);
      lines.push('постов: ' + bg.stats.count + '; МЭД ' + bg.stats.min_mkr + '–' + bg.stats.max_mkr + ' мкР/ч; медиана ' + bg.stats.median_mkr + '; выше ' + bg.normal_limit_mkr + ' мкР/ч: ' + bg.stats.above_norm);
    } else { lines.push('РАДИАЦИОННЫЙ ФОН: нет данных'); }
    lines.push('РХБ-СОБЫТИЯ: ' + (r ? r.status : 'изменений не зафиксировано по состоянию на ' + (W.lastMaterialAt ? fmtDate(W.lastMaterialAt) : '—')));
    if (r) {
      lines.push('срезов в истории: ' + r.history.length);
      lines.push('время сводки: ' + r.source_time);
      lines.push('ИСТОЧНИК: ' + r.source_name);
      if (r.quote) lines.push('ЦИТАТА: ' + r.quote);
    }
    if (events.length) {
      lines.push('химических/РХБ событий: ' + events.length);
      events.forEach(function (e) { lines.push('- ' + (e.place || e.region_code || '—') + ': ' + (e.quote || e.danger_type)); });
    }
    var code = W.regionCode || region(), cities = citiesFor(code), id = W.selectedCityId || selectedCityId(code, cities), city = cities.find(function (c) { return c.id === id; }) || cities[0];
    if (city) {
      lines.push('ВЫБРАННЫЙ ГОРОД: ' + city.n);
      if (bg) {
        var all = cityPosts(city), near = all.filter(function (x) { return x.d <= W.radiusKm; }), nearest = all[0];
        if (!near.length && nearest) lines.push('посты наблюдения в радиусе ' + W.radiusKm + ' км отсутствуют; ближайший пост: ' + nearest.p.name + ', ' + fmtKm(nearest.d));
        else near.slice(0, 12).forEach(function (x) { lines.push('- ' + x.p.name + ': ' + x.p.value_mkr_h + ' мкР/ч, ' + fmtKm(x.d) + ', замер ' + ((x.p.date + ' ' + x.p.time).trim() || x.p.measured_at)); });
      }
    }
    return lines.join('\n');
  }
  W.ingest = ingest; W.setFixture = setFixture; W.ttsText = ttsText; W.open = open; W.close = close; W.toggle = toggle; W.sync = sync;
  W.refresh = refresh; W.exportText = exportText;
  W.isOpen = function () { return !!W._open; }; W.reportOf = current;
  function init() {
    ensureUi();
    document.addEventListener('click', function (ev) {
      var t = ev.target;
      var cityBtn = t && t.closest && t.closest('[data-rhb-city]');
      if (cityBtn) { pickCity(W.regionCode || region(), cityBtn.getAttribute('data-rhb-city')); return; }
      if (t && t.closest && t.closest('#weatherChip,#tz5ThreatsChip,#tz5StrikesChip')) close();
    });
    document.addEventListener('keydown', function (ev) { if (ev.key === 'Escape' && W._open) close(); });
    setInterval(sync, 500);
    refresh().catch(function () {});
    sync();
  }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', init); else init();
})();
