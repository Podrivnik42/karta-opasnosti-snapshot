/* TIME-OPS: оперативное время только внутри раскрытого чипа ВРЕМЯ.
   Формат единый: yyyy-MM-dd HH:mm:ss. После ручной установки значение
   сохраняется между запусками и тикает от установленного; сброс — только
   кнопкой с подтверждением в стиле чипа (без системных диалогов). */
(function () {
  'use strict';
  var KEY = 'karta_panel_operational_time_v1';
  var state = { set: false, baseEpoch: 0, setAt: 0, date: '', time: '00:00:00' };
  var inputDirty = false;
  function byId(id) { return document.getElementById(id); }
  function pad2(n) { return String(n).padStart(2, '0'); }
  function todayLocal() {
    var d = new Date();
    return d.getFullYear() + '-' + pad2(d.getMonth() + 1) + '-' + pad2(d.getDate());
  }
  function epochOf(dateStr, timeStr) {
    var dm = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(dateStr || ''));
    var tm = /^(\d{2}):(\d{2}):(\d{2})$/.exec(String(timeStr || ''));
    if (!dm || !tm) return null;
    var y = Number(dm[1]), mo = Number(dm[2]), d = Number(dm[3]);
    var h = Number(tm[1]), mi = Number(tm[2]), s = Number(tm[3]);
    if (mo < 1 || mo > 12 || d < 1 || d > 31 || h > 23 || mi > 59 || s > 59) return null;
    var ms = Date.UTC(y, mo - 1, d, h, mi, s);
    var check = new Date(ms);
    if (check.getUTCFullYear() !== y || check.getUTCMonth() !== mo - 1 || check.getUTCDate() !== d ||
        check.getUTCHours() !== h || check.getUTCMinutes() !== mi || check.getUTCSeconds() !== s) return null;
    return ms;
  }
  function partsOf(epoch) {
    var d = new Date(epoch);
    return {
      date: d.getUTCFullYear() + '-' + pad2(d.getUTCMonth() + 1) + '-' + pad2(d.getUTCDate()),
      time: pad2(d.getUTCHours()) + ':' + pad2(d.getUTCMinutes()) + ':' + pad2(d.getUTCSeconds())
    };
  }
  function load() {
    try {
      var raw = JSON.parse(localStorage.getItem(KEY) || 'null');
      if (raw && raw.set === true && Number.isFinite(Number(raw.baseEpoch)) && Number.isFinite(Number(raw.setAt))) {
        state = { set: true, baseEpoch: Number(raw.baseEpoch), setAt: Number(raw.setAt), date: String(raw.date || ''), time: String(raw.time || '00:00:00') };
        return;
      }
    } catch (_) {}
    state = { set: false, baseEpoch: epochOf(todayLocal(), '00:00:00') || 0, setAt: Date.now(), date: todayLocal(), time: '00:00:00' };
  }
  function save() {
    try { localStorage.setItem(KEY, JSON.stringify(state)); } catch (_) {}
  }
  function currentParts() {
    if (!state.set) return { date: state.date, time: '00:00:00' };
    var ms = state.baseEpoch + Math.max(0, Date.now() - state.setAt);
    return partsOf(ms);
  }
  function lineText() {
    var p = currentParts();
    return p.date + ' ' + p.time;
  }
  function setError(text) {
    var e = byId('timeOpsError');
    if (!e) return;
    e.textContent = text || '';
    e.hidden = !text;
  }
  function renderInputs() {
    var d = byId('timeOpsDate'), t = byId('timeOpsTime');
    var p = currentParts();
    if (d) d.value = p.date;
    if (t) t.value = p.time;
    inputDirty = false;
  }
  function render() {
    var line = byId('timeOpsLine');
    if (line) line.textContent = lineText();
  }
  function apply(dateStr, timeStr) {
    var base = epochOf(dateStr, timeStr);
    if (base === null) { setError('Неверная дата или время. Формат: ГГГГ-ММ-ДД и ЧЧ:ММ:СС.'); return false; }
    state = { set: true, baseEpoch: base, setAt: Date.now(), date: dateStr, time: timeStr };
    save(); setError(''); renderInputs(); render(); return true;
  }
  function applyInputs() {
    var d = byId('timeOpsDate'), t = byId('timeOpsTime');
    return apply(d ? d.value.trim() : '', t ? t.value.trim() : '');
  }
  function step(part, delta) {
    var p = currentParts();
    var base = epochOf(p.date, p.time);
    if (base === null) return;
    var ms = base;
    if (part === 'day') ms += delta * 86400000;
    else if (part === 'hour') ms += delta * 3600000;
    else if (part === 'min') ms += delta * 60000;
    else if (part === 'sec') ms += delta * 1000;
    var np = partsOf(ms);
    apply(np.date, np.time);
  }
  function resetToZero() {
    var d = todayLocal();
    state = { set: true, baseEpoch: epochOf(d, '00:00:00') || 0, setAt: Date.now(), date: d, time: '00:00:00' };
    save(); setError(''); renderInputs(); render();
    var c = byId('timeOpsConfirm'); if (c) c.hidden = true;
  }
  function build() {
    var root = byId('timeOpsRoot');
    if (!root || byId('timeOps')) return !!byId('timeOps');
    root.innerHTML = '<div class="time-ops" id="timeOps">' +
      '<div class="tz5-section">ОПЕРАТИВНОЕ ВРЕМЯ</div>' +
      '<div class="time-ops-label">ОПЕРАТИВНОЕ</div>' +
      '<div class="time-ops-line" id="timeOpsLine">—</div>' +
      '<div class="time-ops-note">Только внутри чипа. Не связано с реальным временем, TTS, событиями, лентами и логами.</div>' +
      '<div class="time-ops-fields">' +
        '<label>ДАТА (ГГГГ-ММ-ДД)<input id="timeOpsDate" type="text" inputmode="numeric" autocomplete="off" spellcheck="false" maxlength="10"></label>' +
        '<label>ВРЕМЯ (ЧЧ:ММ:СС)<input id="timeOpsTime" type="text" inputmode="numeric" autocomplete="off" spellcheck="false" maxlength="8"></label>' +
      '</div>' +
      '<button type="button" class="time-ops-btn time-ops-apply" id="timeOpsApply">УСТАНОВИТЬ</button>' +
      '<div class="time-ops-steps">' +
        '<button type="button" class="time-ops-btn" data-ops-step="day:-1">−1 день</button><button type="button" class="time-ops-btn" data-ops-step="day:1">+1 день</button>' +
        '<button type="button" class="time-ops-btn" data-ops-step="hour:-1">−1 час</button><button type="button" class="time-ops-btn" data-ops-step="hour:1">+1 час</button>' +
        '<button type="button" class="time-ops-btn" data-ops-step="min:-1">−1 мин</button><button type="button" class="time-ops-btn" data-ops-step="min:1">+1 мин</button>' +
        '<button type="button" class="time-ops-btn" data-ops-step="sec:-1">−1 сек</button><button type="button" class="time-ops-btn" data-ops-step="sec:1">+1 сек</button>' +
      '</div>' +
      '<button type="button" class="time-ops-btn time-ops-reset" id="timeOpsReset">СБРОСИТЬ В 00:00:00</button>' +
      '<div class="time-ops-confirm" id="timeOpsConfirm" hidden>' +
        '<div>Сбросить оперативное время в 00:00:00 с текущей датой?</div>' +
        '<button type="button" class="time-ops-btn time-ops-reset" id="timeOpsResetYes">СБРОСИТЬ</button>' +
        '<button type="button" class="time-ops-btn" id="timeOpsResetNo">ОТМЕНА</button>' +
      '</div>' +
      '<div class="time-ops-error" id="timeOpsError" hidden></div>' +
    '</div>';
    byId('timeOpsApply').addEventListener('click', applyInputs);
    byId('timeOpsReset').addEventListener('click', function () { var c = byId('timeOpsConfirm'); if (c) c.hidden = !c.hidden; });
    byId('timeOpsResetYes').addEventListener('click', resetToZero);
    byId('timeOpsResetNo').addEventListener('click', function () { var c = byId('timeOpsConfirm'); if (c) c.hidden = true; });
    var steps = root.querySelectorAll('[data-ops-step]');
    for (var i = 0; i < steps.length; i++) {
      steps[i].addEventListener('click', function (ev) {
        var pair = String(ev.currentTarget.getAttribute('data-ops-step')).split(':');
        step(pair[0], Number(pair[1]));
      });
    }
    var d = byId('timeOpsDate'), t = byId('timeOpsTime');
    [d, t].forEach(function (el) {
      if (!el) return;
      el.addEventListener('input', function () { inputDirty = true; });
      el.addEventListener('keydown', function (ev) { if (ev.key === 'Enter') { ev.preventDefault(); applyInputs(); } });
    });
    renderInputs(); render();
    return true;
  }
  function init() {
    if (!build()) { setTimeout(init, 200); return; }
    load();
    renderInputs(); render();
    setInterval(function () {
      var s = byId('timeScreen');
      if (s && !s.classList.contains('hidden')) render();
    }, 1000);
  }
  window.__timeOps = {
    get state() { return { set: state.set, date: state.date, time: state.time, baseEpoch: state.baseEpoch, setAt: state.setAt }; },
    get line() { return lineText(); },
    setDateTime: apply,
    reset: resetToZero,
    step: step,
    storageKey: KEY,
    format: 'yyyy-MM-dd HH:mm:ss'
  };
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', function () { setTimeout(init, 0); }); else setTimeout(init, 0);
})();
