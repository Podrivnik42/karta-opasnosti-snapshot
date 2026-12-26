"""v02.4 visual run: скриншоты раннего слоя (desktop/phone/landscape, настройки/статистика/связка)."""
import base64, datetime, json, os, shutil, socket, struct, subprocess, sys, time, urllib.parse, urllib.request
from pathlib import Path

sys.stdout.reconfigure(encoding="utf-8")
EDGE = r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe"
ROOT = Path(r"C:\Users\Turist\Documents\deepseek-harness\default-workspace")
OUT = ROOT / ".tooling/panel-v02-shots"
OUT.mkdir(exist_ok=True)
LOCAL = (ROOT / ".tooling/panel-v024-PREVIEW.html").as_uri()
PORT = 9366
PROFILE = OUT / "edge-v024-visual-profile"
SOURCES = json.loads((ROOT / "early_sources.json").read_text(encoding="utf-8"))
REPORT = ROOT / ".tooling/v024-visual-report.json"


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
        assert b" 101 " in h.split(b"\r\n")[0], h[:500]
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
            raise RuntimeError(json.dumps(r["exceptionDetails"], ensure_ascii=False)[:1500])
        return r.get("result", {}).get("value")


INIT = r"""
window.__errs=[];window.addEventListener('error',e=>window.__errs.push(String(e.message)+' @'+e.lineno+':'+e.colno));
window.addEventListener('unhandledrejection',e=>window.__errs.push('rejection '+String(e.reason)));
window.__mock={snapshot:[],rsignals:[],sources:null};
try{const s=JSON.parse(window.name||'null');if(s&&typeof s==='object'){for(const k of ['snapshot','rsignals','sources'])if(s[k]!==undefined)window.__mock[k]=s[k]}}catch(e){}
window.fetch=function(u,opts){const url=String(u);
 if(url.includes('r_signals.json'))return Promise.resolve(new Response(JSON.stringify({generated_at:new Date().toISOString(),r_signals:window.__mock.rsignals}),{status:200,headers:{'Content-Type':'application/json'}}));
 if(url.includes('early_sources.json'))return Promise.resolve(new Response(JSON.stringify(window.__mock.sources||{}),{status:200,headers:{'Content-Type':'application/json'}}));
 return Promise.resolve(new Response(JSON.stringify(window.__mock.snapshot),{status:200,headers:{'Content-Type':'application/json'}}));
};
"""


def iso(ms):
    return datetime.datetime.fromtimestamp(ms / 1000, datetime.timezone.utc).isoformat().replace("+00:00", "Z")


def sig(sid, region, typ, place, confirmations, sources, first):
    return {"id": sid, "region": region, "type": typ, "place": place, "source_ids": sources, "confirmations": confirmations,
            "confidence": "confident" if confirmations >= 2 else "weak", "first_at": iso(first), "last_at": iso(first),
            "display_until": iso(first + 15 * 60000), "link_until": iso(first + 3 * 3600000), "status": "active",
            "confirmed_by": None, "confirmed_at": None, "delay_minutes": None}


if PROFILE.exists():
    shutil.rmtree(PROFILE, ignore_errors=True)
proc = subprocess.Popen([EDGE, "--headless=new", "--disable-gpu", "--no-first-run", "--no-default-browser-check",
                         f"--remote-debugging-port={PORT}", f"--user-data-dir={PROFILE}", "about:blank"],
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
        while time.time() < end:
            try:
                if js(expr):
                    return True
            except Exception:
                pass
            time.sleep(interval)
        return False

    def vp(w, h, m=False):
        ws.call("Emulation.setDeviceMetricsOverride", {"width": w, "height": h, "deviceScaleFactor": 1, "mobile": m})

    def shot(name):
        data = base64.b64decode(ws.call("Page.captureScreenshot", {"format": "png"})["data"])
        (OUT / name).write_bytes(data)
        print("SHOT", name, len(data))

    vp(1440, 1000, False)
    ws.call("Page.navigate", {"url": LOCAL})
    waitfor("!!window.__panelDebug && !!window.__earlyPanel && __panelDebug.state.connection==='ONLINE'", 25)
    time.sleep(.4)
    now = js("Date.now()")
    first = now - 5 * 60000
    early = [
        sig("VIS-1", "RU-BEL", "drone", "Шебекино", 1, ["lpr1_Belgorod_alarm"], first),
        sig("VIS-2", "RU-KUR", "missile", "Курск", 2, ["lpr1_Kursk_alarm", "BelgorodDRONE"], first),
        sig("VIS-3", "RU-BEL", "fpv", "Белгород", 1, ["BelgorodDRONE"], first),
    ]
    js("localStorage.clear();localStorage.setItem('karta_panel_r_settings',JSON.stringify({enabled:true,sound:true}))")
    js("window.name=" + json.dumps(json.dumps({"snapshot": [], "rsignals": early, "sources": SOURCES}, ensure_ascii=False), ensure_ascii=False))
    ws.call("Page.reload")
    ok = waitfor("!!window.__panelDebug && !!window.__earlyPanel && __earlyPanel.initialized===true && __earlyPanel.signals.length===3", 30)
    time.sleep(1.2)
    js("window.scrollTo(0,0)")
    time.sleep(.4)
    shot("v024-desktop-main-active.png")
    R["desktop_active"] = js("""(()=>{const e=__earlyPanel;return{ok:%s,visible:e.visible.length,dots:document.querySelectorAll('.early-dot').length,rows:document.querySelectorAll('.early-row').length,
      count:document.getElementById('earlyCount').textContent,stats:document.getElementById('earlyStats').innerText.slice(0,500),
      overflowX:document.documentElement.scrollWidth>innerWidth,errors:window.__errs.slice()}})()""" % ("true" if ok else "false"))
    js("(()=>{const d=document.querySelector('.early-dot[data-id=\"VIS-2\"]');if(d)d.dispatchEvent(new MouseEvent('click',{bubbles:true}));return !!d})()")
    time.sleep(.4)
    shot("v024-desktop-early-card.png")
    R["early_card"] = js("({texts:[...document.querySelectorAll('.early-card div')].map(t=>t.textContent)})")
    R["early_card_rect"] = js("(()=>{const g=document.querySelector('.early-card');if(!g)return null;const r=g.getBoundingClientRect();return{x:r.x,y:r.y,w:r.width,h:r.height,display:getComputedStyle(g).display,vis:getComputedStyle(g).visibility}})()")
    js("document.querySelectorAll('.early-card').forEach(e=>e.remove())")
    # Settings: stats block and expanded sources
    js("__panelDebug.openSettings()")
    time.sleep(.4)
    js("document.getElementById('earlyStats').scrollIntoView({block:'center'})")
    time.sleep(.4)
    shot("v024-desktop-settings-stats.png")
    js("(()=>{const b=document.getElementById('earlySourcesBtn');b.click();b.scrollIntoView({block:'start'})})()")
    time.sleep(.4)
    shot("v024-desktop-settings-sources.png")
    R["sources_ui"] = js("({text:document.getElementById('earlySourcesList').innerText.slice(0,900),hidden:document.getElementById('earlySourcesList').hidden})")
    js("__panelDebug.closeSettings()")
    time.sleep(.3)
    # Link: official event 4 minutes after the early signal, while early signal is still active.
    off = now - 60000
    rec = {"region_code": "RU-BEL", "danger_type": "drone", "level": "attack", "status": "active",
           "updated_at": iso(off), "activated_at": iso(off), "place": None}
    js("(()=>{const r=__panelDebug.parseFeed(JSON.stringify(%s))[0];__panelDebug.applySnapshotRecords([r],%d);if(__panelDebug.banner.event)__panelDebug.finishBanner(__panelDebug.banner.event.id);})()" % (json.dumps([rec], ensure_ascii=False), off))
    time.sleep(1.8)
    shot("v024-desktop-linked-feed.png")
    R["desktop_linked"] = js("""(()=>{const e=__earlyPanel;const b=document.querySelector('.event-early-link');return{visible:e.visible.map(s=>s.id),dots:document.querySelectorAll('.early-dot').length,rows:document.querySelectorAll('.early-row').length,
      badge:b&&b.innerText,badgeCount:document.querySelectorAll('.event-early-link').length,feedRows:document.querySelectorAll('.event-row').length,
      stats:document.getElementById('earlyStats').innerText.slice(0,600),signals:e.signals.map(s=>({id:s.id,status:s.status,delay:s.delay_minutes})),errors:window.__errs.slice()}})()""")
    # Phone portrait: map top and feed scroll
    vp(390, 844, True)
    time.sleep(1.2)
    js("window.scrollTo(0,0)")
    time.sleep(.4)
    shot("v024-phone-map.png")
    R["phone_map"] = js("({overflowX:document.documentElement.scrollWidth>innerWidth,overflowXpx:document.documentElement.scrollWidth-innerWidth,dots:document.querySelectorAll('.early-dot').length,rows:document.querySelectorAll('.early-row').length})")
    js("document.getElementById('earlyFeed').scrollIntoView({block:'start'})")
    time.sleep(.4)
    shot("v024-phone-feed.png")
    js("__panelDebug.openSettings()")
    time.sleep(.3)
    js("document.getElementById('earlyStats').scrollIntoView({block:'center'})")
    time.sleep(.4)
    shot("v024-phone-settings-stats.png")
    R["phone_settings"] = js("({overflowX:document.documentElement.scrollWidth>innerWidth,stats:document.getElementById('earlyStats').innerText.slice(0,400)})")
    js("__panelDebug.closeSettings()")
    # Landscape
    vp(915, 412, True)
    time.sleep(1.2)
    js("window.scrollTo(0,0)")
    time.sleep(.3)
    shot("v024-phone-landscape.png")
    R["landscape"] = js("({overflowX:document.documentElement.scrollWidth>innerWidth,rows:document.querySelectorAll('.early-row').length,badge:document.querySelector('.event-early-link')?.innerText||null})")
    # Desktop again + check layout boxes
    vp(1440, 1000, False)
    time.sleep(1.0)
    R["layout"] = js("""(()=>{const rows=[...document.querySelectorAll('.early-row')];const badge=document.querySelector('.event-early-link');const st=document.getElementById('earlyStats');return{rows:rows.length,rowOverflow:rows.some(r=>r.scrollWidth>r.clientWidth+1),badgeOverflow:badge?badge.scrollWidth>badge.clientWidth+1:null,earlyStatsOverflow:st?st.scrollWidth>st.clientWidth+1:null,overflowX:document.documentElement.scrollWidth>innerWidth,errs:window.__errs.slice()}})()""")
    shot("v024-desktop-final-state.png")
    R["_ok"] = R["desktop_active"]["visible"] == 3 and len(R["desktop_linked"]["visible"]) == 2 and R["desktop_linked"]["badge"] == "подтверждено через 4 мин после раннего сигнала" and R["desktop_linked"]["badgeCount"] == 1 and not R["layout"]["overflowX"] and not R["layout"]["rowOverflow"] and any("НЕПОДТВЕРЖДЕНО" in t for t in R["early_card"]["texts"]) and any("подтверждений" in t for t in R["early_card"]["texts"])
    REPORT.write_text(json.dumps(R, ensure_ascii=False, indent=1), encoding="utf-8")
    print("VISUAL_OK", R["_ok"])
    sys.exit(0 if R["_ok"] else 1)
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
