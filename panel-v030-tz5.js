(function () {
  'use strict';
  var TZ = { version: '02.10', ready: false, fetches: 0, data: null, lex: null, activeScreen: null };
  window.__tz5 = TZ;
  var loading = null;

  function get(id) { return document.getElementById(id); }
  function esc(v) {
    return String(v == null ? '' : v).replace(/[&<>"']/g, function (c) {
      return ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c];
    });
  }
  function render(template, vars) {
    return String(template).replace(/\{(\w+)\}/g, function (_, k) {
      return vars[k] == null ? '{' + k + '}' : String(vars[k]);
    });
  }
  function fmtMsk(iso) {
    var m = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})/.exec(String(iso || ''));
    return m ? (m[3] + '.' + m[2] + '.' + m[1] + ' · ' + m[4] + ':' + m[5] + ' МСК') : String(iso || '');
  }
  function sliceLabel(s) { return TZ.lex.slice_labels[s] || s; }
  function targetLabel(t) { return TZ.lex.target_labels[t] || t; }
  function categoryLabel(c) { return TZ.lex.category_labels[c] || c; }
  function inlineZone(z) {
    return ({ '0-100': '0–100', '100-500': '100–500', '500-1000': '500–1000', '>1000': '>1000' })[z] || z || '—';
  }
  function regionDisplay(code) {
    try { if (typeof window.regionName === 'function') return window.regionName(code) || code; } catch (_) {}
    var c = window.__v025 && window.__v025.data && window.__v025.data.centers && window.__v025.data.centers[code];
    return (c && c.n) || code || '—';
  }
  function sourceCaption(src) {
    return render(TZ.lex.templates.source_line, {
      source: (src.source_name || 'Минобороны России') + ' · ' + fmtMsk(src.published_at) + ' · ' + String(src.url || '').replace(/^https:\/\//, '')
    });
  }
  function airDefense(slice, count, type) {
    return render(TZ.lex.templates.air_defense_destroyed, {
      period: sliceLabel(slice), count: count, unit: TZ.lex.units[type] || targetLabel(type)
    });
  }
  function airDefenseSuppressed(slice, count, type) {
    return render(TZ.lex.templates.air_defense_suppressed, {
      period: sliceLabel(slice), count: count, unit: TZ.lex.units[type] || targetLabel(type)
    });
  }
  function strikesDistricts(count) { return render(TZ.lex.templates.strikes_districts, { count: count }); }
  function horizonLines(h) {
    if (!h.reports_count) return [TZ.lex.templates.horizon_empty];
    var lines = [], total = 0;
    (h.destroyed || []).forEach(function (it) {
      lines.push(render(TZ.lex.templates.horizon_sum, { label: h.label, count: it.count, unit: it.unit }));
      total += Number(it.count) || 0;
    });
    if ((h.destroyed || []).length) lines.push(render(TZ.lex.templates.horizon_total, { label: h.label, count: total }));
    (h.suppressed_ew || []).forEach(function (it) {
      lines.push(render(TZ.lex.templates.horizon_suppressed, { label: h.label, count: it.count, unit: it.unit }));
    });
    return lines.length ? lines : [TZ.lex.templates.horizon_empty];
  }
  function regionalBlocks(report) {
    var centers = (window.__v025 && window.__v025.data && window.__v025.data.centers) || {};
    return (report.reconciliation || []).map(function (rec) {
      var grouped = {};
      (report.regional_counts || []).forEach(function (rc) {
        if (rc.outcome !== rec.outcome || rc.target_type !== rec.target_type) return;
        var key = rc.region_code || rc.region;
        if (!grouped[key]) grouped[key] = { code: rc.region_code, region: rc.region, count: 0 };
        grouped[key].count += Number(rc.count) || 0;
      });
      var rows = Object.keys(grouped).map(function (k) {
        var g = grouped[k], nm = g.code ? regionDisplay(g.code) : g.region;
        var zone = g.code && centers[g.code] ? centers[g.code].z : null;
        return { regionName: nm, zone: zone, count: g.count, label: render(TZ.lex.templates.region_row, { region: nm, zone: inlineZone(zone), count: g.count }) };
      }).sort(function (a, b) { return b.count - a.count; });
      return { outcome: rec.outcome, targetType: rec.target_type, label: rec.target_label, total: rec.total, regionalSum: rec.regional_sum, without: rec.without_regional_attribution, rows: rows };
    });
  }
  TZ.airDefense = airDefense;
  TZ.airDefenseSuppressed = airDefenseSuppressed;
  TZ.strikesDistricts = strikesDistricts;
  TZ.horizonLines = horizonLines;
  TZ.regionalBlocks = regionalBlocks;
  TZ.sourceCaption = sourceCaption;

  function section(text) { return '<div class="tz5-section">' + esc(text) + '</div>'; }
  function card(inner, attrs) { return '<article class="tz5-card"' + (attrs || '') + '>' + inner + '</article>'; }
  function note(text, cls) { return '<p class="tz5-' + (cls || 'note') + '">' + esc(text) + '</p>'; }

  function renderThreats(d) {
    var L = TZ.lex, out = [];
    out.push(note(L.notes.only_mo));
    out.push(note(L.notes.slices_no_sum));
    out.push(note(L.notes.ew_separate + ' ' + L.notes.feed_tts_label + '.', 'note-warn'));
    out.push(section(L.notes.section_slices));
    ['night', 'day', 'day_total'].forEach(function (slice) {
      var rows = (d.daily_defense_reports || []).filter(function (r) { return r.slice === slice; });
      var inner = '<h3 class="tz5-slice-title">' + esc(L.slice_headings[slice]) + '</h3>';
      if (!rows.length) inner += note(L.notes.no_day_total, 'note-warn');
      rows.forEach(function (r, index) {
        if (index > 0) inner += '<div class="tz5-muted">— — —</div>';
        inner += '<div class="tz5-record" data-report="' + esc(r.report_id) + '">';
        inner += '<div class="tz5-time">' + esc(fmtMsk(r.published_at)) + '</div>';
        inner += '<div class="tz5-mini">' + esc(L.notes.destroyed.toUpperCase()) + '</div>';
        if (!r.destroyed.length) inner += '<div class="tz5-main empty">' + esc(L.notes.not_specified) + '</div>';
        (r.destroyed || []).forEach(function (item) {
          inner += '<div class="tz5-main">' + esc(airDefense(r.slice, item.count, item.target_type)) + '</div>';
          inner += '<div class="tz5-sub">' + esc(targetLabel(item.target_type)) + ' — ' + esc(item.count) + '</div>';
        });
        inner += '<div class="tz5-mini">' + esc(L.notes.suppressed.toUpperCase() + ' · ОТДЕЛЬНО, НЕ СУММИРУЕТСЯ') + '</div>';
        if (!(r.suppressed_ew || []).length) inner += '<div class="tz5-warn">' + esc(L.notes.suppressed + ': ' + L.notes.not_specified) + '</div>';
        (r.suppressed_ew || []).forEach(function (item) {
          inner += '<div class="tz5-main">' + esc(airDefenseSuppressed(r.slice, item.count, item.target_type)) + '</div>';
          inner += '<div class="tz5-sub">' + esc(targetLabel(item.target_type)) + ' — ' + esc(item.count) + '</div>';
        });
        inner += '<div class="tz5-muted">' + esc(L.notes.regional_direct_only) + '</div>';
        regionalBlocks(r).forEach(function (b) {
          var heading = b.outcome === 'destroyed' ? L.notes.destroyed : L.notes.suppressed;
          inner += '<div class="tz5-sub"><b>' + esc(heading + ' · ' + b.label + ' — ' + b.total) + '</b></div>';
          b.rows.forEach(function (row) { inner += '<div class="tz5-sub">• ' + esc(row.label) + '</div>'; });
          inner += '<div class="tz5-warn">' + esc(render(L.templates.without_regional, { count: b.without })) + '</div>';
          if (b.regionalSum > 0) inner += '<div class="tz5-muted">' + esc(render(L.templates.regional_sum, { count: b.regionalSum, total: b.total })) + '</div>';
        });
        if ((r.mentioned_regions || []).length) {
          var mentions = r.mentioned_regions.map(function (m) { return m.name; }).join(', ');
          if ((r.mentioned_water_areas || []).length) mentions += '; акватории: ' + r.mentioned_water_areas.join(', ');
          inner += '<div class="tz5-muted">Перечислены без чисел: ' + esc(mentions) + '</div>';
          inner += '<div class="tz5-muted">' + esc(L.notes.regions_mentions_not_counts) + '</div>';
        }
        inner += '<div class="tz5-source">' + esc(sourceCaption(r.source)) + '</div></div>';
      });
      out.push(card(inner, ' data-slice="' + esc(slice) + '"'));
    });
    out.push(section(L.notes.section_horizons));
    out.push(note(L.notes.horizons_only_mo));
    (d.horizons || []).forEach(function (h) {
      var inner = '<div class="tz5-horizon-head"><b>' + esc(h.label.toUpperCase()) + '</b><span>· ' + esc(h.period) + '</span></div>';
      horizonLines(h).forEach(function (line) { inner += '<div class="tz5-main' + (!h.reports_count ? ' empty' : '') + '">' + esc(line) + '</div>'; });
      if (h.key !== 'day') inner += '<div class="tz5-accent">' + esc(L.notes.accumulated_from) + '</div>';
      if (h.key === 'day' && !h.reports_count) inner += '<div class="tz5-muted">' + esc(L.notes.no_day_total) + '</div>';
      inner += '<div class="tz5-source muted">' + esc(render(L.templates.source_line, { source: h.source_name + ' · ' + h.period })) + '</div>';
      out.push(card(inner, ' data-horizon="' + esc(h.key) + '"'));
    });
    out.push(section(L.notes.section_since));
    out.push(card(
      '<div class="tz5-main"><b>' + esc(L.templates.cumulative_label) + '</b></div>' +
      '<div class="tz5-warn">' + esc(L.notes.no_cumulative) + '</div>' +
      '<div class="tz5-source muted">' + esc(render(L.templates.source_line, { source: d.source_name + ' · проверенные сводки 27–28.12.2026' })) + '</div>'
    ));
    return out.join('');
  }

  function renderStrikes(d) {
    var L = TZ.lex, ctx = d.enemy_context || {}, out = [];
    out.push(note(L.notes.only_mo));
    out.push(section(L.notes.section_scale));
    var scale = '<div class="tz5-scale"><span class="tz5-sub">' + esc(L.templates.scale_label) + '</span>';
    if (ctx.scale_districts != null) {
      scale += '<b>' + esc(render(L.templates.scale_value, { count: ctx.scale_districts })) + '</b>';
    } else {
      scale += '<div class="tz5-warn">' + esc(L.notes.no_scale) + '</div>';
    }
    scale += '</div>';
    scale += '<div class="tz5-sub"><b>' + esc((d.enemy_damage_reports || []).length + ' сводки МО · ' + (d.enemy_damage_reports || []).reduce(function (n, r) { return n + (r.targets || []).length; }, 0) + ' целей в перечне') + '</b></div>';
    scale += '<div class="tz5-muted">' + esc(L.notes.targets_derived) + '</div>';
    scale += '<div class="tz5-source muted">' + esc(render(L.templates.source_line, { source: d.source_name + ' · 27–28.12.2026' })) + '</div>';
    out.push(card(scale));
    out.push(section(L.notes.section_cumulative_losses));
    out.push(card('<div class="tz5-warn">' + esc(L.notes.no_cumulative_losses) + '</div><div class="tz5-source muted">' + esc(render(L.templates.source_line, { source: d.source_name + ' · проверенные сводки 27–28.12.2026' })) + '</div>'));
    out.push(section(L.notes.section_group_losses));
    out.push(card('<div class="tz5-warn">' + esc(L.notes.no_group_losses) + '</div><div class="tz5-source muted">' + esc(render(L.templates.source_line, { source: d.source_name + ' · проверенные сводки 27–28.12.2026' })) + '</div>'));
    out.push(section(L.notes.section_liberated));
    var liberated = (ctx.liberated_settlements || []);
    var libInner = '';
    if (!liberated.length) libInner += '<div class="tz5-warn">' + esc(L.notes.no_liberated) + '</div>';
    liberated.forEach(function (item) {
      libInner += '<div class="tz5-liberated"><div class="tz5-main"><b>' + esc(item.name + ' · ' + item.region + (item.group ? ' · группировка «' + item.group + '»' : '')) + '</b></div>';
      libInner += '<div class="tz5-source">' + esc(render(L.templates.source_line, { source: item.source_name + ' · ' + fmtMsk(item.published_at) + ' · ' + String(item.source_url).replace(/^https:\/\//, '') })) + '</div></div>';
    });
    out.push(card(libInner));
    out.push(section(L.notes.section_targets));
    out.push(note(L.notes.geography_source_only));
    out.push(note(L.notes.targets_list_only, 'accent'));
    (d.enemy_damage_reports || []).forEach(function (r) {
      var inner = '<div class="tz5-mini"><b>' + esc('СВОДКА МО · ' + fmtMsk(r.published_at) + ' · ' + (r.period ? sliceLabel(r.period) : 'период не указан')) + '</b></div>';
      (r.targets || []).forEach(function (t) {
        inner += '<div class="tz5-target">';
        inner += '<div class="tz5-category">' + esc(categoryLabel(t.category).toUpperCase()) + '</div>';
        inner += '<div class="tz5-target-desc">' + esc(t.description) + '</div>';
        var geo = t.geography, parts = [];
        if (geo) {
          (geo.settlements || []).forEach(function (x) { if (x) parts.push(x); });
          (geo.regions || []).forEach(function (x) { if (x) parts.push(x); });
          (geo.ports || []).forEach(function (x) { if (x) parts.push('порт ' + x); });
          (geo.water_areas || []).forEach(function (x) { if (x) parts.push('акватория ' + x); });
          if (geo.relative_location) parts.push(geo.relative_location);
        }
        inner += '<div class="tz5-sub">География: ' + esc(parts.length ? parts.join(' · ') : L.notes.no_geo) + '</div>';
        if (geo) inner += '<div class="tz5-muted">' + esc(L.notes.coordinates_absent + ' ' + L.notes.targets_list_only) + '</div>';
        inner += '<div class="tz5-source">' + esc(render(L.templates.source_line, { source: (t.source.source_name || 'Минобороны России') + ' · ' + fmtMsk((t.time && t.time.published_at) || t.source.published_at) + ' · ' + String(t.source.url || '').replace(/^https:\/\//, '') })) + '</div>';
        inner += '</div>';
      });
      out.push(card(inner));
    });
    return out.join('');
  }
  TZ.renderThreats = renderThreats;
  TZ.renderStrikes = renderStrikes;

  function ensureLoaded() {
    if (TZ.ready) return Promise.resolve(TZ);
    if (loading) return loading;
    TZ.fetches += 1;
    loading = Promise.all([
      fetch('tz5_reports.json', { cache: 'no-store' }).then(function (r) { if (!r.ok) throw new Error('tz5_reports ' + r.status); return r.json(); }),
      fetch('tz5_lexicon.json', { cache: 'no-store' }).then(function (r) { if (!r.ok) throw new Error('tz5_lexicon ' + r.status); return r.json(); })
    ]).then(function (pair) {
      TZ.data = pair[0]; TZ.lex = pair[1];
      var t = get('tz5ThreatsBody'), s = get('tz5StrikesBody');
      if (t) t.innerHTML = renderThreats(TZ.data);
      if (s) s.innerHTML = renderStrikes(TZ.data);
      TZ.ready = true;
      return TZ;
    });
    return loading;
  }
  function close() {
    ['tz5ThreatsScreen', 'tz5StrikesScreen'].forEach(function (id) { var e = get(id); if (e) e.classList.add('hidden'); });
    TZ.activeScreen = null;
    document.body.classList.remove('tz5-open');
  }
  function open(name) {
    return ensureLoaded().then(function () {
      close();
      var id = name === 'strikes' ? 'tz5StrikesScreen' : 'tz5ThreatsScreen';
      var e = get(id); if (!e) return;
      e.classList.remove('hidden'); e.scrollTop = 0;
      TZ.activeScreen = name === 'strikes' ? 'strikes' : 'threats';
      document.body.classList.add('tz5-open');
    });
  }
  TZ.open = open; TZ.close = close;

  function init() {
    var tc = get('tz5ThreatsChip'), sc = get('tz5StrikesChip');
    if (tc) tc.addEventListener('click', function (ev) { ev.preventDefault(); ev.stopPropagation(); open('threats'); });
    if (sc) sc.addEventListener('click', function (ev) { ev.preventDefault(); ev.stopPropagation(); open('strikes'); });
    var tb = get('tz5ThreatsBack'), sb = get('tz5StrikesBack');
    if (tb) tb.addEventListener('click', close);
    if (sb) sb.addEventListener('click', close);
    document.addEventListener('keydown', function (ev) { if (ev.key === 'Escape' && TZ.activeScreen) close(); });
    ensureLoaded().catch(function (err) {
      TZ.error = String(err && err.message || err);
      try { console.error('TZ5 load failed', TZ.error); } catch (_) {}
    });
  }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', init); else init();
})();
