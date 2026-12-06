// Drink Up Forest — 위젯 페이지를 투명한 창에 띄우고, 메뉴바 · 단축키 · 알림을 붙인다.
const { app, BrowserWindow, Tray, Menu, nativeImage, Notification, globalShortcut, ipcMain, screen, net, shell } = require("electron");
const path = require("path"), fs = require("fs"), crypto = require("crypto");

let win = null, tray = null;
const applied = { frame: false, transparent: true, alwaysOnTop: true, hasShadow: false, resizable: false, width: 84, height: 72, minWidth: 60, minHeight: 50 };

function createWindow() {
  const { workArea } = screen.getPrimaryDisplay();
  win = new BrowserWindow({
    width: applied.width, height: applied.height, minWidth: applied.minWidth, minHeight: applied.minHeight,
    x: workArea.x + workArea.width - applied.width - 24, y: workArea.y + workArea.height - applied.height - 24,
    frame: false, transparent: true, hasShadow: false, alwaysOnTop: true, resizable: false,
    fullscreenable: false, backgroundColor: "#00000000", titleBarStyle: "customButtonsOnHover",
    webPreferences: { preload: path.join(__dirname, "preload.js"), contextIsolation: true, sandbox: false }
  });
  win.setAlwaysOnTop(true, "floating");
  win.setVisibleOnAllWorkspaces(true, { visibleOnFullScreen: true });
  win.loadFile(path.join(webDir(), "index.html"));
  // 창을 닫아도 앱은 메뉴바에 남는다
  win.on("close", e => { if (!app.isQuitting) { e.preventDefault(); win.hide(); } });
}

const send = id => { if (win && !win.isDestroyed()) win.webContents.send("callback", id); };
const img = (url, size, template) => {
  let i = nativeImage.createFromDataURL(url);
  if (size) i = i.resize({ width: size, height: size });
  if (template) i.setTemplateImage(true);
  return i;
};

// 메뉴바 아이콘: 1배 18px + 레티나 36px, 템플릿 이미지(밝은 · 다크 메뉴바에 맞춰 색이 바뀐다)
const trayImg = url => {
  const src = nativeImage.createFromDataURL(url), i = nativeImage.createEmpty();
  i.addRepresentation({ scaleFactor: 1, width: 18, height: 18, buffer: src.resize({ width: 18, height: 18, quality: "best" }).toPNG() });
  i.addRepresentation({ scaleFactor: 2, width: 36, height: 36, buffer: src.resize({ width: 36, height: 36, quality: "best" }).toPNG() });
  i.setTemplateImage(true); return i;
};
let lastMenu = [];
function buildMenu() {
  if (!tray) return;
  const items = lastMenu.map(m => ({ ...m, click: m.cb ? () => send(m.cb) : undefined }));
  items.push({ type: "separator" });
  if (newApp) items.push({ label: `새 앱 버전 받기 (${newApp})`, click: () => shell.openExternal(DOWNLOAD) });
  items.push({ label: checking ? "업데이트 확인 중…" : "업데이트 확인", enabled: !checking, click: () => checkUpdate(true) },
    { label: `버전 ${app.getVersion()}${webState().commit ? " · " + webState().commit.slice(0, 7) : ""}`, enabled: false },
    { type: "separator" }, { label: "종료", click: () => { app.isQuitting = true; app.quit(); } });
  tray.setContextMenu(Menu.buildFromTemplate(items));
}
ipcMain.handle("tray:set", (_e, o) => {
  if (!tray) tray = new Tray(trayImg(o.icon));
  else if (o.icon) tray.setImage(trayImg(o.icon));
  if (o.title != null) tray.setTitle(" " + o.title);
  if (o.toolTip) tray.setToolTip(o.toolTip);
  if (o.menu) lastMenu = o.menu;
  buildMenu();
});
ipcMain.handle("tray:remove", () => { if (tray) { tray.destroy(); tray = null; } });

ipcMain.handle("win:show", () => { win.showInactive(); });
ipcMain.handle("win:hide", () => { win.hide(); });
ipcMain.handle("win:getOptions", () => ({ applied: { ...applied } }));
ipcMain.handle("win:setOptions", (_e, o) => {
  // frame · transparent는 만들 때 정해져 바꿀 수 없다. 나머지만 반영
  if (o.alwaysOnTop != null) { win.setAlwaysOnTop(!!o.alwaysOnTop, "floating"); applied.alwaysOnTop = !!o.alwaysOnTop; }
  if (o.resizable != null) { win.setResizable(!!o.resizable); applied.resizable = !!o.resizable; }
  if (o.hasShadow != null) { win.setHasShadow(!!o.hasShadow); applied.hasShadow = !!o.hasShadow; }
  if (o.minWidth && o.minHeight) { win.setMinimumSize(o.minWidth, o.minHeight); applied.minWidth = o.minWidth; applied.minHeight = o.minHeight; }
  if (o.width && o.height && (o.width !== applied.width || o.height !== applied.height)) {
    const b = win.getBounds();   // 오른쪽 아래 모서리를 기준으로 크기를 바꾼다
    win.setBounds({ x: b.x + b.width - o.width, y: b.y + b.height - o.height, width: o.width, height: o.height }, true);
    applied.width = o.width; applied.height = o.height;
  }
  for (const k of ["frame", "transparent", "dragHeight"]) if (k in o) applied[k] = o[k];
});
ipcMain.handle("win:allWorkspaces", (_e, v, o) => win.setVisibleOnAllWorkspaces(!!v, o || {}));
ipcMain.handle("notify", (_e, o) => { new Notification({ title: o.title || "물 마실 시간", body: o.body || "", silent: false }).show(); });
ipcMain.handle("shortcut", (_e, acc, id) => { globalShortcut.unregister(acc); return globalShortcut.register(acc, () => send(id)); });
ipcMain.handle("dock:icon", (_e, url) => { if (app.dock) app.dock.setIcon(img(url)); });

// ── 화면 자동 업데이트 ──────────────────────────────────────────
// 위젯 화면(widget/)은 GitHub main에서 받아 userData/web에 둔다. 앱을 다시 설치하지 않아도
// 푸시한 화면이 반영된다. 받은 게 없거나 망가졌으면 앱 안에 넣은 화면(web/)으로 연다.
// widget/app.json의 minApp보다 앱이 낮으면 화면을 받지 않는다(새 화면이 새 앱 기능을 쓸 때).
const REPO = "pdynooo/drinkupforest", DOWNLOAD = `https://github.com/${REPO}/actions/workflows/mac.yml`;
const EVERY = 30 * 60 * 1000;
const cacheDir = () => path.join(app.getPath("userData"), "web");
const statePath = () => path.join(app.getPath("userData"), "web-state.json");
let checking = false, newApp = null, toldApp = null;
const webState = () => { try { return JSON.parse(fs.readFileSync(statePath(), "utf8")); } catch { return {}; } };
function webDir() {
  const st = webState();
  if (st.commit && fs.existsSync(path.join(cacheDir(), "index.html")) && !older(app.getVersion(), st.minApp || "0")) return cacheDir();
  return path.join(__dirname, "web");
}
const older = (a, b) => { const x = a.split(".").map(Number), y = b.split(".").map(Number);
  for (let i = 0; i < 3; i++) { if ((x[i] || 0) !== (y[i] || 0)) return (x[i] || 0) < (y[i] || 0); } return false; };
const gitSha = buf => crypto.createHash("sha1").update(`blob ${buf.length}\0`).update(buf).digest("hex");
async function get(url, json) {
  const r = await net.fetch(url, { headers: { "User-Agent": "DrinkUpForest", Accept: json ? "application/vnd.github+json" : "*/*" }, cache: "no-store" });
  if (!r.ok) throw new Error(`${r.status} ${url}`);
  return json ? r.json() : Buffer.from(await r.arrayBuffer());
}
function listFiles(dir, base = dir, out = {}) {
  if (!fs.existsSync(dir)) return out;
  for (const e of fs.readdirSync(dir, { withFileTypes: true })) {
    const p = path.join(dir, e.name);
    if (e.isDirectory()) listFiles(p, base, out); else out[path.relative(base, p).split(path.sep).join("/")] = p;
  }
  return out;
}
async function checkUpdate(manual) {
  if (checking) return; checking = true; buildMenu();
  let msg = null;
  try {
    const c = await get(`https://api.github.com/repos/${REPO}/commits/main`, true);
    const raw = f => `https://raw.githubusercontent.com/${REPO}/${c.sha}/${f}`;
    // 앱 자체의 새 버전
    const pkg = JSON.parse((await get(raw("mac/package.json"))).toString());
    if (older(app.getVersion(), pkg.version)) {
      newApp = pkg.version;
      if (toldApp !== pkg.version) { toldApp = pkg.version;
        const n = new Notification({ title: "새 앱 버전이 있어요", body: `${pkg.version} — 메뉴바에서 「새 앱 버전 받기」를 눌러 주세요.` });
        n.on("click", () => shell.openExternal(DOWNLOAD)); n.show(); }
    }
    const st = webState();
    if (st.commit === c.sha) { msg = "최신 화면이에요"; return; }
    const tree = await get(`https://api.github.com/repos/${REPO}/git/trees/${c.commit.tree.sha}?recursive=1`, true);
    const files = tree.tree.filter(t => t.type === "blob" && t.path.startsWith("widget/"));
    if (!files.some(f => f.path === "widget/index.html")) throw new Error("index.html 없음");
    let minApp = "0";
    const aj = files.find(f => f.path === "widget/app.json");
    if (aj) minApp = JSON.parse((await get(raw(aj.path))).toString()).minApp || "0";
    if (older(app.getVersion(), minApp)) { msg = "새 화면은 새 앱 버전이 필요해요"; return; }
    // 바뀐 파일만 받고, 그대로인 파일은 지금 쓰는 화면에서 복사한다
    const have = {};
    for (const [rel, p] of Object.entries(listFiles(webDir()))) have[rel] = p;
    const tmp = cacheDir() + ".new";
    fs.rmSync(tmp, { recursive: true, force: true });
    let changed = 0;
    for (const f of files) {
      const rel = f.path.slice("widget/".length), dst = path.join(tmp, rel);
      fs.mkdirSync(path.dirname(dst), { recursive: true });
      const old = have[rel] && fs.readFileSync(have[rel]);
      if (old && gitSha(old) === f.sha) { fs.writeFileSync(dst, old); continue; }
      const buf = await get(raw(f.path));
      if (gitSha(buf) !== f.sha) throw new Error("받은 파일이 달라요: " + rel);
      fs.writeFileSync(dst, buf); changed++;
    }
    const removed = Object.keys(have).filter(rel => !files.some(f => f.path === "widget/" + rel)).length;
    fs.rmSync(cacheDir(), { recursive: true, force: true });
    fs.renameSync(tmp, cacheDir());
    fs.writeFileSync(statePath(), JSON.stringify({ commit: c.sha, minApp, at: Date.now() }));
    if (changed || removed || !st.commit) {
      msg = "화면을 새로 받았어요";
      if (win && !win.isDestroyed()) win.loadFile(path.join(webDir(), "index.html"));
    } else msg = "최신 화면이에요";
  } catch (e) {
    console.error("update:", e.message);
    msg = "업데이트를 확인하지 못했어요 — 인터넷 연결을 봐 주세요";
  } finally {
    checking = false; buildMenu();
    if (manual && msg) new Notification({ title: "Drink Up Forest", body: newApp ? `${msg} · 새 앱 버전 ${newApp}도 있어요` : msg, silent: true }).show();
  }
}

app.whenReady().then(() => {
  createWindow();
  setTimeout(() => checkUpdate(false), 5000);
  setInterval(() => checkUpdate(false), EVERY);
});
app.on("activate", () => { if (win) win.show(); });
app.on("before-quit", () => { app.isQuitting = true; });
app.on("will-quit", () => globalShortcut.unregisterAll());
app.on("window-all-closed", e => e.preventDefault());
