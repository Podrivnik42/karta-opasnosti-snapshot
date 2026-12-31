/* v02.13 W1/W3: мультивыбор регионов для фильтра ленты + полноэкранное время. */
(function () {
  'use strict';
  function byId(id) { return document.getElementById(id); }
  function esc(v) { return String(v == null ? '' : v).replace(/[&<>"']/g, function (c) { return ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c]; }); }
  function hasRegion(code) { return typeof code === 'string' && (CATALOG_BY.has(code) || LOGICAL.has(code)); }
  function regionName(code) { return (CATALOG_BY.get(code) || {}).n || (typeof NAMES !== 'undefined' && NAMES.get(code)) || code; }
  function regionOptions() { return CATALOG.concat(FEED_ONLY); }
  function selectedRegions() {
    const raw = Array.isArray(settings.filter_regions) ? settings.filter_regions : [];
    return Array.from(new Set(raw.filter(hasRegion)));
  }
  function regionCounts() {
    const out = {};
    for (const e of history) if (e && e.regionCode) out[e.regionCode] = (out[e.regionCode] || 0) + 1;
    return out;
  }
  function saveRegions(next) {
    settings.filter_regions = Array.from(new Set(next.filter(hasRegion)));
    if (settings.filter_regions.length) feedFilter = { kind: 'regions', code: null };
    else if (feedFilter.kind === 'regions') feedFilter = { kind: 'all', code: null };
    saveSettings();
    renderRegionMulti();
    renderFeed();
    renderMapState();
  }
  function buildRegionMulti() {
    const list = byId('regionMultiList');
    if (!list || list.dataset.built === '1') return;
    list.innerHTML = regionOptions().map(function (r) {
      return '<label class="v034-region-row"><input type="checkbox" data-region-code="' + esc(r.c) + '"><span><b>' + esc(r.n) + '</b> · ' + esc(r.c) + ' · записей: <em data-region-count="' + esc(r.c) + '">0</em></span></label>';
    }).join('');
    list.dataset.built = '1';
    list.addEventListener('change', function (ev) {
      const cb = ev.target && ev.target.closest ? ev.target.closest('input[data-region-code]') : null;
      if (!cb) return;
      const set = new Set(selectedRegions());
      if (cb.checked) set.add(cb.dataset.regionCode); else set.delete(cb.dataset.regionCode);
      saveRegions(Array.from(set));
    });
  }
  function renderRegionMulti() {
    buildRegionMulti();
    const list = byId('regionMultiList');
    const codes = selectedRegions();
    const set = new Set(codes);
    const counts = regionCounts();
    if (list) {
      list.querySelectorAll('input[data-region-code]').forEach(function (cb) { cb.checked = set.has(cb.dataset.regionCode); });
      list.querySelectorAll('[data-region-count]').forEach(function (el) { el.textContent = String(counts[el.dataset.regionCount] || 0); });
    }
    const count = byId('regionMultiCount');
    if (count) count.textContent = String(codes.length);
    if (codes.length && feedFilter.kind === 'all') feedFilter = { kind: 'regions', code: null };
  }
  function updateFilterUi() {
    const codes = selectedRegions();
    const set = new Set(codes);
    const counts = regionCounts();
    const btn = byId('filterRegions');
    if (btn) {
      btn.hidden = !codes.length;
      btn.classList.toggle('active', feedFilter.kind === 'regions');
      btn.textContent = 'Регионы · ' + codes.length;
    }
    renderRegionMulti();
    if (feedFilter.kind === 'regions') {
      const badge = byId('filterBadge');
      if (badge) badge.innerHTML = codes.map(function (code) {
        const name = regionName(code);
        return '<span class="filter-chip active v034-region-chip">' + esc(name) + ' · ' + (counts[code] || 0) + ' <button type="button" class="v034-region-x" data-remove-region="' + esc(code) + '" aria-label="Убрать регион">×</button></span>';
      }).join(' ');
    }
  }
  function installRegionMulti() {
    if (!Array.isArray(settings.filter_regions)) settings.filter_regions = [];
    const filterBar = document.querySelector('.feed-filter');
    if (filterBar && !byId('filterRegions')) {
      const btn = document.createElement('button');
      btn.type = 'button'; btn.className = 'filter-chip'; btn.id = 'filterRegions'; btn.hidden = true;
      btn.textContent = 'Регионы';
      const badge = byId('filterBadge');
      filterBar.insertBefore(btn, badge || null);
      btn.addEventListener('click', function () {
        const codes = selectedRegions(); if (!codes.length) return;
        feedFilter = feedFilter.kind === 'regions' ? { kind: 'all', code: null } : { kind: 'regions', code: null };
        renderFeed(); renderMapState(); updateFilterUi();
      });
    }
    const badge = byId('filterBadge');
    if (badge) badge.addEventListener('click', function (ev) {
      const x = ev.target && ev.target.closest ? ev.target.closest('[data-remove-region]') : null;
      if (!x) return;
      saveRegions(selectedRegions().filter(function (c) { return c !== x.dataset.removeRegion; }));
      updateFilterUi();
    });
    const origVisible = visibleEvents;
    visibleEvents = function () {
      let list = origVisible.apply(this, arguments);
      if (feedFilter.kind === 'regions') {
        const set = new Set(selectedRegions());
        list = list.filter(function (e) { return set.has(e.regionCode); });
        if (settings.my_region_code && set.has(settings.my_region_code)) {
          const my = settings.my_region_code;
          list.sort(function (a, b) { return Number(b.regionCode === my) - Number(a.regionCode === my); });
        }
      }
      return list;
    };
    const origRenderFeed = renderFeed;
    renderFeed = function () {
      origRenderFeed.apply(this, arguments);
      updateFilterUi();
    };
    const origMapState = renderMapState;
    renderMapState = function () {
      origMapState.apply(this, arguments);
      if (feedFilter.kind === 'regions') {
        const set = new Set(selectedRegions());
        for (const r of REGIONS) {
          const p = document.querySelector('.region[data-code="' + CSS.escape(r.c) + '"]');
          if (p) p.classList.toggle('filter-region', set.has(r.c));
        }
      }
    };
    if (selectedRegions().length) feedFilter = { kind: 'regions', code: null };
    renderRegionMulti();
    renderFeed();
    renderMapState();
  }

  // W3: полноэкранное время — МСК и астрономическое по выбранному поясу.
  let fullTimer = null;
  function isFull() {
    return !!document.fullscreenElement || (document.body && document.body.classList.contains('v034-fullscreen-forced'));
  }
  function two(n) { return String(n).padStart(2, '0'); }
  function dateDots(date) { const p = String(date || '').split('-'); return p.length === 3 ? p[2] + '.' + p[1] + '.' + p[0].slice(-2) : String(date || '—'); }
  function updateFullTime() {
    const core = window.__timeCore, T = window.__time;
    const mskEl = byId('v034FullMsk'), astroEl = byId('v034FullAstro');
    if (!mskEl || !astroEl) return;
    if (!core) { mskEl.textContent = 'Время недоступно'; astroEl.textContent = ''; return; }
    const now = Date.now();
    const zone = (T && T.getZone && T.getZone()) || core.defaultZone;
    const msk = core.partsAt(now, core.moscow.offsetMinutes);
    const local = core.partsAt(now, zone.offsetMinutes);
    mskEl.textContent = dateDots(msk.date) + ' ' + msk.time + ' МСК';
    astroEl.textContent = dateDots(local.date) + ' ' + local.time + ' ' + (zone.label || core.formatOffset(zone.offsetMinutes));
  }
  function syncFullClock() {
    const box = byId('v034FullTime');
    const show = isFull();
    document.body.classList.toggle('v034-full-on', show);
    if (box) box.hidden = !show;
    if (show) {
      const controls = document.querySelector('.top-right') || byId('settingsBtn');
      if (box && controls) {
        const rect = controls.getBoundingClientRect();
        if (rect.height > 0) box.style.top = Math.max(64, Math.ceil(rect.bottom + 8)) + 'px';
      }
      updateFullTime();
      if (!fullTimer) fullTimer = setInterval(updateFullTime, 1000);
    } else if (fullTimer) {
      clearInterval(fullTimer); fullTimer = null;
    }
  }
  function toggleFullscreen() {
    if (document.fullscreenElement) {
      document.exitFullscreen().catch(function () {});
      return;
    }
    if (document.documentElement.requestFullscreen) {
      document.documentElement.requestFullscreen().then(syncFullClock).catch(function () {
        document.body.classList.toggle('v034-fullscreen-forced');
        syncFullClock();
      });
    } else {
      document.body.classList.toggle('v034-fullscreen-forced');
      syncFullClock();
    }
  }
  function installFullscreen() {
    if (!byId('v034FullTime')) {
      document.body.insertAdjacentHTML('beforeend', '<div id="v034FullTime" class="v034-full-time" hidden><div id="v034FullMsk" class="v034-full-msk"></div><div id="v034FullAstro" class="v034-full-astro"></div></div>');
    }
    const gear = byId('settingsBtn');
    if (gear && !byId('fullscreenBtn')) {
      gear.insertAdjacentHTML('beforebegin', '<button class="icon-btn" id="fullscreenBtn" type="button" aria-label="Полный экран" title="Полный экран">⛶</button>');
    }
    const btn = byId('fullscreenBtn');
    if (btn) btn.addEventListener('click', toggleFullscreen);
    document.addEventListener('fullscreenchange', syncFullClock);
    syncFullClock();
  }
  function init() {
    installRegionMulti();
    installFullscreen();
  }
  window.__v034 = {
    get selectedRegions() { return selectedRegions(); },
    setFilterRegions: saveRegions,
    get regionCounts() { return regionCounts(); },
    toggleFullscreen: toggleFullscreen,
    showFullscreenClock: function (show) { document.body.classList.toggle('v034-fullscreen-forced', !!show); syncFullClock(); },
    isFullscreenMode: isFull,
    updateFullTime: updateFullTime,
  };
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', function () { setTimeout(init, 0); }); else setTimeout(init, 0);
})();
