/* ИНФОРМ БЮРО — Карта опасности · service worker v02.9. API-снапшоты не кешируются. */
const CACHE="inform-byuro-v029-1";
const ASSETS=["./","./index.html","./panel-v029.css","./panel-v029-enhance.js","./panel-v029-lexicon.js","./panel-v029-data.js","./manifest.webmanifest","./icon-192.png","./icon-512.png","./icon-maskable-512.png"];
self.addEventListener("install",e=>{e.waitUntil(caches.open(CACHE).then(c=>c.addAll(ASSETS)).then(()=>self.skipWaiting()));});
self.addEventListener("activate",e=>{e.waitUntil(caches.keys().then(ks=>Promise.all(ks.filter(k=>k!==CACHE).map(k=>caches.delete(k)))).then(()=>self.clients.claim()));});
self.addEventListener("fetch",e=>{
  const req=e.request;if(req.method!=="GET")return;const u=new URL(req.url);
  if(u.origin!==location.origin)return;
  if(/(snapshot|r_signals|early_sources|latest\.json)/.test(u.pathname))return; // свежие данные — только сеть
  if(req.mode==="navigate"){
    e.respondWith(fetch(req).then(r=>{const cp=r.clone();caches.open(CACHE).then(c=>c.put("./index.html",cp));return r;}).catch(()=>caches.match("./index.html")));return;
  }
  e.respondWith(caches.match(req).then(hit=>hit||fetch(req).then(r=>{if(r.ok){const cp=r.clone();caches.open(CACHE).then(c=>c.put(req,cp));}return r;}))); 
});
