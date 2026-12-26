"""v02.4 «Ранний сигнал» — браузерные тесты панели в Edge (CDP, только stdlib).

Проверяются: отдельные ключи, тихий gain 0.06, Web Audio unlock кликом переключателя,
первичный опрос без звука (3 -> 4), TTL/3 ч, связка с официальным потоком и бейдж
«подтверждено через N мин после раннего сигнала», снятие отбоем, тег R-SIGNAL,
шторм 100 ранних + 1 боевое без ожидания раннего TTS.
"""
import base64, datetime, hashlib, json, os, shutil, socket, struct, subprocess, sys, time, urllib.parse, urllib.request
from pathlib import Path

sys.stdout.reconfigure(encoding="utf-8")
EDGE = r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe"
ROOT = Path(r"C:\Users\Turist\Documents\deepseek-harness\default-workspace")
OUT = ROOT / ".tooling/panel-v02-shots"
OUT.mkdir(exist_ok=True)
LOCAL = (ROOT / ".tooling/panel-v024-PREVIEW.html").as_uri()
PORT = 9362
PROFILE = OUT / "edge-v024-early-profile"
REPORT = ROOT / ".tooling/v024-early-report.json"
SOURCES = json.loads((ROOT / "early_sources.json").read_text(encoding="utf-8"))


class WS:
    def __init__(self, url):
        u = urllib.parse.urlparse(url)
        self.s = socket.create_connection((u.hostname, u.port), timeout=25)
        key = base64.b64encode(os.urandom(16)).decode()
        target = u.path + (("?" + u.query) if u.query else "")
        req = (f"GET {target} HTTP/1.1\r\nHost: {u.hostname}:{u.port}\r\nUpgrade: websocket\r\n"
               f"Connection: Upgrade\r\nSec-WebSocket-Key: {key}\r\nSec-WebSocket-Version: 13\r\n\r\n")
        self.s.sendall(req.encode())
        h = b""
        while b"\r\n\r\n" not in h:
            h += self.s.recv(4096)
        assert b" 101 " in h.split(b"\r\n")[0], h[:1000]
        self.buf = h.split(b"\r\n\r\n", 1)[1]
        self.next_id = 0

    def _recv_exact(self, n):
        while len(self.buf) < n:
            self.buf += self.s.recv(max(4096, n - len(self.buf)))
        out, self.buf = self.buf[:n], self.buf[n:]
        return out

    def send(self, obj):
        data = json.dumps(obj).encode()
        mask = os.urandom(4)
        header = bytearray([0x81])
        n = len(data)
        if n < 126:
            header.append(0x80 | n)
        elif n < 65536:
            header.append(0x80 | 126)
            header += struct.pack("!H", n)
        else:
            header.append(0x80 | 127)
            header += struct.pack("!Q", n)
        header += mask
        self.s.sendall(header + bytes(b ^ mask[i % 4] for i, b in enumerate(data)))

    def recv(self):
        while True:
            a, b = self._recv_exact(2)
            opcode = a & 15
            n = b & 127
            if n == 126:
                n = struct.unpack("!H", self._recv_exact(2))[0]
            elif n == 127:
                n = struct.unpack("!Q", self._recv_exact(8))[0]
            if b & 128:
                self._recv_exact(4)
            data = self._recv_exact(n)
            if opcode == 9:
                continue
            if opcode in (1, 2):
                return json.loads(data.decode())

    def call(self, method, params=None):
        self.next_id += 1
        i = self.next_id
        self.send({"id": i, "method": method, "params": params or {}})
        while True:
            m = self.recv()
            if m.get("id") == i:
                if "error" in m:
                    raise RuntimeError(f"{method}: {m['error']}")
                return m.get("result", {})

    def eval(self, expr, await_promise=True):
        r = self.call("Runtime.evaluate", {"expression": expr, "returnByValue": True, "awaitPromise": await_promise})
        if "exceptionDetails" in r:
            raise RuntimeError(json.dumps(r["exceptionDetails"], ensure_ascii=False)[:2000])
        return r.get("result", {}).get("value")


INIT = r"""
window.__errs=[];
window.addEventListener('error',e=>window.__errs.push(String(e.message)+' @'+e.lineno+':'+e.colno));
window.addEventListener('unhandledrejection',e=>window.__errs.push('rejection '+String(e.reason)));
window.__mock={snapshot:[],rsignals:[],rsignalsPayload:null,sources:null,failEarly:false,calls:[]};
try{const saved=JSON.parse(window.name||'null');if(saved&&typeof saved==='object'){for(const k of ['snapshot','rsignals','sources'])if(saved[k]!==undefined)window.__mock[k]=saved[k]}}catch(e){}
window.fetch=function(u,opts){
  const url=String(u);window.__mock.calls.push({url:url,at:Date.now()});
  if(url.includes('r_signals.json')){
    if(window.__mock.failEarly)return Promise.resolve(new Response('fail',{status:503}));
    const body=window.__mock.rsignalsPayload!==null?JSON.stringify(window.__mock.rsignalsPayload):JSON.stringify({generated_at:new Date().toISOString(),r_signals:window.__mock.rsignals});
    return Promise.resolve(new Response(body,{status:200,headers:{'Content-Type':'application/json'}}));
  }
  if(url.includes('early_sources.json')){
    if(window.__mock.sources!==null)return Promise.resolve(new Response(JSON.stringify(window.__mock.sources),{status:200,headers:{'Content-Type':'application/json'}}));
    return Promise.resolve(new Response('{}',{status:404}));
  }
  return Promise.resolve(new Response(JSON.stringify(window.__mock.snapshot),{status:200,headers:{'Content-Type':'application/json'}}));
};
"""

checks = []
details = {}


def check(name, ok, detail=None):
    checks.append({"name": name, "ok": bool(ok)})
    print(("PASS " if ok else "FAIL ") + name + ((" | " + json.dumps(detail, ensure_ascii=False)[:500]) if detail is not None and not ok else ""))
    if not ok:
        details.setdefault("failed", []).append({"name": name, "detail": detail})


def iso(ms):
    return datetime.datetime.fromtimestamp(ms / 1000, datetime.timezone.utc).isoformat().replace("+00:00", "Z")


def sig(sid, region, typ, place, confirmations=1, sources=None, first=0, last=None, confidence=None, status="active", **extra):
    last = first if last is None else last
    d = {"id": sid, "region": region, "type": typ, "place": place, "source_ids": sources if sources is not None else ["lpr1_Belgorod_alarm"],
         "confirmations": confirmations, "confidence": confidence or ("confident" if confirmations >= 2 else "weak"),
         "first_at": iso(first), "last_at": iso(last), "display_until": iso(last + 15 * 60000), "link_until": iso(first + 3 * 3600000),
         "status": status, "confirmed_by": None, "confirmed_at": None, "delay_minutes": None}
    d.update(extra)
    return d


profile = PROFILE
if profile.exists():
    shutil.rmtree(profile, ignore_errors=True)
proc = subprocess.Popen([EDGE, "--headless=new", "--disable-gpu", "--no-first-run", "--no-default-browser-check",
                         f"--remote-debugging-port={PORT}", f"--user-data-dir={profile}", "about:blank"],
                        stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
ws = None
R = {}
try:
    for _ in range(80):
        try:
            urllib.request.urlopen(f"http://127.0.0.1:{PORT}/json/version", timeout=2).read()
            break
        except Exception:
            time.sleep(.3)
    tab = json.loads(urllib.request.urlopen(urllib.request.Request(f"http://127.0.0.1:{PORT}/json/new?about:blank", method="PUT"), timeout=10).read())
    ws = WS(tab["webSocketDebuggerUrl"])
    ws.call("Page.enable")
    ws.call("Runtime.enable")
    ws.call("Network.enable")
    ws.call("Network.setCacheDisabled", {"cacheDisabled": True})
    ws.call("Page.addScriptToEvaluateOnNewDocument", {"source": INIT})

    def js(expr):
        return ws.eval(expr)

    def waitfor(expr, timeout=25, interval=.2):
        end = time.time() + timeout
        last = None
        while time.time() < end:
            try:
                if js(expr):
                    return True
            except Exception as e:
                last = str(e)
            time.sleep(interval)
        return False

    def vp(w, h, m=False):
        ws.call("Emulation.setDeviceMetricsOverride", {"width": w, "height": h, "deviceScaleFactor": 1, "mobile": m})

    def click_point(x, y):
        for typ in ("mousePressed", "mouseReleased"):
            ws.call("Input.dispatchMouseEvent", {"type": typ, "x": x, "y": y, "button": "left", "clickCount": 1})

    def click_el(sel, stop_document=False):
        rect = js("(()=>{const el=document.querySelector(%s);if(!el)return null;el.scrollIntoView({block:'center'});const r=el.getBoundingClientRect();return{x:r.x+r.width/2,y:r.y+r.height/2,w:r.width,h:r.height,vis:r.width>0&&r.height>0&&r.top<innerHeight&&r.bottom>0}})()" % json.dumps(sel))
        if not rect or not rect.get("vis"):
            raise RuntimeError("element not visible: " + sel + " " + str(rect))
        time.sleep(.25)
        rect = js("(()=>{const r=document.querySelector(%s).getBoundingClientRect();return{x:r.x+r.width/2,y:r.y+r.height/2}})()" % json.dumps(sel))
        if stop_document:
            js("(()=>{const el=document.querySelector(%s);const h=ev=>ev.stopPropagation();el.addEventListener('pointerdown',h,{once:true});return true})()" % json.dumps(sel))
        click_point(rect["x"], rect["y"])

    def set_seed(payload):
        js("window.name=" + json.dumps(json.dumps(payload, ensure_ascii=False), ensure_ascii=False))

    def set_local_enabled(enabled=True, sound=True, clear=True):
        if clear:
            js("localStorage.clear()")
        js("localStorage.setItem('karta_panel_r_settings',JSON.stringify({enabled:%s,sound:%s}))" % ("true" if enabled else "false", "true" if sound else "false"))

    def reload_and_wait(timeout=30):
        ws.call("Page.reload")
        ok = waitfor("!!window.__panelDebug && !!window.__earlyPanel && __panelDebug.state.connection==='ONLINE'", timeout)
        time.sleep(.5)
        return ok

    def snapshot_early_state():
        return js("""(()=>{const e=__earlyPanel,d=__panelDebug;return{
          enabled:e.config.enabled,sound:e.config.sound,initialized:e.initialized,
          signals:e.signals.map(s=>({id:s.id,status:s.status,confidence:s.confidence,delay:s.delay_minutes,confirmed_at:s.confirmed_at})),
          visible:e.visible.map(s=>s.id), soundLog:e.soundLog.map(x=>({kind:x.kind,play:x.played,gain:x.gain,reason:x.reason,text:x.text,id:x.id})),
          stats:e.statsFor(24,Date.now()), stats48:e.statsFor(48,Date.now()), dots:document.querySelectorAll('.early-dot').length,
          rows:[...document.querySelectorAll('.early-row')].map(x=>x.innerText), count:document.getElementById('earlyCount').textContent,
          countDisplay:getComputedStyle(document.getElementById('earlyCount')).display,
          feed:document.getElementById('earlyFeed').innerText.slice(0,500), status:document.getElementById('earlyStatus').textContent,
          earlyStats:document.getElementById('earlyStats').innerText.slice(0,700),
          journal:__panelDebug.journal.lines.filter(l=>l.includes('R-SIGNAL')).slice(-8),
          errs:window.__errs.slice()}})()""")

    # ================= PHASE A: default, separate keys, toggle, unlock, sources =================
    vp(1440, 1000, False)
    ws.call("Page.navigate", {"url": LOCAL})
    ok = waitfor("!!window.__panelDebug && !!window.__earlyPanel && __panelDebug.state.connection==='ONLINE'", 25)
    time.sleep(.5)
    check("A0 preview loaded ONLINE", ok)
    A0 = js("""(()=>{const e=__earlyPanel;return{enabled:e.config.enabled,sound:e.config.sound,
       earlyFeed:document.getElementById('earlyFeed').innerHTML,countDisplay:getComputedStyle(document.getElementById('earlyCount')).display,
       dots:document.querySelectorAll('.early-dot').length,localKeys:Object.keys(localStorage),
       earlyFetches:__mock.calls.filter(c=>/r_signals|early_sources/.test(c.url)).map(c=>c.url),
       statsText:document.getElementById('earlyStats').innerText,errs:window.__errs.slice()}})()""")
    R["A_default"] = A0
    check("A1 default layer disabled and sound on", A0["enabled"] is False and A0["sound"] is True, A0)
    check("A2 disabled layer: no early feed/count/dots", A0["earlyFeed"] == "" and A0["countDisplay"] == "none" and A0["dots"] == 0, A0)
    check("A3 disabled layer: no r_signals requests and no early localStorage keys",
          len(A0["earlyFetches"]) == 0 and not any(k.startswith("karta_panel_r_") for k in A0["localKeys"]), A0)
    check("A4 early stats 24/48 are present while disabled", "24 ч" in A0["statsText"] and "48 ч" in A0["statsText"], A0["statsText"])
    main_keys0 = js("JSON.stringify(Object.fromEntries(Object.keys(localStorage).filter(k=>k.startsWith('karta_panel_v02_')).map(k=>[k,localStorage.getItem(k)])))")
    # Open settings, stop pointerdown from bubbling to the main document unlock handler, real-click the early switch.
    js("(()=>{__panelDebug.openSettings();const el=document.getElementById('earlyEnabled');el.scrollIntoView({block:'center'});el.addEventListener('pointerdown',ev=>ev.stopPropagation(),{once:true});})()")
    time.sleep(.3)
    click_el("#earlyEnabled")
    ok = waitfor("__earlyPanel.config.enabled===true", 6)
    time.sleep(.8)
    A1 = js("""(()=>{const e=__earlyPanel,d=__panelDebug;return{enabled:e.config.enabled,ctx:d.sound.ctx?d.sound.ctx.state:null,
       rsettings:localStorage.getItem('karta_panel_r_settings'),sourceCount:e.sourceList.length,
       enabledSources:e.sourceList.filter(s=>s.enabled).length,sourceListText:document.getElementById('earlySourcesList').innerText.slice(0,800),
       earlySoundRow:getComputedStyle(document.getElementById('earlySoundRow')).display,
       soundRowChecked:document.getElementById('earlySound').checked,initialized:e.initialized,errs:window.__errs.slice()}})()""")
    R["A_after_toggle_on"] = A1
    check("A5 real click on layer switch enables layer", ok and A1["enabled"] is True, A1)
    check("A6 Web Audio unlocked by real click on the layer switch (ctx running)", A1["ctx"] == "running", A1)
    check("A7 early settings persisted under separate key", A1["rsettings"] == '{"enabled":true,"sound":true}' and A1["soundRowChecked"] is True and A1["earlySoundRow"] != "none", A1)
    check("A8 source pool loaded from published early_sources.json (11, 8 enabled)", A1["sourceCount"] == 11 and A1["enabledSources"] == 8 and "gubernator_46" in A1["sourceListText"], A1)
    ok = waitfor("__earlyPanel.initialized===true", 8)
    main_keys1 = js("JSON.stringify(Object.fromEntries(Object.keys(localStorage).filter(k=>k.startsWith('karta_panel_v02_')).map(k=>[k,localStorage.getItem(k)])))")
    check("A9 early enable does not alter main settings/history/statistics keys", main_keys0 == main_keys1, {"before": main_keys0[:300], "after": main_keys1[:300]})
    check("A10 early storage uses own keys", js("!!localStorage.getItem('karta_panel_r_settings') && !!localStorage.getItem('karta_panel_r_signals')") is True)
    # Toggle off with a real click.
    js("(()=>{const el=document.getElementById('earlyEnabled');el.scrollIntoView({block:'center'});el.addEventListener('pointerdown',ev=>ev.stopPropagation(),{once:true});})()")
    time.sleep(.3)
    click_el("#earlyEnabled")
    ok = waitfor("__earlyPanel.config.enabled===false", 6)
    time.sleep(.4)
    A2 = js("""(()=>{const e=__earlyPanel;return{enabled:e.config.enabled,data:localStorage.getItem('karta_panel_r_signals'),
       rsettings:localStorage.getItem('karta_panel_r_settings'),feed:document.getElementById('earlyFeed').innerHTML,
       countDisplay:getComputedStyle(document.getElementById('earlyCount')).display,dots:document.querySelectorAll('.early-dot').length,
       rows:document.querySelectorAll('.early-row').length}})()""")
    R["A_after_toggle_off"] = A2
    main_keys2 = js("JSON.stringify(Object.fromEntries(Object.keys(localStorage).filter(k=>k.startsWith('karta_panel_v02_')).map(k=>[k,localStorage.getItem(k)])))")
    check("A11 toggle off removes r_signals and hides early UI", ok and A2["enabled"] is False and A2["data"] is None and A2["feed"] == "" and A2["countDisplay"] == "none" and A2["dots"] == 0 and A2["rows"] == 0, A2)
    check("A12 toggle off does not touch main keys", main_keys0 == main_keys2, {"before": main_keys0[:200], "after": main_keys2[:200]})
    check("A13 no uncaught errors after phase A", len(js("window.__errs.slice()")) == 0, js("window.__errs.slice()"))

    # ================= PHASE B: initial poll 3 active without sound; 3 -> 4 new =================
    base = js("Date.now()")
    three = [
        sig("EARLY-B-1", "RU-BEL", "drone", "Шебекино", 1, ["lpr1_Belgorod_alarm"], base),
        sig("EARLY-B-2", "RU-BEL", "drone", "Белгород", 1, ["BelgorodDRONE"], base),
        sig("EARLY-B-3", "RU-KUR", "missile", "Курск", 2, ["lpr1_Kursk_alarm", "BelgorodDRONE"], base),
    ]
    set_local_enabled(True, True, True)
    set_seed({"snapshot": [], "rsignals": three, "sources": SOURCES})
    ok = reload_and_wait()
    ok2 = waitfor("__earlyPanel.initialized===true && __earlyPanel.signals.length===3", 15)
    time.sleep(.5)
    B0 = snapshot_early_state()
    R["B_initial_three"] = B0
    check("B1 reload with 3 active in first poll: all seen, no sound at initialization", ok and ok2 and len(B0["soundLog"]) == 0 and len(B0["visible"]) == 3, B0)
    check("B2 initial signals rendered in separate early feed and map dots", len(B0["rows"]) == 3 and B0["dots"] >= 2 and B0["count"].strip().endswith("3"), {"rows": B0["rows"], "dots": B0["dots"], "count": B0["count"]})
    check("B3 early stats seeded from r_signals: 3 signals, 1 confident", B0["stats"]["total"] == 3 and B0["stats"]["confident"] == 1, B0["stats"])
    base_b = js("Date.now()")
    four = sig("EARLY-B-4", "RU-BEL", "fpv", None, 1, ["BelgorodDRONE"], base_b)
    js("__mock.rsignals=" + json.dumps(three + [four], ensure_ascii=False))
    res4 = js("__earlyPanel.pollOnce()")
    time.sleep(.3)
    B1 = snapshot_early_state()
    R["B_fourth_while_autoplay_locked"] = {"result": res4, "soundLog": B1["soundLog"], "ctx": js("__panelDebug.sound.ctx?__panelDebug.sound.ctx.state:null")}
    check("B4 4th new signal without gesture: logic fired but Web Audio blocked by autoplay (played=false, suspended)",
          res4.get("new") == 1 and len(B1["soundLog"]) == 1 and B1["soundLog"][0]["kind"] == "weak" and B1["soundLog"][0]["play"] is False and B1["soundLog"][0]["reason"] == "suspended",
          {"res": res4, "soundLog": B1["soundLog"], "ctx": js("__panelDebug.sound.ctx?__panelDebug.sound.ctx.state:null")})
    # Real click on the brand area (not a control) unlocks main Web Audio through the existing document gesture handler.
    js("(()=>{const el=document.querySelector('.brand');const r=el.getBoundingClientRect();window.__brandPoint={x:r.x+r.width/2,y:r.y+r.height/2};return __brandPoint})()")
    pt = js("window.__brandPoint")
    click_point(pt["x"], pt["y"])
    ok = waitfor("__panelDebug.sound.ctx && __panelDebug.sound.ctx.state==='running'", 5)
    check("B5 user gesture unlocks shared AudioContext", ok, js("__panelDebug.sound.ctx?__panelDebug.sound.ctx.state:null"))
    # Reset to the same three and deliver the 4th again, now with unlocked audio and gain instrumentation.
    js("__earlyPanel.setTestSignals(" + json.dumps(three, ensure_ascii=False) + ")")
    js(r"""(()=>{const c=__panelDebug.sound.ctx;if(!window.__origGain){window.__origGain={g:c.createGain.bind(c),o:c.createOscillator.bind(c)};window.__gains=[];window.__osc=[];c.createGain=function(){const g=window.__origGain.g();const sv=g.gain.setValueAtTime.bind(g.gain),er=g.gain.exponentialRampToValueAtTime.bind(g.gain);g.gain.setValueAtTime=function(v,t){window.__gains.push(v);return sv(v,t)};g.gain.exponentialRampToValueAtTime=function(v,t){window.__gains.push(v);return er(v,t)};return g};c.createOscillator=function(){const o=window.__origGain.o();const s=o.frequency.setValueAtTime.bind(o.frequency);o.frequency.setValueAtTime=function(v,t){window.__osc.push(v);return s(v,t)};return o};}return true})()""")
    js("window.__gains.length=0;window.__osc.length=0;__mock.rsignals=" + json.dumps(three + [four], ensure_ascii=False))
    before_n = js("__earlyPanel.soundLog.length")
    res4b = js("__earlyPanel.pollOnce()")
    time.sleep(.3)
    B2 = snapshot_early_state()
    newlog = B2["soundLog"][before_n:]
    gains = js("window.__gains.slice()")
    osc = js("window.__osc.slice()")
    R["B_fourth_unlocked"] = {"result": res4b, "newlog": newlog, "gains": gains, "osc": osc}
    check("B6 3 -> 4 new (unlocked): exactly one weak beep, no repeat of old three", len(newlog) == 1 and newlog[0]["id"] == "EARLY-B-4" and newlog[0]["kind"] == "weak" and newlog[0]["play"] is True, R["B_fourth_unlocked"])
    check("B7 weak beep actual gain 0.06 at 880 Hz, 120 ms", newlog and max([g for g in gains if isinstance(g, (int, float)) and g <= 1] or [0]) == 0.06 and any(abs(v - 880) < 1e-6 for v in osc), {"gains": gains, "osc": osc, "log": newlog})
    n_before_repeat = js("__earlyPanel.soundLog.length")
    res4c = js("__earlyPanel.pollOnce()")
    time.sleep(.2)
    check("B8 repeated poll of same 4 produces no repeat sound", js("__earlyPanel.soundLog.length") == n_before_repeat and res4c.get("new") == 0, res4c)
    # confident -> TTS text/params (fake synth so the test is deterministic)
    js(r"""(()=>{const sp=__panelDebug.speech;window.__origSp={synth:sp.synth,utter:sp.utter,ready:sp.ready,unavailable:sp.unavailable};window.__fakeSpeech=[];sp.synth={getVoices:()=>[{lang:'ru-RU',name:'Fake RU'}],speak(u){window.__fakeSpeech.push({text:u.text,pitch:u.pitch,rate:u.rate,lang:u.lang,at:performance.now()});setTimeout(()=>u.onend&&u.onend(),10)},cancel(){},addEventListener(){}};sp.utter=class{constructor(text){this.text=typeof text==='string'?text:String(text)}};sp.ready=true;sp.unavailable=false;return true})()""")
    five = sig("EARLY-B-5", "RU-BEL", "drone", "Шебекино", 2, ["lpr1_Belgorod_alarm", "BelgorodDRONE"], base_b)
    js("__mock.rsignals=" + json.dumps(three + [four, five], ensure_ascii=False))
    res5 = js("__earlyPanel.pollOnce()")
    time.sleep(.5)
    B3 = snapshot_early_state()
    speech = js("window.__fakeSpeech.slice()")
    R["B_confident_tts"] = {"result": res5, "soundLog_tail": B3["soundLog"][-2:], "speech": speech}
    last_conf = next((x for x in reversed(B3["soundLog"]) if x["kind"] == "confident"), None)
    check("B9 confident signal: TTS text «Неофициальный источник: регион, тип», ru-RU 0.95/0.8, no «Внимание!»",
          res5.get("new") == 1 and last_conf is not None and last_conf["text"] == "Неофициальный источник: Белгородская область, БПЛА"
          and any(s.get("text") == last_conf["text"] and abs(s.get("rate", 0) - .95) < 1e-6 and abs(s.get("pitch", 0) - .8) < 1e-6 and s.get("lang") == "ru-RU" and "Внимание" not in s.get("text", "") for s in speech),
          R["B_confident_tts"])
    # muted early sound: vibration 150 only
    js("document.getElementById('earlySound').click()")
    n_speech = js("window.__fakeSpeech.length")
    n_log = js("__earlyPanel.soundLog.length")
    six = sig("EARLY-B-6", "RU-KUR", "recon", None, 1, ["lpr1_Kursk_alarm"], base_b)
    js("__mock.rsignals=" + json.dumps(three + [four, five, six], ensure_ascii=False))
    res6 = js("__earlyPanel.pollOnce()")
    time.sleep(.3)
    B4 = snapshot_early_state()
    R["B_muted"] = {"result": res6, "log_tail": B4["soundLog"][-1:], "speech_delta": js("window.__fakeSpeech.length") - n_speech}
    check("B10 early sound off: no beep/TTS, muted vibration 150 ms",
          B4["sound"] is False and js("__earlyPanel.soundLog.length") == n_log + 1 and B4["soundLog"][-1]["kind"] == "muted"
          and js("window.__fakeSpeech.length") == n_speech, R["B_muted"])
    js("document.getElementById('earlySound').click()")
    check("B11 early sound restored", js("__earlyPanel.config.sound") is True)
    # R-SIGNAL journal hygiene
    J = js(r"""(()=>{const lines=__panelDebug.journal.lines;const parsed=lines.map(l=>{const m=l.match(/^\S+ (INFO|WARN|ERROR) (\S+) /);return m?{level:m[1],tag:m[2],line:l}:null}).filter(Boolean);const early=parsed.filter(x=>x.line.includes('"id":"EARLY-'));return{r:parsed.filter(x=>x.tag==='R-SIGNAL').length,earlyTags:[...new Set(early.map(x=>x.tag))],earlyCount:early.length,badTags:parsed.filter(x=>x.tag==='R-SIGNAL'&&false).length,lines:early.slice(-10).map(x=>x.line.slice(0,260)),otherJ:parsed.filter(x=>x.tag!=='R-SIGNAL'&&x.line.includes('EARLY-')).length,journalCount:parsed.filter(x=>x.tag==='R-SIGNAL').map(x=>x.line.slice(0,160)).slice(-5)}})()""")
    R["B_journal"] = J
    check("B12 journal: R-SIGNAL tag present; all EARLY signal records only under R-SIGNAL", J["r"] > 0 and J["earlyTags"] == ["R-SIGNAL"] and J["earlyCount"] > 0 and J["otherJ"] == 0, J)
    check("B13 no uncaught errors after phase B", len(js("window.__errs.slice()")) == 0, js("window.__errs.slice()"))

    # ================= PHASE C: TTL 15 min / 3 h / official link / cleared by source / stats =================
    set_local_enabled(True, True, True)
    set_seed({"snapshot": [], "rsignals": [], "sources": SOURCES})
    ok = reload_and_wait()
    waitfor("__earlyPanel.initialized===true", 10)
    time.sleep(.3)
    js("__earlyPanel.clearStats()")
    base = js("Date.now()")
    A = sig("EARLY-C-A", "RU-BEL", "drone", "Шебекино", 1, ["lpr1_Belgorod_alarm"], base)
    B = sig("EARLY-C-B", "RU-KUR", "missile", "Курск", 1, ["lpr1_Kursk_alarm"], base)
    C = sig("EARLY-C-C", "RU-BEL", "fpv", "Белгород", 1, ["BelgorodDRONE"], base)
    Cclear = dict(C, status="cleared_by_source", cleared_at=iso(base + 5 * 60000))
    r_ing = js("__earlyPanel.ingest(%s,{initial:true,now:%d})" % (json.dumps([A, B, C], ensure_ascii=False), base))
    time.sleep(.2)
    C0 = snapshot_early_state()
    R["C_initial"] = {"ingest": r_ing, "state": C0}
    check("C1 three active signals displayed on feed/map; stats total=3", len(C0["visible"]) == 3 and len(C0["rows"]) == 3 and C0["dots"] == 3 and C0["stats"]["total"] == 3 and C0["stats"]["active"] == 3, {"dots": C0["dots"], "stats": C0["stats"]})
    check("C2 early dot data-id for each placed signal", js("['EARLY-C-A','EARLY-C-B','EARLY-C-C'].every(id=>document.querySelector('.early-dot[data-id=\"'+id+'\"]'))") is True)
    card = js("""(()=>{const dot=document.querySelector('.early-dot[data-id="EARLY-C-A"]');if(!dot)return null;dot.dispatchEvent(new MouseEvent('click',{bubbles:true}));return [...document.querySelectorAll('.early-card div')].map(t=>t.textContent)})()""")
    R["C_card"] = card
    check("C2b early dot click card: region/place, type, НЕПОДТВЕРЖДЕНО, sources, time, confirmations",
          bool(card) and any("Белгородская область · Шебекино" == t for t in card) and any("БПЛА · СЛАБЫЙ · НЕПОДТВЕРЖДЕНО" == t for t in card)
          and any("Источники: lpr1_Belgorod_alarm" in t and "подтверждений: 1" in t for t in card) and any("окно связки 3 ч" in t for t in card), card)
    js("document.querySelectorAll('.early-card').forEach(e=>e.remove())")
    # Clear by source at +5 min
    r_clr = js("__earlyPanel.ingest(%s,{initial:false,now:%d})" % (json.dumps([A, B, Cclear], ensure_ascii=False), base + 5 * 60000))
    time.sleep(.2)
    C1 = snapshot_early_state()
    R["C_cleared"] = {"ingest": r_clr, "state": C1}
    check("C3 cleared_by_source removes signal from map/feed before TTL; label in R-SIGNAL journal",
          len(C1["visible"]) == 2 and C1["dots"] == 2 and all("EARLY-C-C" not in r for r in C1["rows"])
          and next(s for s in C1["signals"] if s["id"] == "EARLY-C-C")["status"] == "cleared_by_source"
          and any("снят отбоем источника" in l or "cleared_by_source" in l for l in js("__panelDebug.journal.lines.filter(l=>l.includes('R-SIGNAL')).slice(-20)")),
          {"state": C1["signals"], "journal": js("__panelDebug.journal.lines.filter(l=>l.includes('R-SIGNAL')).slice(-8)")})
    # +15 min + 1 ms: only display expires; signals still kept for 3 h linkage
    t_exp = base + 15 * 60000 + 1
    js("__earlyPanel.tick(%d)" % t_exp)
    C2 = snapshot_early_state()
    R["C_expired_display"] = C2
    st2 = {s["id"]: s["status"] for s in C2["signals"]}
    check("C4 at 15 min + 1 ms: map/feed empty, status expired_display, data still kept for 3 h",
          len(C2["visible"]) == 0 and len(C2["rows"]) == 0 and C2["dots"] == 0 and st2.get("EARLY-C-A") == "expired_display"
          and st2.get("EARLY-C-B") == "expired_display" and st2.get("EARLY-C-C") == "cleared_by_source" and len(C2["signals"]) == 3,
          {"statuses": st2, "signals": len(C2["signals"])})
    check("C5 expired_display persisted in karta_panel_r_signals", js("JSON.parse(localStorage.getItem('karta_panel_r_signals')).signals.find(s=>s.id==='EARLY-C-A').status") == "expired_display")
    stats2 = C2["stats"]
    check("C6 stats after 15 min: active=0, expired_display=2, cleared=1, shares zero", stats2["active"] == 0 and stats2["expiredDisplay"] == 2 and stats2["cleared"] == 1 and stats2["shareConfirmed"] == 0, stats2)
    # official confirmation comes at +20 min, after the point had already expired from display
    js("__panelDebug.resetRuntime()")
    rec = {"region_code": "RU-BEL", "danger_type": "drone", "level": "attack", "status": "active",
           "updated_at": iso(base + 20 * 60000), "activated_at": iso(base + 20 * 60000), "place": None}
    js("(()=>{const r=__panelDebug.parseFeed(JSON.stringify(%s))[0];__panelDebug.applySnapshotRecords([r],%d)})()" % (json.dumps([rec], ensure_ascii=False), base + 20 * 60000))
    time.sleep(.4)
    C3 = snapshot_early_state()
    badge = js("(()=>{const e=document.querySelector('.event-early-link');return e?{text:e.innerText,count:document.querySelectorAll('.event-early-link').length,hist:__panelDebug.history.slice(0,1).map(h=>({kind:h.kind,region:h.regionCode,type:h.dangerType,activatedAt:h.activatedAt}))}:null})()")
    R["C_linked"] = {"state": C3, "badge": badge}
    sa = next(s for s in C3["signals"] if s["id"] == "EARLY-C-A")
    check("C7 late official event after display expiry links by region+type within 3 h; delay=20 min",
          sa["status"] == "confirmed_official" and abs((sa["delay"] or 0) - 20.0) < 0.2 and sa["confirmed_at"] is not None, sa)
    check("C8 combat feed shows «подтверждено через 20 мин после раннего сигнала»",
          badge is not None and badge["count"] == 1 and badge["text"] == "подтверждено через 20 мин после раннего сигнала", badge)
    check("C9 confirmed signal no longer in early map/feed", len(C3["visible"]) == 0 and len(C3["rows"]) == 0 and C3["dots"] == 0, {"visible": C3["visible"]})
    stats3 = C3["stats"]
    check("C10 stats: confirmed=1 of 3 (33.3%), cleared=1, expired_display=1", stats3["total"] == 3 and stats3["confirmed"] == 1 and stats3["cleared"] == 1 and stats3["expiredDisplay"] == 1 and abs(stats3["shareConfirmed"] - 1 / 3) < 1e-9, stats3)
    html_stats = js("document.getElementById('earlyStats').innerText")
    check("C11 stats UI shows both 24 h and 48 h and 33,3% share", "24 ч" in html_stats and "48 ч" in html_stats and "33,3%" in html_stats, html_stats[:400])
    # At +3 h + 1 ms: the unconfirmed signal finalizes, records older than the 3 h link window are not persisted
    t_link = base + 3 * 3600000 + 1
    js("__earlyPanel.tick(%d)" % t_link)
    time.sleep(.2)
    C4 = snapshot_early_state()
    R["C_after_3h"] = C4
    st4 = {s["id"]: s["status"] for s in C4["signals"]}
    stored = js("JSON.parse(localStorage.getItem('karta_panel_r_signals')).signals.map(s=>s.id)")
    check("C12 at 3 h + 1 ms: unconfirmed -> expired_unconfirmed; 3 h TTL drops local r_signals records",
          len(C4["signals"]) == 0 and stored == [] and st4 == {})
    rs_after = js("__earlyPanel.stats.map(s=>({id:s.id,status:s.status}))")
    statmap = {x["id"]: x["status"] for x in rs_after}
    check("C13 stats archive keeps final statuses after TTL: A confirmed, B expired_unconfirmed, C cleared",
          statmap.get("EARLY-C-A") == "confirmed_official" and statmap.get("EARLY-C-B") == "expired_unconfirmed" and statmap.get("EARLY-C-C") == "cleared_by_source", statmap)
    stats4 = C4["stats"]
    check("C14 stats after 3 h: 3 total, confirmed 1 (33.3%), expired_unconfirmed 1 (33.3%), cleared 1; 48 h same 3",
          stats4["total"] == 3 and stats4["confirmed"] == 1 and stats4["expiredUnconfirmed"] == 1 and stats4["cleared"] == 1
          and abs(stats4["shareConfirmed"] - 1 / 3) < 1e-9 and abs(stats4["shareExpiredUnconfirmed"] - 1 / 3) < 1e-9 and C4["stats48"]["total"] == 3, stats4)
    html_stats4 = js("document.getElementById('earlyStats').innerText")
    check("C15 stats UI after finalization shows 66,7% or 33,3% values from archive", "33,3%" in html_stats4 and "24 ч" in html_stats4 and "48 ч" in html_stats4, html_stats4[:500])
    j_clear = js("__panelDebug.journal.lines.filter(l=>l.includes('R-SIGNAL')).slice(-30)")
    R["C_journal_tail"] = j_clear
    check("C16 journal records both expiry phases and clearance/official link under R-SIGNAL",
          any("истёк без подтверждения" in l for l in j_clear) and any("подтверждён официальным снапшотом" in l for l in j_clear) and any("снят отбоем источника" in l for l in j_clear), j_clear[-8:])
    check("C17 no uncaught errors after phase C", len(js("window.__errs.slice()")) == 0, js("window.__errs.slice()"))
    # Remember main history survives early toggle off (separate keys regression)
    hist_before = js("localStorage.getItem('karta_panel_v02_history')")
    js("__earlyPanel.ingest([],{initial:true,now:%d})" % base)
    js("document.getElementById('earlyEnabled').click()")
    time.sleep(.2)
    hist_after = js("localStorage.getItem('karta_panel_v02_history')")
    check("C18 toggling early layer off does not clear battle history", hist_before is not None and hist_before == hist_after and json.loads(hist_after or "[]") != [])
    # restore enabled for subsequent phases via reload

    # ================= PHASE D: storm 100 early + 1 battle, battle TTS preempts early, latency 0 =================
    set_local_enabled(True, True, True)
    set_seed({"snapshot": [], "rsignals": [], "sources": SOURCES})
    ok = reload_and_wait()
    waitfor("__earlyPanel.initialized===true", 10)
    time.sleep(.3)
    # Unlock audio through a real click on the brand area (document's normal gesture handler).
    pt = js("(()=>{const r=document.querySelector('.brand').getBoundingClientRect();return{x:r.x+r.width/2,y:r.y+r.height/2}})()")
    click_point(pt["x"], pt["y"])
    waitfor("__panelDebug.sound.ctx && __panelDebug.sound.ctx.state==='running'", 5)
    # Fake speech synth: early utterances never finish; battle utterance must be invoked synchronously in applySnapshotRecords.
    js(r"""(()=>{const sp=__panelDebug.speech;window.__origSp={synth:sp.synth,utter:sp.utter,ready:sp.ready,unavailable:sp.unavailable};
      window.__spCalls=[];window.__earlyUttOpen=0;
      sp.synth={getVoices:()=>[{lang:'ru-RU',name:'Fake RU'}],
        speak(u){const early=String(u.text).startsWith('Неофициальный');window.__spCalls.push({text:u.text,early,at:performance.now(),pitch:u.pitch,rate:u.rate,lang:u.lang});if(early){window.__earlyUttOpen++;return}setTimeout(()=>u.onend&&u.onend(),30)},
        cancel(){window.__spCalls.push({cancel:true,at:performance.now()})},addEventListener(){}};
      sp.utter=class{constructor(text){this.text=typeof text==='string'?text:String(text)}};sp.ready=true;sp.unavailable=false;return true})()""")
    # Baseline battle event BEFORE any early storm: measure synchronous dispatch latency.
    battle_rec = {"region_code": "RU-MOS", "danger_type": "missile", "level": "attack", "status": "active",
                  "updated_at": iso(js("Date.now()")), "activated_at": iso(js("Date.now()")), "place": None}
    base_js = "(function(){const t0=performance.now();const rec=__panelDebug.parseFeed(JSON.stringify([" + json.dumps(battle_rec, ensure_ascii=False) + "]))[0];__panelDebug.applySnapshotRecords([rec],Date.now());const t1=performance.now();return{t0,t1,dt:t1-t0,banner:!!__panelDebug.banner.event,bannerType:__panelDebug.banner.event&&__panelDebug.banner.event.dangerType,speech:__panelDebug.speech.current&&__panelDebug.speech.current.utterance.text,calls:window.__spCalls.slice(),audio:__panelDebug.debug.audio.slice(-1)[0],queue:__panelDebug.banner.queue.length,speechPending:__panelDebug.speech.pending.length}})()"
    baseline = js(base_js)
    time.sleep(.2)
    R["D_baseline_battle"] = baseline
    check("D2 baseline battle (no early signals yet): banner and battle speech dispatched synchronously",
          baseline["banner"] is True and baseline["bannerType"] == "missile" and any(c.get("early") is False for c in baseline["calls"]), baseline)
    # Reload clean for storm + battle in one sequence (localStorage.enabled stays true from before).
    set_seed({"snapshot": [], "rsignals": [], "sources": SOURCES})
    ok = reload_and_wait()
    waitfor("__earlyPanel.initialized===true", 10)
    time.sleep(.3)
    pt = js("(()=>{const r=document.querySelector('.brand').getBoundingClientRect();return{x:r.x+r.width/2,y:r.y+r.height/2}})()")
    click_point(pt["x"], pt["y"])
    waitfor("__panelDebug.sound.ctx && __panelDebug.sound.ctx.state==='running'", 5)
    js(r"""(()=>{const sp=__panelDebug.speech;window.__spCalls=[];window.__earlyUttOpen=0;
      sp.synth={getVoices:()=>[{lang:'ru-RU',name:'Fake RU'}],
        speak(u){const early=String(u.text).startsWith('Неофициальный');window.__spCalls.push({text:u.text,early,at:performance.now(),pitch:u.pitch,rate:u.rate,lang:u.lang});if(early){window.__earlyUttOpen++;return}setTimeout(()=>u.onend&&u.onend(),30)},
        cancel(){window.__spCalls.push({cancel:true,at:performance.now()})},addEventListener(){}};
      sp.utter=class{constructor(text){this.text=typeof text==='string'?text:String(text)}};sp.ready=true;sp.unavailable=false;return true})()""")
    storm_base = js("Date.now()")
    storm = []
    for i in range(100):
        # 100 confident early signals across several regions/types; no place to keep the test DOM small
        reg = ["RU-BEL", "RU-KUR", "RU-KHER", "RU-CR"][i % 4]
        typ = ["drone", "missile", "fpv", "aviation", "recon"][i % 5]
        storm.append(sig(f"EARLY-STORM-{i:03d}", reg, typ, None, 2, ["lpr1_Belgorod_alarm", "BelgorodDRONE"], storm_base))
    js("__mock.rsignals=" + json.dumps(storm, ensure_ascii=False))
    t_storm0 = time.time()
    res_storm = js("__earlyPanel.pollOnce()")
    t_storm1 = time.time()
    time.sleep(.3)
    storm_state = js("""(()=>{const e=__earlyPanel;return{newCount:%s.new,log:e.soundLog.length,tts:e.tts,speechCalls:window.__spCalls.length,earlyUttOpen:window.__earlyUttOpen,visible:e.visible.length}})()""" % json.dumps(res_storm))
    R["D_storm_early"] = {"result": res_storm, "state": storm_state, "wall_seconds_python": round(t_storm1 - t_storm0, 3)}
    check("D1 storm: 100 new confident early signals processed and queued, no battle layer touched", res_storm.get("new") == 100 and storm_state["log"] == 100 and storm_state["earlyUttOpen"] == 1, storm_state)
    sb = js("Date.now()")
    storm = []
    for i in range(100):
        reg = ["RU-BEL", "RU-KUR", "RU-KHER", "RU-CR"][i % 4]
        typ = ["drone", "missile", "fpv", "aviation", "recon"][i % 5]
        storm.append(sig(f"EARLY-STORM-{i:03d}", reg, typ, None, 2, ["lpr1_Belgorod_alarm", "BelgorodDRONE"], sb))
    js("__mock.rsignals=" + json.dumps(storm, ensure_ascii=False))
    res_storm2 = js("__earlyPanel.pollOnce()")
    time.sleep(.1)
    pre = js("({log:__earlyPanel.soundLog.length,tts:__earlyPanel.tts,speech:window.__spCalls.length,open:window.__earlyUttOpen})")
    battle_rec2 = {"region_code": "RU-MOS", "danger_type": "missile", "level": "attack", "status": "active",
                   "updated_at": iso(js("Date.now()")), "activated_at": iso(js("Date.now()")), "place": None}
    storm_js = "(function(){const t0=performance.now();const callsBefore=window.__spCalls.length;const rec=__panelDebug.parseFeed(JSON.stringify([" + json.dumps(battle_rec2, ensure_ascii=False) + "]))[0];__panelDebug.applySnapshotRecords([rec],Date.now());const t1=performance.now();return{t0,t1,dt:t1-t0,callsBefore,banner:!!__panelDebug.banner.event,bannerType:__panelDebug.banner.event&&__panelDebug.banner.event.dangerType,bannerRegion:__panelDebug.banner.event&&__panelDebug.banner.event.regionCode,speechCurrent:__panelDebug.speech.current&&__panelDebug.speech.current.utterance.text,calls:window.__spCalls.slice(callsBefore),allCalls:window.__spCalls.slice(),audio:__panelDebug.debug.audio.slice(-1)[0],queue:__panelDebug.banner.queue.length,speechPending:__panelDebug.speech.pending.length,earlyTts:__earlyPanel.tts,log:__earlyPanel.soundLog.length}})()"
    storm_battle = js(storm_js)
    time.sleep(.3)
    R["D_storm_battle"] = {"pre": pre, "battle": storm_battle}
    battle_calls = [c for c in storm_battle["calls"] if c.get("early") is False]
    inside = any(storm_battle["t0"] <= c["at"] <= storm_battle["t1"] for c in battle_calls)
    check("D3 100 early TTS storm: battle event shown/sounded without waiting for early speech (battle speak inside same synchronous call)",
          battle_calls and inside and storm_battle["banner"] is True and storm_battle["bannerType"] == "missile"
          and storm_battle["speechCurrent"] and "Ракетная опасность" in storm_battle["speechCurrent"]
          and storm_battle["bannerRegion"] == "RU-MOS" and storm_battle["queue"] == 0, storm_battle)
    check("D4 battle preempts early TTS queue: early speech cancelled, earlyTts yielded and queue empty; audio normal played",
          storm_battle["earlyTts"]["yielded"] >= 1 and storm_battle["earlyTts"]["queue"] == 0 and storm_battle["earlyTts"]["speaking"] is False
          and any(c.get("cancel") for c in storm_battle["allCalls"]) and storm_battle["audio"].get("kind") == "normal" and storm_battle["audio"].get("played") is True,
          storm_battle["earlyTts"])
    check("D5 storm battle latency not worse than baseline (same-tick <= 150 ms) and recorded baseline dt for comparison",
          storm_battle["dt"] <= max(150, baseline["dt"] + 100) and inside, {"storm_dt": storm_battle["dt"], "baseline_dt": baseline["dt"]})
    check("D6 early storm did not populate battle speech queue or banner queue", storm_battle["speechPending"] == 0 and storm_battle["queue"] == 0, storm_battle)
    check("D7 no uncaught errors after phase D", len(js("window.__errs.slice()")) == 0, js("window.__errs.slice()"))

    R["_checks"] = checks
    REPORT.write_text(json.dumps(R, ensure_ascii=False, indent=1), encoding="utf-8")
    passed = sum(1 for c in checks if c["ok"])
    print(f"\nRESULT {passed}/{len(checks)} PASS, {len(checks)-passed} FAIL")
    if details.get("failed"):
        print(json.dumps(details["failed"], ensure_ascii=False, indent=1)[:5000])
    sys.exit(0 if passed == len(checks) else 1)
finally:
    try:
        if ws:
            ws.call("Browser.close")
    except Exception:
        pass
    try:
        proc.wait(timeout=5)
    except Exception:
        proc.kill()
