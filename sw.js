/* ИНФОРМ БЮРО — Карта опасности · service worker v02.10. API-снапшоты не кешируются. */
const CACHE="inform-byuro-v032-9";
const ASSETS=["./","./index.html","./panel-v030.css","./panel-v030-enhance.js","./panel-v030-lexicon.js","./panel-v030-tz5.js","./panel-v030-data.js","./tz5_lexicon.json","./panel-v030-time-core.js","./panel-v030-time.js","./panel-v033-time.css","./panel-v034-web-final.css","./panel-v034-web-final.js","./panel-v035-layout.css","./panel-v035-layout.js","./panel-v036-timeops.css","./panel-v036-timeops.js","./panel-v031-weather.css","./panel-v031-weather.js","./panel-v032-rhb.css","./panel-v032-rhb.js","./manifest.webmanifest","./icon-192.png","./icon-512.png","./icon-maskable-512.png"];
self.addEventListener("install",e=>{e.waitUntil(caches.open(CACHE).then(c=>c.addAll(ASSETS)).then(()=>self.skipWaiting()));});
self.addEventListener("activate",e=>{e.waitUntil(caches.keys().then(ks=>Promise.all(ks.filter(k=>k!==CACHE).map(k=>caches.delete(k)))).then(()=>self.clients.claim()));});
self.addEventListener("fetch",e=>{
  const req=e.request;if(req.method!=="GET")return;const u=new URL(req.url);
  if(u.origin!==location.origin)return;
  if(/(snapshot|r_signals|early_sources|latest\.json|tz5_reports)/.test(u.pathname))return; // свежие данные — только сеть
  if(req.mode==="navigate"){
    e.respondWith(fetch(req).then(r=>{const cp=r.clone();caches.open(CACHE).then(c=>c.put("./index.html",cp));return r;}).catch(()=>caches.match("./index.html")));return;
  }
  e.respondWith(caches.match(req).then(hit=>hit||fetch(req).then(r=>{if(r.ok){const cp=r.clone();caches.open(CACHE).then(c=>c.put(req,cp));}return r;}))); 
});
