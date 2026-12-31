/* v02.12: чип РХБ ОБСТАНОВКА. Боевой результат — только из snapshot.rhb_report;
   пустой отчёт показывает ровно одну строку «нет данных по сводке за период». */
(function () {
  'use strict';
  var RHB_CHIP_VISIBLE_WHEN_EMPTY = true;
  var RHB_TTS_ENABLED = false; // до боевых данных голос не включаем
  var W = { version: '02.12', visibleWhenEmpty: RHB_CHIP_VISIBLE_WHEN_EMPTY, ttsEnabled: RHB_TTS_ENABLED,
    _open: false, hasData: false, report: null, remoteReport: null, fixture: null, lastStatus: null };
  window.__rhb = W;
  function byId(id) { return document.getElementById(id); }
  function esc(v) { return String(v == null ? '' : v).replace(/[&<>"']/g, function (c) { return ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c]; }); }
  function settings() { try { return window.__panelDebug && window.__panelDebug.settings || null; } catch (_) { return null; } }
  function isDemo() { var s = settings(); return !!(s && s.source_mode === 'DEMO'); }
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
      W.remoteReport = normalize(root && root.rhb_report); } catch (_) { W.remoteReport = null; }
    sync(); return W.remoteReport;
  }
  function refresh() {
    return fetch('snapshot_v2.json', { cache: 'no-store' }).then(function (r) {
      if (!r.ok) throw new Error('snapshot_v2 ' + r.status);
      return r.json();
    }).then(function (root) {
      W.remoteReport = normalize(root && root.rhb_report);
      W.error = null; sync(); return W.remoteReport;
    }).catch(function (err) {
      W.error = String(err && err.message || err); sync(); throw err;
    });
  }
  function setFixture(report) { W.fixture = normalize(report); sync(); return W.fixture; }
  function current() { return isDemo() ? W.fixture : W.remoteReport; }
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
    var r = current(); W.hasData = !!r; W.report = r;
    if (!r) { body.innerHTML = '<div class="tz5-card"><div class="tz5-warn">нет данных по сводке за период</div></div>'; return; }
    var out = '<div class="tz5-card rhb-current"><div class="tz5-section">СОСТОЯНИЕ</div><div class="tz5-main">' + esc(r.status) + '</div>';
    out += '<div class="tz5-sub">Источник: ' + esc(r.source_name) + ' · время сводки: ' + esc(r.source_time) + '</div>';
    if (r.quote) out += '<blockquote class="rhb-quote">' + esc(r.quote) + '</blockquote>';
    out += '</div>';
    if (r.history.length) {
      var hist = r.history.slice().sort(function (a, b) { return rhbTimeMs(b.source_time) - rhbTimeMs(a.source_time); });
      out += '<div class="tz5-section">ИСТОРИЯ ПЕРЕХОДОВ</div><div class="tz5-card">';
      hist.forEach(function (h) { out += '<div class="rhb-hist"><b>' + esc(h.slice) + '</b> · ' + esc(h.source_time) + ' · ' + esc(h.status) + ' · ' + esc(h.source_name) + '</div>'; });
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
    var r = current(); W.hasData = !!r; W.report = r;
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
    var r = current(), lines = ['РХБ ОБСТАНОВКА'];
    if (!r) {
      lines.push('данных: 0'); lines.push('нет данных по сводке за период'); lines.push('ИСТОЧНИК: —');
      return lines.join('\n');
    }
    lines.push('статус: ' + r.status);
    lines.push('срезов в истории: ' + r.history.length);
    lines.push('время сводки: ' + r.source_time);
    lines.push('ИСТОЧНИК: ' + r.source_name);
    if (r.quote) lines.push('ЦИТАТА: ' + r.quote);
    return lines.join('\n');
  }
  W.ingest = ingest; W.setFixture = setFixture; W.ttsText = ttsText; W.open = open; W.close = close; W.toggle = toggle; W.sync = sync;
  W.refresh = refresh; W.exportText = exportText;
  W.isOpen = function () { return !!W._open; }; W.reportOf = current;
  function init() {
    ensureUi();
    document.addEventListener('click', function (ev) {
      var t = ev.target;
      if (t && t.closest && t.closest('#weatherChip,#tz5ThreatsChip,#tz5StrikesChip')) close();
    });
    document.addEventListener('keydown', function (ev) { if (ev.key === 'Escape' && W._open) close(); });
    setInterval(sync, 500);
    refresh().catch(function () {});
    sync();
  }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', init); else init();
})();
