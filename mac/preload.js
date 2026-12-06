// 위젯 페이지는 Claude 아티팩트의 desktop API(window.claude.use("desktop"))로 메뉴바 · 창 · 알림을 다룬다.
// 독립 앱에서는 같은 모양의 API를 Electron으로 만들어 페이지를 고치지 않고 그대로 쓴다.
const { contextBridge, ipcRenderer } = require("electron");

const callbacks = new Map(); let seq = 0;
const keep = fn => { const id = "cb" + (++seq); callbacks.set(id, fn); return id; };
ipcRenderer.on("callback", (_e, id) => { const fn = callbacks.get(id); if (fn) fn(); });

const call = (name, ...args) => ipcRenderer.invoke(name, ...args);
const ALL = { overlay: "granted", "menu-bar": "granted", notifications: "granted", shortcuts: "granted" };

const desktop = {
  tray: {
    set(opts) {
      // 메뉴 항목의 click 함수는 id로 바꿔 보내고, 눌리면 main이 id를 돌려준다
      const menu = (opts.menu || []).map(m => { const { click, ...rest } = m; return click ? { ...rest, cb: keep(click) } : rest; });
      return call("tray:set", { ...opts, menu });
    },
    remove: () => call("tray:remove")
  },
  window: {
    show: () => call("win:show"),
    hide: () => call("win:hide"),
    getOptions: () => call("win:getOptions"),
    setOptions: o => call("win:setOptions", o),
    setVisibleOnAllWorkspaces: (v, o) => call("win:allWorkspaces", v, o)
  },
  notification: { show: o => call("notify", o) },
  globalShortcut: { register: (acc, fn) => call("shortcut", acc, keep(fn)) },
  app: { dock: { setIcon: url => call("dock:icon", url) } },
  permissions: {
    state: async () => ALL,
    request: async () => ALL,
    manage: async () => {}
  },
  install: { state: async () => "installed" }
};

contextBridge.exposeInMainWorld("claude", { use: async name => (name === "desktop" ? desktop : null) });
