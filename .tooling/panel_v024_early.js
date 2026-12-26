/* v02.4: слой «Ранний сигнал» — загрузка r_signals.json, lifecycle 15 мин / 3 ч,
   связка с официальным потоком, отдельная лента/карта/счётчик/статистика/журнал R-SIGNAL.
   Слой 1 (боевой FIFO, TTS-очередь, история) поведенчески не меняется. */
(function(){
"use strict";
const KEY="karta_panel_r_settings",DATA="karta_panel_r_signals",STATS_KEY="karta_panel_r_statistics";
const POLL_MS=15000,DISPLAY_TTL_MS=15*60000,LINK_TTL_MS=3*3600000,STAT_TTL_MS=72*3600000,MAX_STAT_SIGNALS=5000,MAX_EARLY_TTS=5;
const TY={drone:"БПЛА",fpv:"ФПВ",missile:"ракетная опасность",aviation:"авиационная опасность",recon:"разведка"};
const STATUS_LABEL={active:"активен",expired_display:"скрыт с экрана (TTL 15 мин)",expired_unconfirmed:"истёк без подтверждения",confirmed_official:"подтверждён официальным снапшотом",cleared_by_source:"снят отбоем источника"};
const FALLBACK_SOURCES=[
 {id:"lpr1_Belgorod_alarm",label:"Белгородская область",enabled:true},
 {id:"BelgorodDRONE",label:"Белгородская область",enabled:true},
 {id:"operativno31",label:"Белгородская область",enabled:true},
 {id:"lpr1_Kursk_alarm",label:"Курская область",enabled:true},
 {id:"gubernator_46",label:"Курская область",enabled:true,source_type:"official"},
 {id:"lpr1_LDPR_alarm",label:"ЛНР + ДНР",enabled:true},
 {id:"lpr1_Kherson_alarm",label:"Херсонская + Запорожская",enabled:true},
 {id:"lpr1_Crimea_Alarm",label:"Крым + Севастополь",enabled:true},
 {id:"LPRalarm",label:"ЛНР",enabled:false,note:"Telegram LPRalarm; MAX-зеркало"},
 {id:"radar_lnr",label:"ЛНР",enabled:false,note:"181 Обстановка | Тревоги и опасности ЛНР"},
 {id:"crimea_radar82",label:"Крым + Севастополь",enabled:false,note:"MAX; источник указывает LPRalarm"}
];
let cfg={enabled:false,sound:true};
const $=id=>document.getElementById(id);
const D=()=>window.__panelDebug;
function lsGet(k){try{return storage.get(k)}catch(e){try{return localStorage.getItem(k)}catch(_){return null}}}
function lsSet(k,v){try{return storage.set(k,v)}catch(e){try{localStorage.setItem(k,v);return true}catch(_){return false}}}
function lsDel(k){try{return storage.remove(k)}catch(e){try{localStorage.removeItem(k);return true}catch(_){return false}}}
function ts(v){const t=typeof v==="number"?v:Date.parse(v);return Number.isFinite(t)?t:null}
function logR(level,msg,data){try{const d=D();if(d&&d.jlog)d.jlog(level,"R-SIGNAL",msg,data)}catch(e){}}
function regionName(code){try{if(typeof NAMES!=="undefined"&&NAMES.get(code))return NAMES.get(code)}catch(e){}return code||"—"}
function typeLabel(t){return TY[t]||t||"—"}
function pct(n,d){if(!d)return "0%";return (n/d*100).toFixed(1).replace(".",",")+"%"}

/* ---------- настройки слоя (отдельный ключ) ---------- */
function loadCfg(){try{const x=JSON.parse(lsGet(KEY)||"null");if(x&&typeof x==="object"){cfg.enabled=x.enabled===true;cfg.sound=x.sound!==false}}catch(e){}}
function saveCfg(){lsSet(KEY,JSON.stringify(cfg))}

/* ---------- агрегированная ранняя статистика (отдельный ключ, 72 ч) ---------- */
let rStats=[];
function loadStats(){try{const x=JSON.parse(lsGet(STATS_KEY)||"[]");const arr=Array.isArray(x)?x:(x&&Array.isArray(x.records)?x.records:[]);rStats=arr.filter(r=>r&&typeof r.id==="string"&&Number.isFinite(r.first_at)&&typeof r.status==="string").map(r=>({id:r.id,region:r.region||"",type:r.type||"",place:r.place==null?null:r.place,confidence:r.confidence||"weak",confirmations:Number(r.confirmations)||0,status:r.status,first_at:r.first_at,display_until:Number(r.display_until)||r.first_at+DISPLAY_TTL_MS,link_until:Number(r.link_until)||r.first_at+LINK_TTL_MS,received_at:Number(r.received_at)||r.first_at}))}catch(e){rStats=[]}}
function saveStats(){try{lsSet(STATS_KEY,JSON.stringify({updatedAt:Date.now(),records:rStats}))}catch(e){}}
function pruneStats(now){let changed=false;const kept=[];for(const r of rStats){if(now-r.first_at>STAT_TTL_MS){changed=true;continue}let st=r.status;if(st==="active"&&now>=r.display_until)st="expired_display";if((st==="active"||st==="expired_display")&&now>=r.link_until)st="expired_unconfirmed";if(st!==r.status){r.status=st;changed=true}kept.push(r)}if(kept.length>MAX_STAT_SIGNALS){changed=true}const cut=kept.length>MAX_STAT_SIGNALS?kept.slice(-MAX_STAT_SIGNALS):kept;if(cut.length!==rStats.length)changed=true;rStats=cut;return changed}
function statsFor(hours,now){now=Number.isFinite(now)?now:Date.now();const from=now-hours*3600000;const rows=rStats.filter(r=>r.first_at>=from&&r.first_at<=now+60000);const c=st=>rows.filter(r=>r.status===st).length;const total=rows.length,confirmed=c("confirmed_official"),expired=c("expired_unconfirmed");return{hours,total,confirmed,expiredUnconfirmed:expired,expiredDisplay:c("expired_display"),active:c("active"),cleared:c("cleared_by_source"),confident:rows.filter(r=>r.confidence==="confident").length,weak:rows.filter(r=>r.confidence!=="confident").length,shareConfirmed:total?confirmed/total:0,shareExpiredUnconfirmed:total?expired/total:0}}
function renderStats(now){
 const box=$("earlyStats");if(!box)return;now=Number.isFinite(now)?now:Date.now();const a=statsFor(24,now),b=statsFor(48,now);
 const row=(x)=>`<tr><td>${x.hours} ч</td><td>${x.total}</td><td>${x.confirmed} · ${pct(x.confirmed,x.total)}</td><td>${x.expiredUnconfirmed} · ${pct(x.expiredUnconfirmed,x.total)}</td></tr>`;
 box.innerHTML=`<div class="early-stats-title">РАННИЙ СЛОЙ · 24 / 48 Ч · КАЧЕСТВО ПУЛА</div><table class="stats-table early-stats-table"><thead><tr><td>Окно</td><td>Сигналов</td><td>Подтв. офиц.</td><td>Истекло без подтв.</td></tr></thead><tbody>${row(a)}${row(b)}</tbody></table><div class="early-stats-note">Доли — от всех сигналов окна по first_at. Ещё в наблюдении: 24 ч — ${a.active+a.expiredDisplay}; уверенных: ${a.confident}; снято отбоем источника: ${a.cleared}. Локальный агрегат хранится 72 ч отдельно от боевой статистики; счётчики — по опубликованному r_signals.json.</div>`;
}
function upsertStat(s,now){const first=ts(s.first_at)??now,display=ts(s.display_until)??first+DISPLAY_TTL_MS,link=ts(s.link_until)??first+LINK_TTL_MS;let r=rStats.find(x=>x.id===s.id);if(!r){r={id:s.id,region:s.region,type:s.type,place:s.place==null?null:s.place,confidence:s.confidence||"weak",confirmations:Number(s.confirmations)||0,status:s.status,first_at:first,display_until:display,link_until:link,received_at:now};rStats.push(r)}else{r.region=s.region||r.region;r.type=s.type||r.type;r.place=s.place==null?r.place:s.place;r.confidence=s.confidence||r.confidence;r.confirmations=s.confirmations??r.confirmations;r.status=s.status;r.display_until=display;r.link_until=link}return r}
function clearStats(){rStats=[];lsDel(STATS_KEY);renderStats()}

/* ---------- модель сигнала и lifecycle ---------- */
const STATUSES=["active","expired_display","expired_unconfirmed","confirmed_official","cleared_by_source"];
const RANK={active:0,expired_display:1,expired_unconfirmed:2,cleared_by_source:3,confirmed_official:4};
function normalizeSignal(raw){try{if(!raw||typeof raw!=="object"||raw.id==null||!raw.region||!raw.type)return null;const first=ts(raw.first_at);if(first===null)return null;const last=ts(raw.last_at)??first;const display=ts(raw.display_until)??last+DISPLAY_TTL_MS;const link=ts(raw.link_until)??first+LINK_TTL_MS;let status=STATUSES.includes(raw.status)?raw.status:null;if(!status)status=first+LINK_TTL_MS<Date.now()?"expired_unconfirmed":first+DISPLAY_TTL_MS<Date.now()?"expired_display":"active";const src=Array.isArray(raw.source_ids)?raw.source_ids.filter(x=>typeof x==="string"):[];const conf=Number.isFinite(Number(raw.confirmations))?Number(raw.confirmations):src.length;const dm=raw.delay_minutes==null?null:Number(raw.delay_minutes);return{...raw,id:String(raw.id),region:String(raw.region),type:String(raw.type),place:raw.place==null?null:raw.place,source_ids:src,confirmations:conf,confidence:raw.confidence==="confident"?"confident":"weak",first_at:new Date(first).toISOString(),last_at:new Date(last).toISOString(),display_until:new Date(display).toISOString(),link_until:new Date(link).toISOString(),status,confirmed_by:raw.confirmed_by==null?null:raw.confirmed_by,confirmed_at:raw.confirmed_at==null?null:raw.confirmed_at,delay_minutes:Number.isFinite(dm)?dm:null}}catch(e){return null}}
function mergeSignal(prev,next){
 if(!prev)return next;
 if(next.status==="confirmed_official")return next;
 if(prev.status==="confirmed_official")return{...next,status:"confirmed_official",confirmed_by:prev.confirmed_by,confirmed_at:prev.confirmed_at,delay_minutes:prev.delay_minutes};
 if((RANK[next.status]||0)<(RANK[prev.status]||0))return{...next,status:prev.status,cleared_at:prev.cleared_at??next.cleared_at,confirmed_by:prev.confirmed_by??next.confirmed_by,confirmed_at:prev.confirmed_at??next.confirmed_at,delay_minutes:prev.delay_minutes??next.delay_minutes};
 return next;
}
function applyTimeTransitions(s,now){let changed=false;const display=ts(s.display_until),link=ts(s.link_until);if(display===null||link===null)return false;if(s.status==="active"&&now>=display){s.status="expired_display";changed=true}if(s.status==="expired_display"&&now>=link){s.status="expired_unconfirmed";changed=true}return changed}
function logTransition(s,from,source){logR("INFO","status_changed",{id:s.id,region:s.region,type:s.type,place:s.place,from,to:s.status,label:STATUS_LABEL[s.status]||s.status,source,delayMinutes:s.delay_minutes??null,confirmedBy:s.confirmed_by??null})}

/* ---------- localStorage слой-2 ---------- */
let rs=[],seen=new Set(),timer=null,initialized=false,generation=0,lastSuccessAt=null,lastAttemptAt=null,lastError=null;
let sourceList=FALLBACK_SOURCES.slice(),sourceConfigAt=0;
function saveData(now){now=Number.isFinite(now)?now:Date.now();if(!cfg.enabled){lsDel(DATA);return}const keep=rs.filter(s=>(ts(s.link_until)||0)>now);lsSet(DATA,JSON.stringify({fetchedAt:now,signals:keep}))}
function loadCache(now){now=Number.isFinite(now)?now:Date.now();let raw=null;try{raw=JSON.parse(lsGet(DATA)||"null")}catch(e){}const arr=raw&&Array.isArray(raw.signals)?raw.signals:[];rs=arr.map(normalizeSignal).filter(Boolean).filter(s=>(ts(s.link_until)||0)>now);seen=new Set(rs.map(s=>s.id));for(const s of rs)upsertStat(s,now)}
function visibleEarly(now){now=Number.isFinite(now)?now:Date.now();if(!cfg.enabled||typeof settings==="undefined"||settings.source_mode!=="REMOTE")return[];return rs.filter(s=>s.status==="active"&&now<(ts(s.display_until)||0)&&now<(ts(s.link_until)||0)).sort((a,b)=>(ts(b.last_at)||0)-(ts(a.last_at)||0))}
function sourceName(id){const x=sourceList.find(s=>s.id===id);return x&&x.id?x.id:id}
function sourceLabel(s){if(s.label)return s.label;return(s.regions||[]).map(c=>regionName(c)).join(" / ")||"—"}
function normalizeSourceConfig(j){if(!j||!Array.isArray(j.sources))return null;const arr=j.sources.filter(s=>s&&typeof s.id==="string"&&s.id).map(s=>({id:s.id,label:s.label||((s.regions||[]).map(c=>regionName(c)).join(" / "))||"",enabled:s.enabled!==false,source_type:s.source_type||null,regions:Array.isArray(s.regions)?s.regions:[],note:s.note||""}));return arr.length?arr:null}
function renderSources(){$("earlySourcesList").innerHTML=sourceList.map(s=>`<div><b>${esc(s.id)}</b> · ${esc(sourceLabel(s))} · ${s.enabled?"включён":"выключен"}${s.source_type==="official"?" · официальный источник — в раннем слое не дублируется":(s.note?" · "+esc(s.note):"")}</div>`).join("")}
async function loadSourceConfig(force){if(!cfg.enabled||typeof settings==="undefined"||settings.source_mode!=="REMOTE")return false;if(!force&&Date.now()-sourceConfigAt<60000)return false;try{const url=withCacheBuster(new URL("early_sources.json",settings.remote_url).href,Date.now());const r=await fetch(url,{cache:"no-store"});if(!r.ok)throw new Error("HTTP "+r.status);const arr=normalizeSourceConfig(await r.json());if(!arr)throw new Error("нет массива sources");sourceList=arr;sourceConfigAt=Date.now();renderSources();logR("INFO","sources_config_loaded",{count:arr.length,enabled:arr.filter(s=>s.enabled).length});return true}catch(e){if(force)logR("WARN","sources_config_error",{error:String(e&&e.message||e)});return false}}

/* ---------- отдельная очередь TTS раннего слоя (боевой TTS её вытесняет) ---------- */
const earlyTts={queue:[],speaking:false,current:null,gen:0,yielded:0};
function ttsSynth(){const d=D();return d&&d.speech&&d.speech.synth?d.speech.synth:(window.speechSynthesis||null)}
function ttsUtter(){const d=D();return d&&d.speech&&d.speech.utter?d.speech.utter:(window.SpeechSynthesisUtterance||null)}
function pumpEarlyTts(){if(earlyTts.speaking||!earlyTts.queue.length)return;const d=D(),sp=d&&d.speech;if(sp&&(sp.current||(sp.pending&&sp.pending.length))){setTimeout(pumpEarlyTts,250);return}const synth=ttsSynth(),U=ttsUtter();if(!synth||!U){earlyTts.queue=[];return}const item=earlyTts.queue.shift(),gen=earlyTts.gen;earlyTts.speaking=true;earlyTts.current=item;let u;try{u=new U(item.text);u.lang="ru-RU";u.rate=.95;u.pitch=.8;if(typeof chooseVoice==="function"){const v=chooseVoice();if(v)u.voice=v}}catch(e){earlyTts.speaking=false;earlyTts.current=null;logR("ERROR","tts_error",{id:item.id,error:String(e)});return}const done=ok=>{if(gen!==earlyTts.gen)return;earlyTts.speaking=false;earlyTts.current=null;logR("INFO","sound_confident_done",{id:item.id,ok});pumpEarlyTts()};u.onend=()=>done(true);u.onerror=()=>done(false);try{synth.speak(u);logR("INFO","sound_confident",{id:item.id,text:item.text,pitch:.8,rate:.95,lang:"ru-RU"})}catch(e){earlyTts.speaking=false;earlyTts.current=null;logR("ERROR","tts_error",{id:item.id,error:String(e)})}}
function queueEarlyTts(item){earlyTts.queue.push(item);while(earlyTts.queue.length>MAX_EARLY_TTS){const drop=earlyTts.queue.shift();logR("WARN","tts_dropped",{id:drop.id})}pumpEarlyTts()}
function yieldSpeechToBattle(){const wasSpeaking=earlyTts.speaking;if(!wasSpeaking&&!earlyTts.queue.length)return false;earlyTts.gen++;earlyTts.queue=[];earlyTts.speaking=false;earlyTts.current=null;earlyTts.yielded++;if(wasSpeaking){try{const s=ttsSynth();if(s&&s.cancel)s.cancel()}catch(e){}}logR("INFO","tts_yield_to_battle",{wasSpeaking});return true}

/* ---------- звук и разблокировка Web Audio ---------- */
const sndLog=[];let lastSound=null;
function recordSound(rec){lastSound=rec;sndLog.push(rec);if(sndLog.length>200)sndLog.shift()}
async function unlockEarlyAudio(){try{const d=D();if(!d)return null;const snd=d.sound;const AC=window.AudioContext||window.webkitAudioContext;if(!AC)return null;if(!snd.ctx)snd.ctx=new AC();if(snd.ctx.state==="suspended"){try{await snd.ctx.resume()}catch(e){}}return snd.ctx}catch(e){return null}}
function earlySound(s){
 const at=Date.now();
 try{
  if(!cfg.sound){if(navigator.vibrate)try{navigator.vibrate(150)}catch(e){}const rec={id:s.id,kind:"muted",at,vibrate:150};recordSound(rec);logR("INFO","sound_muted",{id:s.id,vibrate:150});return}
  if(navigator.vibrate)try{navigator.vibrate(300)}catch(e){}
  if(s.confidence==="confident"||Number(s.confirmations)>=2){const text="Неофициальный источник: "+regionName(s.region)+", "+typeLabel(s.type);const rec={id:s.id,kind:"confident",at,text,pitch:.8,rate:.95,lang:"ru-RU",vibrate:300};recordSound(rec);queueEarlyTts({id:s.id,text});return}
  const d=D(),snd=d&&d.sound;let ctx=snd?snd.ctx:null;if(!ctx&&snd){try{const AC=window.AudioContext||window.webkitAudioContext;if(AC){ctx=new AC();snd.ctx=ctx}}catch(e){}}
  const played=!!(ctx&&ctx.state==="running"&&typeof tone==="function"&&tone(880,ctx.currentTime,.12,.06));
  const rec={id:s.id,kind:"weak",at,beepMs:120,gain:.06,frequency:880,vibrate:300,played,reason:played?null:(ctx?ctx.state:"no-audio-context")};recordSound(rec);
  logR(played?"INFO":"WARN",played?"sound_weak":"sound_blocked",{id:s.id,gain:.06,frequency:880,beepMs:120,reason:rec.reason});
 }catch(e){recordSound({id:s.id,kind:"error",at,error:String(e)});logR("ERROR","sound_error",{id:s.id,error:String(e)})}
}

/* ---------- связка с официальным потоком ---------- */
function officialInstant(e){const raw=e&&typeof e.activatedAt==="string"?e.activatedAt.trim():"";if(!raw)return null;try{const t=typeof announcedInstant==="function"?announcedInstant(raw,Date.now()):Date.parse(raw);return Number.isFinite(t)?t:null}catch(err){return null}}
function reconcileOfficial(now,silent){
 now=Number.isFinite(now)?now:Date.now();if(!cfg.enabled||typeof settings==="undefined"||settings.source_mode!=="REMOTE")return 0;
 const hist=(D()&&D().history)||[];const events=hist.filter(e=>e&&e.kind==="ALERT");let changed=0;
 for(const s of rs){
  if(s.status==="confirmed_official")continue;
  const first=ts(s.first_at),link=ts(s.link_until);if(first===null||link===null)continue;
  let hit=null,hitT=null;
  for(const e of events){if(e.regionCode!==s.region||e.dangerType!==s.type)continue;const t=officialInstant(e);if(t===null||t<first||t>link)continue;if(hit===null||t<hitT){hit=e;hitT=t}}
  if(!hit)continue;
  const from=s.status;s.status="confirmed_official";s.confirmed_at=new Date(hitT).toISOString();s.delay_minutes=Math.round((hitT-first)/6000)/10;s.confirmed_by=hit.source||hit.sourceLabel||"официальный снапшот";s.local_link=true;upsertStat(s,now);changed++;logTransition(s,from,"official_link");logR("INFO","official_link",{id:s.id,region:s.region,type:s.type,delayMinutes:s.delay_minutes,eventId:hit.id});
 }
 if(changed&&!silent){saveData(now);saveStats();renderEarly(now);renderStats(now)}
 return changed;
}
function feedBadge(e){if(!cfg.enabled||!e||e.kind!=="ALERT")return "";if(typeof settings==="undefined"||settings.source_mode!=="REMOTE")return "";const t=officialInstant(e);if(t===null)return "";let hit=null,hitFirst=Infinity;for(const s of rs){if(s.status!=="confirmed_official"||s.region!==e.regionCode||s.type!==e.dangerType)continue;const f=ts(s.first_at),l=ts(s.link_until);if(f===null||l===null||t<f||t>l)continue;if(f<hitFirst){hit=s;hitFirst=f}}if(!hit)return "";const n=Math.max(0,Math.round((t-hitFirst)/60000));return `<span class="event-early-link">подтверждено через ${n} мин после раннего сигнала</span>`}

/* ---------- ingest / tick / poll ---------- */
function ingest(list,opts){
 opts=opts||{};const now=Number.isFinite(opts.now)?opts.now:Date.now();const initial=!!opts.initial;
 const prevById=new Map(rs.map(s=>[s.id,s]));const byId=new Map();let invalid=0;
 for(const raw of Array.isArray(list)?list:[]){const s=normalizeSignal(raw);if(!s){invalid++;continue}const prev=byId.get(s.id)||prevById.get(s.id);byId.set(s.id,prev?mergeSignal(prev,s):s)}
 const merged=[...byId.values()],newOnes=[];let changed=false;
 for(const s of merged){const prev=prevById.get(s.id);if(!prev){newOnes.push(s);if(!initial){changed=true;logR("INFO","new_signal",{id:s.id,region:s.region,type:s.type,place:s.place,confidence:s.confidence,confirmations:s.confirmations,status:s.status,sources:s.source_ids})}}else if(prev.confidence!==s.confidence){changed=true;logR("INFO","confidence_change",{id:s.id,from:prev.confidence,to:s.confidence,confirmations:s.confirmations})}upsertStat(s,now)}
 for(const s of merged)applyTimeTransitions(s,now);
 for(const s of merged){const prev=prevById.get(s.id);if(prev&&prev.status!==s.status){changed=true;logTransition(s,prev.status,"poll")}upsertStat(s,now)}
 rs=merged.filter(s=>(ts(s.link_until)||0)>now);
 for(const s of merged)seen.add(s.id);
 const statsChanged=pruneStats(now);saveStats();saveData(now);
 const linked=reconcileOfficial(now,true);if(linked){saveData(now);saveStats()}
 if(!initial)for(const s of newOnes)if(s.status==="active")earlySound(s);
 renderEarly(now);renderStats(now);
 if(initial||changed||linked||invalid)logR("INFO","poll_ok",{received:merged.length,invalid,live:rs.length,active:rs.filter(s=>s.status==="active").length,new:newOnes.length,initial,linked});
 return{received:merged.length,invalid,live:rs.length,active:rs.filter(s=>s.status==="active").length,new:newOnes.length,linked}
}
function tick(now){now=Number.isFinite(now)?now:Date.now();let changed=false;
 for(const s of rs){const before=s.status;if(applyTimeTransitions(s,now)){logTransition(s,before,"clock");upsertStat(s,now);changed=true}}
 const beforeLen=rs.length;rs=rs.filter(s=>(ts(s.link_until)||0)>now);if(rs.length!==beforeLen)changed=true;
 const pc=pruneStats(now);if(changed||pc){saveData(now);saveStats();renderEarly(now);renderStats(now)}return changed||pc;
}
async function pollOnce(gen){if(gen===undefined)gen=generation;if(!cfg.enabled||typeof settings==="undefined"||settings.source_mode!=="REMOTE")return{skipped:true};lastAttemptAt=Date.now();try{const url=withCacheBuster(new URL("r_signals.json",settings.remote_url).href,Date.now());const r=await fetch(url,{cache:"no-store"});if(gen!==generation)return{stale:true};if(!r.ok)throw new Error("HTTP "+r.status);const j=await r.json();if(gen!==generation)return{stale:true};if(!j||!Array.isArray(j.r_signals))throw new Error("в ответе нет массива r_signals");const initial=!initialized;const out=ingest(j.r_signals,{initial,now:Date.now()});initialized=true;lastSuccessAt=Date.now();lastError=null;renderEarly();renderStats();return Object.assign({ok:true,initial},out)}catch(e){if(gen!==generation)return{stale:true};lastError=String(e&&e.message||e);logR("WARN","poll_error",{error:lastError});renderEarly();return{ok:false,error:lastError}}}
function stopPolling(){generation++;if(timer){clearTimeout(timer);timer=null}}
function startPolling(){stopPolling();const gen=generation;if(!cfg.enabled||typeof settings==="undefined"||settings.source_mode!=="REMOTE")return;const loop=async()=>{if(gen!==generation)return;await pollOnce(gen);if(gen!==generation)return;timer=setTimeout(loop,POLL_MS)};loop()}

/* ---------- отрисовка ---------- */
window.__earlyPlaces=window.__earlyPlaces||Object.fromEntries(CITIES.map(c=>[c.n,c]));
if(typeof renderOverlay==="function"){const origEarlyRenderOverlay=renderOverlay;renderOverlay=function(){origEarlyRenderOverlay();drawMap()}}
function earlyRowHtml(s){const last=ts(s.last_at)||Date.now();const src=(s.source_ids||[]).map(sourceName).join(", ")||"—";const place=s.place?esc(s.place):"без геопривязки";const conf=s.confidence==="confident"?"уверенный":"слабый";return `<div class="early-row ${s.confidence==="confident"?"confident":"weak"}" data-id="${esc(s.id)}"><span class="early-line">⚡ РАННИЙ · ${esc(regionName(s.region))} · ${esc(typeLabel(s.type))} · ${timeStr(last)} · НЕПОДТВЕРЖДЕНО</span><span class="early-sub">${place} · ${conf} · источников: ${Number(s.confirmations)||0} · ${esc(src)}</span></div>`}
function updateEarlyStatusText(now){const el=$("earlyStatus");if(!el)return;now=Number.isFinite(now)?now:Date.now();if(!cfg.enabled){el.textContent="Ранние сигналы выключены. Показывается только официальный слой.";return}if(typeof settings!=="undefined"&&settings.source_mode!=="REMOTE"){el.textContent="Ранние сигналы доступны только в режиме REMOTE.";return}if(lastError){el.textContent="r_signals.json недоступен: "+lastError+". Повтор каждые 15 с.";return}if(lastSuccessAt===null){el.textContent="Ранние сигналы включены. Ожидание данных r_signals…";return}const v=visibleEarly(now).length;el.textContent="Получено сигналов: "+rs.length+"; отображается: "+v+"; обновлено: "+timeStr(lastSuccessAt)+"; опрос каждые 15 с."}
function renderConfigUi(){$("earlyEnabled").checked=cfg.enabled;$("earlySound").checked=cfg.sound;$("earlySoundRow").style.display=cfg.enabled?"":"none";renderSources();updateEarlyStatusText();document.documentElement.dataset.earlySignals=cfg.enabled?"on":"off"}
function drawMap(now){
 const ov=$("mapOverlay"),d=D();if(!ov||!d)return;ov.querySelectorAll(".early-dot,.early-card").forEach(e=>e.remove());
 const vis=visibleEarly(now);if(!vis.length||!d.camera.model||!d.camera.pose)return;const W=d.camera.model.W,H=d.camera.model.H;
 for(const s of vis){const c=s.place?(window.__earlyPlaces[s.place]||(typeof findCity==="function"?findCity(s.place):null)):null;if(!c)continue;const p=d.camera.model.worldToScreen(d.camera.pose,c.x,c.y);if(!Number.isFinite(p.x)||!Number.isFinite(p.y))continue;if(p.x<-30||p.x>W+30||p.y<-30||p.y>H+30)continue;
  const strong=s.confidence==="confident";const dot=document.createElement("div");dot.className="early-dot "+(strong?"confident":"weak");dot.style.left=p.x.toFixed(1)+"px";dot.style.top=p.y.toFixed(1)+"px";dot.dataset.id=s.id;dot.setAttribute("role","button");dot.setAttribute("tabindex","0");dot.setAttribute("aria-label",regionName(s.region)+" · "+typeLabel(s.type)+" · НЕПОДТВЕРЖДЕНО · подтверждений: "+(Number(s.confirmations)||0));dot.title=regionName(s.region)+" · "+typeLabel(s.type)+" · НЕПОДТВЕРЖДЕНО";const open=ev=>{ev.stopPropagation();showEarlyCard(s,p,W,H)};dot.addEventListener("click",open);dot.addEventListener("keydown",ev=>{if(ev.key==="Enter"||ev.key===" "){ev.preventDefault();open(ev)}});ov.appendChild(dot)}
}
function showEarlyCard(s,p,W,H){
 const ov=$("mapOverlay");if(!ov)return;ov.querySelectorAll(".early-card").forEach(e=>e.remove());
 const w=Math.min(380,W-8),h=102;let x=Math.min(Math.max(4,p.x+12),Math.max(4,W-w-4)),y=p.y-64;if(y+h>H-4)y=H-h-4;if(y<4)y=4;
 const card=document.createElement("div");card.className="early-card";card.style.left=x+"px";card.style.top=y+"px";card.style.width=w+"px";
 const lines=[regionName(s.region)+(s.place?" · "+s.place:" · без геопривязки"),typeLabel(s.type)+" · "+(s.confidence==="confident"?"УВЕРЕННЫЙ":"СЛАБЫЙ")+" · НЕПОДТВЕРЖДЕНО","Источники: "+((s.source_ids||[]).join(", ")||"—")+" · подтверждений: "+(Number(s.confirmations)||0),timeStr(ts(s.last_at)||Date.now())+" · до "+timeStr(ts(s.display_until)||Date.now())+" · окно связки 3 ч"];
 lines.forEach((t,i)=>{const line=document.createElement("div");line.className=i===0?"early-card-title":"early-card-sub";if(i===1)line.style.fontWeight="700";line.textContent=t;card.appendChild(line)});
 ov.appendChild(card);setTimeout(()=>{try{card.remove()}catch(e){}},6000);
}
function renderEarly(now){now=Number.isFinite(now)?now:Date.now();const feed=$("earlyFeed"),cnt=$("earlyCount");const vis=visibleEarly(now);if(cnt){cnt.style.display=cfg.enabled?"":"none";cnt.textContent="РАННИХ: "+vis.length}if(feed){if(!cfg.enabled){feed.innerHTML=""}else{feed.innerHTML='<div class="early-heading">⚡ РАННИЕ СИГНАЛЫ · НЕПОДТВЕРЖДЕНО</div>'+(vis.length?vis.map(earlyRowHtml).join(""):'<div class="early-empty">Активных ранних сигналов нет</div>')}}updateEarlyStatusText(now);drawMap(now)}
function onSourceChange(){initialized=false;if(cfg.enabled&&typeof settings!=="undefined"&&settings.source_mode==="REMOTE"){loadCache(Date.now());seen=new Set(rs.map(s=>s.id));startPolling();loadSourceConfig(false)}else{stopPolling();renderEarly();renderStats()}}
function onOfficialUpdate(now){if(!cfg.enabled||typeof settings==="undefined"||settings.source_mode!=="REMOTE")return 0;return reconcileOfficial(Number.isFinite(now)?now:Date.now(),false)}

/* ---------- обработчики настроек ---------- */
$("earlyEnabled").addEventListener("change",e=>{
 cfg.enabled=e.target.checked;saveCfg();logR("INFO","layer_settings",{enabled:cfg.enabled,sound:cfg.sound});
 if(cfg.enabled){unlockEarlyAudio();loadCache(Date.now());seen=new Set(rs.map(s=>s.id));initialized=false;lastError=null;startPolling();loadSourceConfig(true)}
 else{stopPolling();rs=[];seen.clear();initialized=false;lastSuccessAt=null;lastAttemptAt=null;lastError=null;lsDel(DATA)}
 renderConfigUi();renderEarly();renderStats();
});
$("earlySound").addEventListener("change",e=>{cfg.sound=e.target.checked;saveCfg();logR("INFO","layer_settings",{enabled:cfg.enabled,sound:cfg.sound});updateEarlyStatusText()});
$("earlySourcesBtn").addEventListener("click",()=>{const l=$("earlySourcesList");l.hidden=!l.hidden;if(!l.hidden&&cfg.enabled)loadSourceConfig(true)});

window.__earlyPanel={
 get config(){return{...cfg}},get signals(){return rs},get stats(){return rStats},get visible(){return visibleEarly()},visibleAt:visibleEarly,get initialized(){return initialized},get lastSuccessAt(){return lastSuccessAt},get lastAttemptAt(){return lastAttemptAt},get lastError(){return lastError},get lastSound(){return lastSound},get soundLog(){return sndLog},get tts(){return{queue:earlyTts.queue.length,speaking:earlyTts.speaking,current:earlyTts.current&&earlyTts.current.id,yielded:earlyTts.yielded}},get sourceList(){return sourceList},get sourceConfigAt(){return sourceConfigAt},get generation(){return generation},
 sources:FALLBACK_SOURCES,key:KEY,dataKey:DATA,statsKey:STATS_KEY,pollOnce,tick,ingest,renderEarly,renderStats,statsFor,feedBadge,reconcileOfficial,onOfficialUpdate,onSourceChange,yieldSpeechToBattle,unlockAudio:unlockEarlyAudio,loadSourceConfig,clearStats,
 setTestSignals(a){if(!cfg.enabled)return;rs=(a||[]).map(normalizeSignal).filter(Boolean);seen=new Set(rs.map(s=>s.id));renderEarly();renderStats()}
};

/* ---------- DOM-якоря раннего слоя: отдельная лента и счётчик рядом с боевым ---------- */
(function mountEarlyDom(){try{const fl=$("feedList");if(fl&&!$("earlyFeed"))fl.insertAdjacentHTML("beforebegin",'<div id="earlyFeed"></div>');const fc=$("feedCount");if(fc&&!$("earlyCount"))fc.insertAdjacentHTML("afterend",'<span id="earlyCount" style="font-size:10px;color:#ffd23f;margin-left:8px;display:none">РАННИХ: 0</span>')}catch(e){}})();

/* ---------- старт: без собственного poll до boot основного слоя ---------- */
loadStats();loadCfg();loadCache(Date.now());renderConfigUi();renderEarly();renderStats();
setInterval(()=>{try{tick(Date.now())}catch(e){logR("ERROR","tick_error",{error:String(e)})}},1000);
if(cfg.enabled)loadSourceConfig(false);
})();
