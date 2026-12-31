/* v02.14 W6/W7: раскладка чипов. Телефон = короткая сторона < 600 CSS px.
   Планшет/широкий — верхний ряд (как было). Телефон landscape — колонка у
   правого края под строкой «ОНЛАЙН» + шестерёнка. Телефон portrait — чипы
   изъяты из документа (не в дереве) и возвращаются при повороте. */
(function () {
  'use strict';
  var PHONE_SHORT_SIDE = 600;
  var chips = document.getElementById('tz5Chips');
  var homeParent = chips && chips.parentNode;
  var homeNext = chips && chips.nextSibling;
  var fitting = false;
  function byId(id) { return document.getElementById(id); }
  function mode() {
    var w = window.innerWidth, h = window.innerHeight;
    if (Math.min(w, h) < PHONE_SHORT_SIDE) return w > h ? 'column' : 'hidden';
    return 'row';
  }
  function attachChips() {
    if (!chips || !homeParent) return;
    if (chips.parentNode !== homeParent) homeParent.insertBefore(chips, homeNext && homeNext.parentNode === homeParent ? homeNext : null);
  }
  function detachChips() {
    if (chips && chips.parentNode) chips.parentNode.removeChild(chips);
  }
  function isColumn() { return document.body.classList.contains('v035-layout-column'); }
  function fitOneTitle(el) {
    el.style.fontSize = '';
    var size = 10.0;
    el.style.fontSize = size + 'px';
    while (el.scrollWidth > el.clientWidth + 0.5 && size > 5.8) {
      size = Math.round((size - 0.25) * 100) / 100;
      el.style.fontSize = size + 'px';
    }
    return size;
  }
  function fitChips() {
    if (!chips || fitting || !isColumn()) return;
    fitting = true;
    try {
      var all = chips.querySelectorAll('.tz5-chip');
      for (var i = 0; i < all.length; i++) {
        var el = all[i];
        if (el.id === 'timeChip') continue;
        el.style.whiteSpace = 'nowrap';
        fitOneTitle(el);
      }
      var tc = byId('timeChip');
      if (tc) {
        tc.style.fontSize = '';
        var size = 10.0;
        tc.style.fontSize = size + 'px';
        var lines = tc.querySelectorAll('.time-chip-line');
        function overflow() {
          for (var j = 0; j < lines.length; j++) if (lines[j].scrollWidth > lines[j].clientWidth + 0.5) return true;
          return false;
        }
        while (overflow() && size > 6.0) {
          size = Math.round((size - 0.25) * 100) / 100;
          tc.style.fontSize = size + 'px';
        }
      }
    } finally { fitting = false; }
  }
  function updateMetrics() {
    if (!chips) return;
    var m = mode();
    if (m !== 'column') { chips.style.width = ''; chips.style.top = ''; chips.style.right = ''; chips.style.maxHeight = ''; return; }
    var topRow = document.querySelector('.top-right');
    if (!topRow) return;
    var rr = topRow.getBoundingClientRect();
    if (rr.width <= 0 || rr.height <= 0) return;
    var top = Math.round(rr.bottom + 8);
    var feed = byId('feedPanel');
    var feedTop = feed ? feed.getBoundingClientRect().top : window.innerHeight;
    // Никогда не залезаем на нижнюю ленту: если места мало, колонка
    // прокручивается внутри себя, а не перекрывает ленту.
    var maxH = Math.max(24, Math.floor(feedTop - top - 8));
    chips.style.width = Math.round(rr.width) + 'px';
    chips.style.top = top + 'px';
    chips.style.right = Math.max(6, Math.round(window.innerWidth - rr.right)) + 'px';
    chips.style.maxHeight = maxH + 'px';
    fitChips();
    try { if (window.__time && window.__time.update) window.__time.update(); } catch (_) {}
  }
  window.__v035TimeChipLine = function (now, offsetMinutes, label) {
    var core = window.__timeCore;
    if (!core) return '';
    if (!isColumn()) return core.lineAt(now, offsetMinutes, label);
    var p = core.partsAt(now, offsetMinutes);
    // W7-2: шаг 1 — без секунд; шаг 2 — без метки; шаг 3 — точки в дате.
    return p.date.replace(/-/g, '.') + ' ' + p.time.slice(0, 5);
  };
  function apply() {
    var m = mode();
    var body = document.body;
    body.classList.toggle('v035-layout-column', m === 'column');
    body.classList.toggle('v035-layout-hidden', m === 'hidden');
    if (chips && m !== 'column') {
      var chipsAll = chips.querySelectorAll('.tz5-chip');
      for (var k = 0; k < chipsAll.length; k++) {
        chipsAll[k].style.fontSize = '';
        chipsAll[k].style.whiteSpace = '';
      }
    }
    if (m === 'hidden') detachChips();
    else attachChips();
    if (m === 'column') {
      var topRow = document.querySelector('.top-right');
      if (topRow) {
        var kids = topRow.children;
        for (var i = 0; i < kids.length; i++) kids[i].classList.toggle('v035-source-chip', !!kids[i].querySelector && !!kids[i].querySelector('#sourceChip'));
      }
    }
    requestAnimationFrame(updateMetrics);
    setTimeout(updateMetrics, 60);
    setTimeout(function () { try { if (window.__time && window.__time.update) window.__time.update(); } catch (_) {} }, 0);
  }
  window.__v035Layout = {
    get mode() { return mode(); },
    get shortSideThreshold() { return PHONE_SHORT_SIDE; },
    refresh: apply,
    metrics: updateMetrics,
    get chipWidth() { return chips ? chips.style.width : ''; },
  };
  window.addEventListener('resize', apply);
  window.addEventListener('orientationchange', function () { setTimeout(apply, 120); });
  document.addEventListener('fullscreenchange', apply);
  if (window.ResizeObserver) {
    var topRow = document.querySelector('.top-right');
    if (topRow) new ResizeObserver(function () { updateMetrics(); }).observe(topRow);
    var feed = byId('feedPanel');
    if (feed) new ResizeObserver(function () { updateMetrics(); }).observe(feed);
  }
  if (window.MutationObserver && chips) new MutationObserver(function () { updateMetrics(); }).observe(chips, { childList: true });
  function init() { apply(); setInterval(function () { if (mode() === 'column') updateMetrics(); }, 2000); }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', init); else setTimeout(init, 0);
})();
