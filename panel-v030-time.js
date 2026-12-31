(function () {
  'use strict';
  var core = window.__timeCore;
  var STORAGE_KEY = 'karta_panel_v02_time_zone';
  var T = { version: '01.00', _open: false, current: null, timer: null, chipTimer: null };
  window.__time = T;
  function byId(id) { return document.getElementById(id); }
  function settings() { try { return window.__panelDebug && window.__panelDebug.settings || null; } catch (_) { return null; } }
  function isDemo() { var s = settings(); return !!(s && s.source_mode === 'DEMO'); }
  function defaultZone() {
    var z = core.defaultZone;
    return { id: z.id, label: z.label, offsetMinutes: z.offsetMinutes };
  }
  function loadZone() {
    try {
      var raw = JSON.parse(localStorage.getItem(STORAGE_KEY) || 'null');
      if (raw && Number.isFinite(Number(raw.offsetMinutes))) {
        var off = Math.max(-720, Math.min(840, Math.round(Number(raw.offsetMinutes) / 60) * 60));
        if (raw.id === 'manual') return { id: 'manual', label: core.formatOffset(off), offsetMinutes: off };
        var found = core.zones.filter(function (z) { return z.id === raw.id; })[0];
        if (found) return { id: found.id, label: found.label, offsetMinutes: found.offsetMinutes };
      }
    } catch (_) {}
    return defaultZone();
  }
  function saveZone(zone) {
    try { localStorage.setItem(STORAGE_KEY, JSON.stringify(zone)); } catch (_) {}
  }
  function setText(id, text) { var e = byId(id); if (e) e.textContent = text; }
  function chipLine(now, offsetMinutes, label) {
    try {
      if (window.__v035TimeChipLine) return window.__v035TimeChipLine(now, offsetMinutes, label);
    } catch (_) {}
    return core.lineAt(now, offsetMinutes, label);
  }
  function renderChip(z, now) {
    setText('timeChipMsk', chipLine(now, core.moscow.offsetMinutes, core.moscow.label));
    setText('timeChipLocal', chipLine(now, z.offsetMinutes, z.label));
  }
  function renderScreen(z, now) {
    var msk = core.partsAt(now, core.moscow.offsetMinutes);
    var local = core.partsAt(now, z.offsetMinutes);
    setText('timeMskDateAbove', msk.date); setText('timeMskDate', msk.date); setText('timeMskClock', msk.time);
    setText('timeLocalDateAbove', local.date); setText('timeLocalDate', local.date); setText('timeLocalClock', local.time);
    setText('timeLocalLabel', z.label);
  }
  function update() {
    var z = T.current || loadZone(); var now = Date.now();
    renderChip(z, now); renderScreen(z, now);
  }
  function updateChip() {
    renderChip(T.current || loadZone(), Date.now());
  }
  function updateScreen() {
    renderScreen(T.current || loadZone(), Date.now());
  }
  function syncSelects() {
    var z = T.current || loadZone();
    var zs = byId('timeZoneSelect'), os = byId('timeOffsetSelect');
    if (zs) zs.value = z.id === 'manual' ? 'manual' : 'zone:' + z.id;
    if (os) { os.value = String(z.offsetMinutes); os.disabled = z.id !== 'manual'; }
  }
  function setZone(zone) {
    T.current = { id: zone.id, label: zone.id === 'manual' ? core.formatOffset(zone.offsetMinutes) : zone.label, offsetMinutes: zone.offsetMinutes };
    saveZone(T.current); syncSelects(); update();
  }
  function mainVisible() {
    if (document.hidden) return false;
    var chip = byId('timeChip');
    if (!chip) return false;
    var rect = chip.getBoundingClientRect();
    if (!rect || rect.width <= 0 || rect.height <= 0) return false;
    var screens = document.querySelectorAll('.tz5-screen');
    for (var i = 0; i < screens.length; i++) {
      if (!screens[i].classList.contains('hidden')) return false;
    }
    return true;
  }
  function tickChip() { if (mainVisible()) updateChip(); }
  function fillSelects() {
    var zs = byId('timeZoneSelect'), os = byId('timeOffsetSelect');
    if (zs) {
      zs.innerHTML = core.zones.map(function (z) {
        return '<option value="zone:' + z.id + '">' + z.name + ' · ' + z.label + ' · ' + core.formatOffset(z.offsetMinutes) + '</option>';
      }).join('') + '<option value="manual">Вручную · сдвиг UTC</option>';
    }
    if (os) {
      var opts = [];
      for (var m = -720; m <= 840; m += 60) opts.push('<option value="' + m + '">' + core.formatOffset(m) + '</option>');
      os.innerHTML = opts.join('');
    }
  }
  function ensureUi() {
    var box = byId('tz5Chips'); if (!box) return false;
    if (!byId('timeChip')) {
      var b = document.createElement('button'); b.type = 'button'; b.className = 'tz5-chip'; b.id = 'timeChip';
      b.classList.add('time-chip'); b.setAttribute('aria-label', 'ВРЕМЯ');
      b.innerHTML = '<span class="time-chip-line" id="timeChipMsk"></span><span class="time-chip-line" id="timeChipLocal"></span>';
      b.addEventListener('click', function (ev) { ev.preventDefault(); ev.stopPropagation(); toggle(); });
      box.appendChild(b);
    }
    if (!byId('timeScreen')) {
      var sec = document.createElement('section'); sec.id = 'timeScreen';
      sec.className = 'tz5-screen time-screen hidden'; sec.setAttribute('aria-label', 'ВРЕМЯ');
      sec.innerHTML = '<div class="tz5-inner"><header class="tz5-head"><button type="button" class="tz5-back" id="timeBack">← Назад</button><h2>ВРЕМЯ</h2></header><div id="timeBody"><div class="time-card">' +
        '<div class="time-line"><span class="time-date-above" id="timeMskDateAbove"></span><span class="time-date-inline" id="timeMskDate"></span><span class="time-clock" id="timeMskClock"></span><span class="time-label">МСК</span></div>' +
        '<div class="time-astro-label">АСТРОНОМИЧЕСКОЕ</div>' +
        '<button type="button" class="time-line time-line-button" id="timeLocalLine" aria-label="Настроить пояс"><span class="time-date-above" id="timeLocalDateAbove"></span><span class="time-date-inline" id="timeLocalDate"></span><span class="time-clock" id="timeLocalClock"></span><span class="time-label" id="timeLocalLabel"></span></button>' +
        '<div id="timeOpsRoot"></div>' +
        '<div class="time-zone-picker" id="timeZonePicker" hidden><div class="tz5-section">ПОЯС</div>' +
        '<label class="time-select-label">Город / пояс <select id="timeZoneSelect"></select></label>' +
        '<label class="time-select-label">Сдвиг вручную <select id="timeOffsetSelect"></select></label>' +
        '<button type="button" class="btn" id="timeZoneDone">Готово</button></div>' +
        '</div></div></div>';
      document.body.appendChild(sec);
      fillSelects();
      byId('timeBack').addEventListener('click', close);
      byId('timeLocalLine').addEventListener('click', function () { var p = byId('timeZonePicker'); if (p) p.hidden = !p.hidden; });
      byId('timeZoneDone').addEventListener('click', function () { var p = byId('timeZonePicker'); if (p) p.hidden = true; });
      byId('timeZoneSelect').addEventListener('change', function (ev) {
        var v = ev.target.value;
        if (v === 'manual') {
          var z = T.current || loadZone();
          setZone({ id: 'manual', offsetMinutes: z.offsetMinutes });
        } else {
          var id = v.replace(/^zone:/, '');
          var found = core.zones.filter(function (z) { return z.id === id; })[0];
          if (found) setZone({ id: found.id, label: found.label, offsetMinutes: found.offsetMinutes });
        }
      });
      byId('timeOffsetSelect').addEventListener('change', function (ev) {
        var off = Number(ev.target.value);
        if (Number.isFinite(off)) setZone({ id: 'manual', offsetMinutes: off });
      });
    }
    return true;
  }
  function closeOthers() {
    try { window.__tz5 && window.__tz5.close && window.__tz5.close(); } catch (_) {}
    try { window.__rhb && window.__rhb.close && window.__rhb.close(); } catch (_) {}
    try { window.__weather && window.__weather.close && window.__weather.close(); } catch (_) {}
  }
  function open() {
    if (!ensureUi()) return;
    closeOthers();
    T.current = T.current || loadZone();
    T._open = true;
    var s = byId('timeScreen'); if (s) s.classList.remove('hidden');
    syncSelects(); update();
    if (T.timer) clearInterval(T.timer);
    T.timer = setInterval(updateScreen, 1000);
  }
  function close() {
    T._open = false;
    if (T.timer) { clearInterval(T.timer); T.timer = null; }
    var s = byId('timeScreen'); if (s) s.classList.add('hidden');
    updateChip();
  }
  function toggle() { if (T._open) close(); else open(); }
  T.open = open; T.close = close; T.toggle = toggle; T.update = update; T.setZone = setZone;
  T.isOpen = function () { return !!T._open; };
  T.getZone = function () { return T.current || loadZone(); }; T.zones = core.zones;
  function init() {
    ensureUi();
    T.current = loadZone();
    update();
    if (!T.chipTimer) T.chipTimer = setInterval(tickChip, 1000);
    document.addEventListener('click', function (ev) {
      var t = ev.target;
      if (t && t.closest && t.closest('#tz5ThreatsChip,#tz5StrikesChip,#weatherChip,#rhbChip')) close();
    });
    document.addEventListener('keydown', function (ev) { if (ev.key === 'Escape' && T._open) close(); });
  }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', init); else init();
})();
