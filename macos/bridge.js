// 위젯 페이지는 Claude 아티팩트의 desktop API(window.claude.use("desktop"))로 메뉴바 · 창 · 알림을 다룬다.
// Mac 앱에서는 같은 모양의 API를 Swift(WKWebView)로 만들어 페이지를 고치지 않고 그대로 쓴다.
(() => {
  const native = (name, ...args) => window.webkit.messageHandlers.bridge.postMessage({ name, args });
  const callbacks = new Map(); let seq = 0;
  const keep = fn => { const id = "cb" + (++seq); callbacks.set(id, fn); return id; };
  window.__dufaCallback = id => { const fn = callbacks.get(id); if (fn) fn(); };
  const ALL = { overlay: "granted", "menu-bar": "granted", notifications: "granted", shortcuts: "granted" };
  const desktop = {
    tray: {
      set(opts) {
        const menu = (opts.menu || []).map(m => { const { click, ...rest } = m; return click ? { ...rest, cb: keep(click) } : rest; });
        return native("tray:set", { ...opts, menu });
      },
      remove: () => native("tray:remove")
    },
    window: {
      show: () => native("win:show"),
      hide: () => native("win:hide"),
      getOptions: () => native("win:getOptions"),
      setOptions: o => native("win:setOptions", o),
      setVisibleOnAllWorkspaces: (v, o) => native("win:allWorkspaces", !!v),
      setGlass: o => native("win:glass", o || {})   // 이 앱에만 있는 기능: 카드 창 유리 배경
    },
    notification: { show: o => native("notify", o || {}) },
    globalShortcut: { register: (acc, fn) => native("shortcut", acc, keep(fn)) },
    app: { dock: { setIcon: url => native("dock:icon", url) } },
    permissions: { state: async () => ALL, request: async () => ALL, manage: async () => {} },
    install: { state: async () => "installed" },
    // 이 앱에만 있는 기능(2.3.0+): 시스템 로그인 창을 열고, 돌아온 주소를 준다. 취소하면 "cancel" 로 실패
    auth: { signIn: o => native("auth:start", o || {}) }
  };
  window.claude = { use: async name => (name === "desktop" ? desktop : null) };

  // 창 끌기: WebKit은 CSS app-region을 모르므로, 페이지 <style>에서 app-region 규칙의 선택자를 읽어
  // 마우스가 끌 수 있는 곳 위에 있는지를 앱에 알린다. 앱은 그 상태에서 누르면 창을 옮긴다.
  let drag = [], noDrag = [], over = null;
  const readRules = () => {
    drag = []; noDrag = [];
    for (const s of document.querySelectorAll("style")) {
      const re = /([^{}]+)\{[^}]*?(?:-webkit-)?app-region\s*:\s*(no-drag|drag)/g; let m;
      while ((m = re.exec(s.textContent))) (m[2] === "drag" ? drag : noDrag).push(m[1].trim());
    }
  };
  const hit = (el, list) => list.some(sel => { try { return el.closest(sel); } catch { return false; } });
  const update = e => {
    const el = e.target instanceof Element ? e.target : null;
    const v = !!el && hit(el, drag) && !hit(el, noDrag) && !el.closest("button,input,select,textarea,a");
    if (v !== over) { over = v; native("drag:over", v); }
  };
  document.addEventListener("DOMContentLoaded", readRules);
  document.addEventListener("mousemove", update, true);
  document.addEventListener("mouseover", update, true);
})();
