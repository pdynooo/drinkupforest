// Drink Up Forest — 위젯 페이지를 투명한 창에 띄우고, 메뉴바 · 단축키 · 알림을 붙인다.
const { app, BrowserWindow, Tray, Menu, nativeImage, Notification, globalShortcut, ipcMain, screen } = require("electron");
const path = require("path");

let win = null, tray = null;
const applied = { frame: false, transparent: true, alwaysOnTop: true, hasShadow: false, resizable: true, width: 300, height: 260, minWidth: 180, minHeight: 160 };

function createWindow() {
  const { workArea } = screen.getPrimaryDisplay();
  win = new BrowserWindow({
    width: applied.width, height: applied.height, minWidth: applied.minWidth, minHeight: applied.minHeight,
    x: workArea.x + workArea.width - applied.width - 24, y: workArea.y + workArea.height - applied.height - 24,
    frame: false, transparent: true, hasShadow: false, alwaysOnTop: true, resizable: true,
    fullscreenable: false, backgroundColor: "#00000000", titleBarStyle: "customButtonsOnHover",
    webPreferences: { preload: path.join(__dirname, "preload.js"), contextIsolation: true, sandbox: false }
  });
  win.setAlwaysOnTop(true, "floating");
  win.setVisibleOnAllWorkspaces(true, { visibleOnFullScreen: true });
  win.loadFile(path.join(__dirname, "web", "index.html"));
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
ipcMain.handle("tray:set", (_e, o) => {
  if (!tray) tray = new Tray(trayImg(o.icon));
  else if (o.icon) tray.setImage(trayImg(o.icon));
  if (o.title != null) tray.setTitle(" " + o.title);
  if (o.toolTip) tray.setToolTip(o.toolTip);
  const items = (o.menu || []).map(m => ({ ...m, click: m.cb ? () => send(m.cb) : undefined }));
  items.push({ type: "separator" }, { label: "종료", click: () => { app.isQuitting = true; app.quit(); } });
  tray.setContextMenu(Menu.buildFromTemplate(items));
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

app.whenReady().then(createWindow);
app.on("activate", () => { if (win) win.show(); });
app.on("before-quit", () => { app.isQuitting = true; });
app.on("will-quit", () => globalShortcut.unregisterAll());
app.on("window-all-closed", e => e.preventDefault());
