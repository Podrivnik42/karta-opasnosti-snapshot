(function (root) {
  'use strict';
  var ZONES = [
    { id: 'Asia/Kaliningrad', name: 'Калининград', label: 'КЛД', offsetMinutes: 120 },
    { id: 'Europe/Moscow', name: 'Москва', label: 'МСК', offsetMinutes: 180 },
    { id: 'Europe/Samara', name: 'Самара', label: 'САМ', offsetMinutes: 240 },
    { id: 'Asia/Yekaterinburg', name: 'Екатеринбург', label: 'ЕКБ', offsetMinutes: 300 },
    { id: 'Asia/Omsk', name: 'Омск', label: 'ОМСК', offsetMinutes: 360 },
    { id: 'Asia/Novosibirsk', name: 'Новосибирск', label: 'НСК', offsetMinutes: 420 },
    { id: 'Asia/Krasnoyarsk', name: 'Красноярск', label: 'КРСК', offsetMinutes: 420 },
    { id: 'Asia/Irkutsk', name: 'Иркутск', label: 'ИРК', offsetMinutes: 480 },
    { id: 'Asia/Yakutsk', name: 'Якутск', label: 'ЯК', offsetMinutes: 540 },
    { id: 'Asia/Vladivostok', name: 'Владивосток', label: 'ВЛД', offsetMinutes: 600 },
    { id: 'Asia/Magadan', name: 'Магадан', label: 'МАГ', offsetMinutes: 660 },
    { id: 'Asia/Sakhalin', name: 'Сахалин', label: 'САХ', offsetMinutes: 660 },
    { id: 'Asia/Kamchatka', name: 'Камчатка', label: 'ПКТ', offsetMinutes: 720 },
    { id: 'Asia/Anadyr', name: 'Анадырь', label: 'АНД', offsetMinutes: 720 }
  ];
  function pad2(n) { return String(n).padStart(2, '0'); }
  function partsAt(epochMs, offsetMinutes) {
    var d = new Date(Number(epochMs) + Number(offsetMinutes) * 60000);
    if (isNaN(d.getTime())) return { date: '—', time: '—' };
    return {
      date: d.getUTCFullYear() + '-' + pad2(d.getUTCMonth() + 1) + '-' + pad2(d.getUTCDate()),
      time: pad2(d.getUTCHours()) + ':' + pad2(d.getUTCMinutes()) + ':' + pad2(d.getUTCSeconds())
    };
  }
  function lineAt(epochMs, offsetMinutes, label) {
    var p = partsAt(epochMs, offsetMinutes);
    return p.date + ' ' + p.time + ' ' + label;
  }
  function formatOffset(offsetMinutes) {
    var n = Number(offsetMinutes) || 0;
    var sign = n < 0 ? '-' : '+';
    var abs = Math.abs(n);
    var h = Math.floor(abs / 60), m = abs % 60;
    return 'UTC' + sign + h + (m ? ':' + pad2(m) : '');
  }
  var moscow = { id: 'Europe/Moscow', name: 'Москва', label: 'МСК', offsetMinutes: 180 };
  var defaultZone = ZONES.filter(function (z) { return z.id === 'Asia/Novosibirsk'; })[0] || ZONES[0];
  var api = { zones: ZONES, moscow: moscow, defaultZone: defaultZone, partsAt: partsAt, lineAt: lineAt, formatOffset: formatOffset };
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  root.__timeCore = api;
})(typeof window !== 'undefined' ? window : globalThis);
