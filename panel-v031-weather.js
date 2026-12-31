(function () {
  'use strict';
  var W = { version: '02.11', fetches: 0, failures: 0, region: null, open: false, offline: false, lastManualAt: 0 };
  window.__weather = W;
  var REFRESH_MS = 30 * 60 * 1000, MANUAL_MS = 2 * 60 * 1000, DEFAULT_REGION = 'RU-NVS', MAX_CITIES = 15;
  var inFlight = null;
  var WMO = { 0: 'Ясно', 1: 'Малооблачно', 2: 'Облачно', 3: 'Пасмурно', 45: 'Туман', 48: 'Туман с изморозью', 51: 'Лёгкая морось', 53: 'Морось', 55: 'Сильная морось', 56: 'Ледяная морось', 57: 'Сильная ледяная морось', 61: 'Дождь', 63: 'Сильный дождь', 65: 'Очень сильный дождь', 66: 'Ледяной дождь', 67: 'Сильный ледяной дождь', 71: 'Снег', 73: 'Снег', 75: 'Сильный снег', 77: 'Снежные зёрна', 80: 'Ливень', 81: 'Сильный ливень', 82: 'Очень сильный ливень', 85: 'Снегопад', 86: 'Сильный снегопад', 95: 'Гроза', 96: 'Гроза с градом', 99: 'Сильная гроза с градом' };
  var DIRS = ['С', 'СВ', 'В', 'ЮВ', 'Ю', 'ЮЗ', 'З', 'СЗ'];
  function byId(id) { return document.getElementById(id); }
  function esc(v) { return String(v == null ? '' : v).replace(/[&<>"']/g, function (c) { return ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c]; }); }
  function data() { return window.__v025 && window.__v025.data ? window.__v025.data : null; }
  function validRegion(code) { var d = data(); return !!(d && code && d.centers && d.centers[code]); }
  function region() {
    var s = window.__v025 && window.__v025.state;
    if (s && validRegion(s.selectedRegion)) return s.selectedRegion;
    try { if (typeof settings !== 'undefined' && validRegion(settings.my_region_code)) return settings.my_region_code; } catch (_) {}
    return DEFAULT_REGION;
  }
  function storage(key, value) {
    try {
      if (value === undefined) return localStorage.getItem(key);
      localStorage.setItem(key, value); return value;
    } catch (_) { return null; }
  }
  function citiesFor(code) {
    var d = data(); if (!d) return [];
    var all = (d.cities || []).filter(function (c) { return c.rc === code && !c.minor && c.lat != null && c.lon != null; });
    all.sort(function (a, b) { return (Number(b.p) || 0) - (Number(a.p) || 0); });
    var top = all.slice(0, MAX_CITIES);
    var center = d.centers && d.centers[code] ? d.centers[code].n : null;
    if (center && !top.some(function (c) { return c.n === center; })) {
      var c0 = all.find(function (c) { return c.n === center; });
      if (c0) { if (top.length >= MAX_CITIES) top.pop(); top.unshift(c0); }
    }
    return top;
  }
  function cacheKey(code) { return 'weather-cache:' + code; }
  function loadCache(code) {
    try { var c = JSON.parse(storage(cacheKey(code)) || 'null'); return c && Array.isArray(c.cities) && c.fetched_at ? c : null; } catch (_) { return null; }
  }
  function saveCache(code, c) { storage(cacheKey(code), JSON.stringify(c)); }
  function selectedId(code, cities) {
    var id = storage('weather-city:' + code);
    if (id && cities.some(function (c) { return c.id === id; })) return id;
    var d = data(), center = d && d.centers && d.centers[code] ? d.centers[code].n : null;
    var c0 = cities.find(function (c) { return c.n === center; }) || cities[0];
    return c0 ? c0.id : null;
  }
  function pick(code, id) {
    if (!id) return;
    storage('weather-city:' + code, id);
    sync(false);
  }
  function wcode(code) { return WMO[Number(code)] || 'Погодные данные'; }
  function hhmm(iso) { var m = /T(\d{2}:\d{2})/.exec(String(iso || '')); return m ? m[1] : '—'; }
  function localHHMM(iso, tz) {
    try { return new Intl.DateTimeFormat('ru-RU', { timeZone: tz || 'Asia/Novosibirsk', hour: '2-digit', minute: '2-digit', hour12: false }).format(new Date(iso)); } catch (_) { return String(iso || '').slice(11, 16) || '—'; }
  }
  function windDir(deg) { var n = Number(deg); return DIRS[Math.round(((isFinite(n) ? n : 0) % 360) / 45) % 8]; }
  function fmtTemp(v) { return Math.round(Number(v)) + '°'; }
  function fmtWind(v) { var n = Number(v); return (Math.round(n * 10) / 10).toString().replace('.', ',') + ' м/с'; }
  function fmtPrecip(v) { var n = Number(v); return (n > 0 && n < 0.1 ? n.toFixed(2) : (Math.round(n * 10) / 10).toFixed(1)).replace('.', ',') + ' мм/ч'; }
  function cityWeather(cache, city) {
    if (!cache) return null;
    var c = cache.cities.find(function (x) { return x.id === city.id; });
    return c || null;
  }
  function chipText(city, wx, cache) {
    if (!city || !wx || !wx.current) return 'МЕТЕОДАННЫЕ · ' + (W.offline ? 'Данные погоды недоступны' : 'загрузка…');
    var c = wx.current, d = wx.daily || {};
    var s = city.n + ' · 🌡 ' + fmtTemp(c.temperature_2m) + ' (ощущ. ' + fmtTemp(c.apparent_temperature) + ') · ветер ' + fmtWind(c.wind_speed_10m) + ' ' + windDir(c.wind_direction_10m) + ' · влажн. ' + Math.round(Number(c.relative_humidity_2m)) + '%';
    if (Number(c.precipitation) > 0) s += ' · ' + wcode(c.weather_code) + ' · Осадки: ' + fmtPrecip(c.precipitation);
    s += ' · 🌅 ' + hhmm((d.sunrise || [])[0]) + ' 🌇 ' + hhmm((d.sunset || [])[0]);
    if (W.offline) s += ' · данные от ' + localHHMM(cache.fetched_at, cache.timezone);
    return s;
  }
  function cityLine(city, wx) {
    var c = wx && wx.current; if (!c) return '—';
    var s = wcode(c.weather_code) + ' · ' + fmtTemp(c.temperature_2m) + ' (ощущ. ' + fmtTemp(c.apparent_temperature) + ') · ветер ' + fmtWind(c.wind_speed_10m) + ' ' + windDir(c.wind_direction_10m) + ' · влажн. ' + Math.round(Number(c.relative_humidity_2m)) + '%';
    if (Number(c.precipitation) > 0) s += ' · Осадки: ' + fmtPrecip(c.precipitation);
    return s;
  }
  async function fetchBatch(code, cities, force) {
    var now = Date.now(), cache = loadCache(code);
    if (cache && !force && now - Date.parse(cache.fetched_at) < REFRESH_MS) { W.offline = false; return cache; }
    if (inFlight) return inFlight;
    var lat = cities.map(function (c) { return c.lat; }).join(',');
    var lon = cities.map(function (c) { return c.lon; }).join(',');
    var url = 'https://api.open-meteo.com/v1/forecast?latitude=' + lat + '&longitude=' + lon + '&current=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,wind_direction_10m,precipitation,weather_code&wind_speed_unit=ms&daily=sunrise,sunset&forecast_days=1&timezone=auto';
    W.fetches += 1;
    inFlight = fetch(url).then(function (r) { if (!r.ok) throw new Error('HTTP ' + r.status); return r.json(); }).then(function (raw) {
      var arr = Array.isArray(raw) ? raw : [raw];
      if (arr.length !== cities.length) throw new Error('Неполный пакет погоды');
      var fresh = { fetched_at: new Date().toISOString(), timezone: arr[0].timezone || 'Asia/Novosibirsk', cities: arr.map(function (w, i) { return { id: cities[i].id, name: cities[i].n, lat: cities[i].lat, lon: cities[i].lon, elevation: w.elevation, timezone: w.timezone, current: w.current, daily: w.daily }; }) };
      saveCache(code, fresh); W.offline = false; W.error = null; return fresh;
    }).catch(function (err) {
      W.failures += 1; W.error = String(err && err.message || err); W.offline = true;
      var old = loadCache(code); return old || null;
    }).finally(function () { inFlight = null; });
    return inFlight;
  }
  function ensureButton() {
    var box = byId('tz5Chips');
    if (!box) return false;
    if (!byId('weatherChip')) {
      var b = document.createElement('button');
      b.type = 'button'; b.className = 'tz5-chip'; b.id = 'weatherChip'; b.setAttribute('aria-label', 'Метео');
      b.textContent = 'МЕТЕОДАННЫЕ';
      b.addEventListener('click', function (ev) { ev.preventDefault(); ev.stopPropagation(); toggle(); });
      box.appendChild(b);
    }
    if (!byId('weatherScreen')) {
      var sec = document.createElement('section');
      sec.id = 'weatherScreen'; sec.className = 'tz5-screen weather-screen hidden'; sec.setAttribute('aria-label', 'Метео');
      sec.innerHTML = '<div class="tz5-inner"><header class="tz5-head"><button type="button" class="tz5-back" id="weatherBack">← Назад</button><h2>МЕТЕОДАННЫЕ</h2><div class="tz5-head-actions"><button type="button" class="tz5-action tz5-refresh" id="weatherRefresh" aria-label="Обновить погоду" title="Обновить погоду">↻</button><button type="button" class="tz5-action" id="weatherExport">ВЫГРУЗИТЬ СТАТИСТИКУ</button></div></header><div id="weatherBody"></div></div>';
      document.body.appendChild(sec);
      byId('weatherBack').addEventListener('click', close);
      var rb = byId('weatherRefresh');
      if (rb) rb.addEventListener('click', function () {
        if (rb.disabled) return;
        rb.disabled = true; rb.classList.add('spin');
        manualRefresh().catch(function () {}).finally(function () { rb.disabled = false; rb.classList.remove('spin'); });
      });
      var eb = byId('weatherExport');
      if (eb) eb.addEventListener('click', function () {
        var text = exportText();
        var stamp = new Date().toISOString().slice(0, 10).replace(/-/g, '');
        if (window.downloadTextFile) window.downloadTextFile('karta-opasnosti_weather_' + stamp + '.txt', text);
      });
      byId('weatherBody').addEventListener('click', function (ev) {
        var row = ev.target.closest && ev.target.closest('[data-weather-city]');
        if (row) { pick(W.region, row.getAttribute('data-weather-city')); return; }
        var ref = ev.target.closest && ev.target.closest('[data-weather-refresh]');
        if (ref) manualRefresh();
      });
    }
    return true;
  }
  function renderPanel(code, cities, cache) {
    var body = byId('weatherBody'); if (!body) return;
    var id = selectedId(code, cities), city = cities.find(function (c) { return c.id === id; }) || cities[0];
    var wx = cityWeather(cache, city);
    var d = data(), center = d.centers[code] ? d.centers[code].n : code;
    var out = '<p class="tz5-note">Погода по населённому пункту. Регион: ' + esc(center) + ' (' + esc(code) + ').</p>';
    out += '<div class="tz5-section">ВЫБРАННЫЙ ГОРОД</div>';
    if (!city || !wx || !wx.current) {
      out += '<div class="tz5-card"><div class="tz5-warn">Данные погоды недоступны</div><div class="tz5-source muted">Источник: Open-Meteo</div></div>';
    } else {
      var c = wx.current, daily = wx.daily || {};
      out += '<div class="tz5-card weather-current"><div class="weather-current-title">' + esc(city.n) + '</div>';
      out += '<div class="tz5-main">' + esc(wcode(c.weather_code)) + ' · 🌡 ' + esc(fmtTemp(c.temperature_2m)) + ' (ощущ. ' + esc(fmtTemp(c.apparent_temperature)) + ')</div>';
      out += '<div class="tz5-sub">Ветер: ' + esc(fmtWind(c.wind_speed_10m)) + ', ' + esc(windDir(c.wind_direction_10m)) + ' (' + esc(Math.round(Number(c.wind_direction_10m) || 0)) + '°)</div>';
      out += '<div class="tz5-sub">Влажность: ' + esc(Math.round(Number(c.relative_humidity_2m))) + '%</div>';
      if (Number(c.precipitation) > 0) out += '<div class="tz5-sub weather-precip">Осадки: ' + esc(fmtPrecip(c.precipitation)) + '</div>';
      out += '<div class="tz5-sub">🌅 Восход: ' + esc(hhmm((daily.sunrise || [])[0])) + ' · 🌇 Закат: ' + esc(hhmm((daily.sunset || [])[0])) + ' · таймзона ' + esc(wx.timezone || cache.timezone || '') + '</div>';
      out += '<div class="tz5-source">' + (W.offline ? 'данные от ' : 'Обновлено: ') + esc(localHHMM(cache.fetched_at, cache.timezone)) + '</div>';
      out += '<div class="tz5-source muted">Источник: Open-Meteo · высота ' + esc(wx.elevation != null ? Math.round(Number(wx.elevation)) + ' м' : '—') + '</div></div>';
    }
    out += '<div class="tz5-section weather-list-head"><span>ГОРОДА РЕГИОНА · ' + cities.length + '</span></div>';
    out += '<div class="weather-city-list">';
    cities.forEach(function (x) {
      var q = cityWeather(cache, x), active = city && x.id === city.id;
      out += '<button type="button" class="weather-city' + (active ? ' selected' : '') + '" data-weather-city="' + esc(x.id) + '"><b>' + esc(x.n) + '</b><span>' + esc(cityLine(x, q)) + '</span></button>';
    });
    out += '</div>';
    if (W.offline) out += '<p class="tz5-warn">Сеть недоступна. ' + (cache ? 'Показаны данные из кэша: данные от ' + esc(localHHMM(cache.fetched_at, cache.timezone)) + '.' : 'Сохранённого кэша нет — данные погоды недоступны.') + '</p>';
    body.innerHTML = out;
  }
  function sync(fetchIfNeeded) {
    if (!ensureButton()) return;
    var code = region(); W.region = code;
    var cities = citiesFor(code), cache = loadCache(code), id = selectedId(code, cities), city = cities.find(function (c) { return c.id === id; }) || cities[0];
    var chip = byId('weatherChip');
    if (chip) chip.textContent = 'МЕТЕОДАННЫЕ';
    if (W._open) renderPanel(code, cities, cache);
    if (fetchIfNeeded !== false) {
      var stale = !cache || Date.now() - Date.parse(cache.fetched_at) >= REFRESH_MS;
      if (stale && !inFlight) {
        fetchBatch(code, cities, false).then(function (fresh) {
          if (W.region === code) {
            if (byId('weatherChip')) byId('weatherChip').textContent = 'МЕТЕОДАННЫЕ';
            if (W._open) renderPanel(code, cities, fresh);
          }
        });
      }
    }
  }
  function open() {
    ensureButton(); W._open = true; W.offline = false;
    var s = byId('weatherScreen'); if (s) s.classList.remove('hidden');
    if (window.__tz5) try { window.__tz5.close(); } catch (_) {}
    if (window.__time) try { window.__time.close(); } catch (_) {}
    sync(true);
  }
  function close() { W._open = false; var s = byId('weatherScreen'); if (s) s.classList.add('hidden'); }
  function toggle() { if (W._open) close(); else open(); }
  function manualRefresh() {
    var now = Date.now(); if (now - W.lastManualAt < MANUAL_MS) return Promise.resolve(null);
    W.lastManualAt = now; var code = W.region || region(); var cities = citiesFor(code);
    W.refreshing = true; sync(false);
    return fetchBatch(code, cities, true).then(function (fresh) { W.refreshing = false; sync(false); return fresh; }).catch(function (err) { W.refreshing = false; sync(false); throw err; });
  }
  function exportText() {
    var code = W.region || region();
    var cities = citiesFor(code), cache = loadCache(code);
    var id = selectedId(code, cities), city = cities.find(function (c) { return c.id === id; }) || cities[0];
    var wx = cityWeather(cache, city);
    var d = data(), center = d && d.centers && d.centers[code] ? d.centers[code].n : code;
    var lines = ['МЕТЕОДАННЫЕ', 'Регион: ' + center + ' (' + code + ')', 'СЧЁТЧИКИ:'];
    lines.push('- городов в запросе: ' + cities.length);
    if (!city || !wx || !wx.current) {
      lines.push('- данные: 0');
      lines.push('Данные погоды недоступны');
      lines.push('ИСТОЧНИК: Open-Meteo');
      return lines.join('\n');
    }
    var c = wx.current;
    lines.push('- выбранный город: ' + city.n);
    lines.push('- температура: ' + fmtTemp(c.temperature_2m) + ' (ощущается ' + fmtTemp(c.apparent_temperature) + ')');
    lines.push('- влажность: ' + Math.round(Number(c.relative_humidity_2m)) + '%');
    lines.push('- ветер: ' + fmtWind(c.wind_speed_10m) + ', ' + windDir(c.wind_direction_10m));
    lines.push('- осадки: ' + fmtPrecip(c.precipitation));
    lines.push('- явление: ' + wcode(c.weather_code));
    lines.push('ИСТОЧНИК: Open-Meteo');
    lines.push('Время запроса: ' + (cache && cache.fetched_at ? cache.fetched_at : '—'));
    return lines.join('\n');
  }
  W.regionOf = region; W.citiesFor = citiesFor; W.loadCache = loadCache; W.open = open; W.close = close; W.toggle = toggle; W.sync = sync; W.refresh = manualRefresh; W.isOpen = function () { return !!W._open; };
  W.exportText = exportText;
  W.chipText = chipText; W.wmo = wcode; W.windDir = windDir;
  function init() {
    if (!ensureButton()) return;
    window.__weather = W;
    document.addEventListener('click', function (ev) {
      var t = ev.target;
      if (t && t.closest && t.closest('#tz5ThreatsChip,#tz5StrikesChip,#rhbChip')) close();
      setTimeout(function () { if (byId('weatherChip')) sync(true); }, 80);
    });
    document.addEventListener('keydown', function (ev) { if (ev.key === 'Escape' && W._open) close(); });
    sync(true);
    setInterval(function () { if ((W.region || region()) !== region()) sync(true); }, 900);
  }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', init); else init();
})();
