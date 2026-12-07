// Drink Up Forest — 위젯 페이지를 투명한 창에 띄우고 메뉴바 · 단축키 · 알림을 붙인다.
// Mac에 들어 있는 WebKit을 써서 앱이 가볍다. 위젯 화면은 GitHub 최신 릴리스에서 받아 자동으로 바뀌고,
// 앱 새 버전도 릴리스에서 받아 바로 설치한다(Updater.swift).
import AppKit
import AuthenticationServices
import WebKit
import Carbon.HIToolbox
import CryptoKit
import UserNotifications

let REPO = "pdynooo/drinkupforest"
let RELEASES = URL(string: "https://github.com/\(REPO)/releases/latest")!
let BUNDLE_ID = "com.pdynooo.drinkupforest"
let UPDATE_ASSET = "DrinkUpForest-mac.zip"   // 릴리스에 올리는 앱 zip 이름 (.github/workflows/release.yml 과 같아야 한다)
let SCHEME = "dufa"
let appVersion = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "0"

// MARK: - 경로 · 상태

let support: URL = {
  let u = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("Drink Up Forest")
  try? FileManager.default.createDirectory(at: u, withIntermediateDirectories: true)
  return u
}()
let cacheDir = support.appendingPathComponent("web")
let statePath = support.appendingPathComponent("web-state.json")
let bundledWeb = Bundle.main.resourceURL!.appendingPathComponent("web")

func webState() -> [String: Any] {
  guard let d = try? Data(contentsOf: statePath), let o = try? JSONSerialization.jsonObject(with: d) as? [String: Any] else { return [:] }
  return o
}
func webDir() -> URL {
  let st = webState()
  if st["commit"] is String, FileManager.default.fileExists(atPath: cacheDir.appendingPathComponent("index.html").path),
     !older(appVersion, st["minApp"] as? String ?? "0") { return cacheDir }
  return bundledWeb
}

// MARK: - dufa://app/… 를 지금 쓰는 화면 폴더에서 읽어 준다 (주소가 늘 같아 기록이 유지된다)

final class SchemeHandler: NSObject, WKURLSchemeHandler {
  func webView(_ webView: WKWebView, start task: WKURLSchemeTask) {
    guard let url = task.request.url else { return }
    var rel = url.path.removingPercentEncoding ?? url.path
    if rel.hasPrefix("/") { rel.removeFirst() }
    if rel.isEmpty { rel = "index.html" }
    let base = webDir().standardizedFileURL
    let file = base.appendingPathComponent(rel).standardizedFileURL
    guard file.path.hasPrefix(base.path), let data = try? Data(contentsOf: file) else {
      task.didFailWithError(NSError(domain: NSURLErrorDomain, code: NSURLErrorFileDoesNotExist)); return
    }
    let types = ["html": "text/html", "js": "text/javascript", "css": "text/css", "json": "application/json",
                 "webp": "image/webp", "png": "image/png", "jpg": "image/jpeg", "svg": "image/svg+xml"]
    let mime = types[file.pathExtension.lowercased()] ?? "application/octet-stream"
    let res = HTTPURLResponse(url: url, statusCode: 200, httpVersion: "HTTP/1.1",
                              headerFields: ["Content-Type": mime, "Content-Length": "\(data.count)", "Cache-Control": "no-store"])!
    task.didReceive(res); task.didReceive(data); task.didFinish()
  }
  func webView(_ webView: WKWebView, stop task: WKURLSchemeTask) {}
}

// MARK: - 창

final class Panel: NSWindow {
  override var canBecomeKey: Bool { true }
  override var canBecomeMain: Bool { true }
}
final class WebView: WKWebView {
  var dragOver = false
  override func acceptsFirstMouse(for event: NSEvent?) -> Bool { true }
  override func mouseDown(with event: NSEvent) {
    if dragOver, let w = window { w.performDrag(with: event) } else { super.mouseDown(with: event) }
  }
}

// MARK: - 앱

final class App: NSObject, NSApplicationDelegate, WKScriptMessageHandlerWithReply, WKNavigationDelegate, UNUserNotificationCenterDelegate, ASWebAuthenticationPresentationContextProviding {
  var win: Panel!
  var web: WebView!
  var glass: NSVisualEffectView!
  var tray: NSStatusItem?
  var lastMenu: [[String: Any]] = []
  var applied: [String: Any] = ["frame": false, "transparent": true, "alwaysOnTop": true, "hasShadow": false,
                                "resizable": false, "width": 84, "height": 72, "minWidth": 60, "minHeight": 50]
  var hotKeys: [UInt32: String] = [:]
  var authSession: ASWebAuthenticationSession?
  var authTurn = 0
  var authReply: ((Any?, String?) -> Void)?
  var hotKeyRefs: [EventHotKeyRef] = []
  var checking = false, newApp: String? = nil, newAppZip: URL? = nil, toldApp: String? = nil, installing = false

  func applicationDidFinishLaunching(_ n: Notification) {
    let cfg = WKWebViewConfiguration()
    cfg.setURLSchemeHandler(SchemeHandler(), forURLScheme: SCHEME)
    let uc = WKUserContentController()
    if let u = Bundle.main.url(forResource: "bridge", withExtension: "js"), let js = try? String(contentsOf: u) {
      uc.addUserScript(WKUserScript(source: js, injectionTime: .atDocumentStart, forMainFrameOnly: true))
    }
    uc.addScriptMessageHandler(self, contentWorld: .page, name: "bridge")
    cfg.userContentController = uc

    let area = NSScreen.main?.visibleFrame ?? NSRect(x: 0, y: 0, width: 1280, height: 800)
    let w = CGFloat(applied["width"] as! Int), h = CGFloat(applied["height"] as! Int)
    win = Panel(contentRect: NSRect(x: area.maxX - w - 24, y: area.minY + 24, width: w, height: h),
                styleMask: [.borderless, .fullSizeContentView], backing: .buffered, defer: false)
    win.isOpaque = false
    win.backgroundColor = .clear
    win.hasShadow = false
    win.level = .floating
    win.collectionBehavior = [.canJoinAllSpaces, .fullScreenAuxiliary]
    win.isReleasedWhenClosed = false
    win.contentMinSize = NSSize(width: 60, height: 50)

    // 카드 창의 유리 배경: 페이지 뒤에 Mac의 흐림 효과를 깔고, 페이지는 투명하게 그 위에 그린다
    let root = NSView(frame: NSRect(x: 0, y: 0, width: w, height: h))
    root.autoresizingMask = [.width, .height]
    glass = NSVisualEffectView(frame: root.bounds)
    glass.autoresizingMask = [.width, .height]
    glass.material = .popover
    glass.blendingMode = .behindWindow
    glass.state = .active
    glass.isHidden = true
    root.addSubview(glass)

    web = WebView(frame: root.bounds, configuration: cfg)
    web.autoresizingMask = [.width, .height]
    web.setValue(false, forKey: "drawsBackground")
    if #available(macOS 12.0, *) { web.underPageBackgroundColor = .clear }
    web.navigationDelegate = self
    root.addSubview(web)
    win.contentView = root
    load()
    win.orderFrontRegardless()

    let un = UNUserNotificationCenter.current()
    un.delegate = self
    un.requestAuthorization(options: [.alert, .sound]) { _, _ in }
    installHotKeyHandler()

    try? FileManager.default.removeItem(at: support.appendingPathComponent("update"))   // 지난 업데이트에서 남은 내려받은 파일
    DispatchQueue.main.asyncAfter(deadline: .now() + 5) { self.checkUpdate(manual: false) }
    Timer.scheduledTimer(withTimeInterval: 30 * 60, repeats: true) { _ in self.checkUpdate(manual: false) }
  }

  func load() { web.load(URLRequest(url: URL(string: "\(SCHEME)://app/index.html")!)) }

  func applicationShouldHandleReopen(_ sender: NSApplication, hasVisibleWindows flag: Bool) -> Bool {
    win.orderFrontRegardless(); return true
  }
  func applicationShouldTerminateAfterLastWindowClosed(_ sender: NSApplication) -> Bool { false }

  func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
    // 페이지 안의 바깥 링크는 브라우저로 연다
    if let u = action.request.url, ["http", "https"].contains(u.scheme ?? "") { NSWorkspace.shared.open(u); decisionHandler(.cancel); return }
    decisionHandler(.allow)
  }
  func webViewWebContentProcessDidTerminate(_ webView: WKWebView) { load() }
  // 점검용: 환경 변수 DUFA_SMOKE_JS가 있으면 페이지가 뜬 뒤 실행한다(빌드 점검에서 카드 창을 띄워 볼 때)
  func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
    let env = ProcessInfo.processInfo.environment
    if let js = env["DUFA_SMOKE_JS"] {
      DispatchQueue.main.asyncAfter(deadline: .now() + 1) { webView.evaluateJavaScript(js, completionHandler: nil) }
      DispatchQueue.main.asyncAfter(deadline: .now() + 4) {
        if let o = env["DUFA_SMOKE_ORIGIN"]?.split(separator: ",").compactMap({ Double($0) }), o.count == 2 {
          self.win.setFrameOrigin(NSPoint(x: o[0], y: o[1]))
        }
        webView.evaluateJavaScript("document.body.className + ' | ' + getComputedStyle(document.querySelector('.card')).backgroundColor") { r, e in
          print("SMOKE:", r ?? "nil", e.map { "\($0)" } ?? "", "liquid:", self.liquid != nil, "blur:", !self.glass.isHidden); fflush(stdout)
        }
      }
    }
  }

  func callback(_ id: String) {
    web.evaluateJavaScript("window.__dufaCallback && window.__dufaCallback(\(jsString(id)))", completionHandler: nil)
  }
  func jsString(_ s: String) -> String {
    let d = try! JSONSerialization.data(withJSONObject: [s]); let a = String(data: d, encoding: .utf8)!
    return String(a.dropFirst().dropLast())
  }

  // MARK: 페이지 → 앱

  func userContentController(_ uc: WKUserContentController, didReceive message: WKScriptMessage,
                             replyHandler: @escaping (Any?, String?) -> Void) {
    // 우리 화면(dufa:// 메인 프레임)이 보낸 것만 받는다
    guard message.frameInfo.isMainFrame, message.frameInfo.securityOrigin.protocol == SCHEME,
          let body = message.body as? [String: Any], let name = body["name"] as? String else { replyHandler(nil, "bad message"); return }
    let args = body["args"] as? [Any] ?? []
    let o = args.first as? [String: Any] ?? [:]
    switch name {
    case "tray:set": traySet(o); replyHandler(nil, nil)
    case "tray:remove": if let t = tray { NSStatusBar.system.removeStatusItem(t); tray = nil }; replyHandler(nil, nil)
    case "win:show": win.orderFrontRegardless(); replyHandler(nil, nil)
    case "win:hide": win.orderOut(nil); replyHandler(nil, nil)
    case "win:getOptions": replyHandler(["applied": applied], nil)
    case "win:setOptions": setOptions(o); replyHandler(nil, nil)
    case "win:allWorkspaces":
      let on = args.first as? Bool ?? true
      win.collectionBehavior = on ? [.canJoinAllSpaces, .fullScreenAuxiliary] : [.managed]
      replyHandler(nil, nil)
    case "win:glass": replyHandler(setGlass(o), nil)
    case "drag:over": web.dragOver = args.first as? Bool ?? false; replyHandler(nil, nil)
    case "notify": notify(title: o["title"] as? String ?? "물 마실 시간", body: o["body"] as? String ?? ""); replyHandler(nil, nil)
    case "shortcut":
      let ok = registerHotKey(args.first as? String ?? "", id: args.count > 1 ? args[1] as? String ?? "" : "")
      replyHandler(ok, nil)
    case "auth:start": authStart(o, replyHandler)
    case "dock:icon":
      if let s = args.first as? String, let img = imageFrom(dataURL: s) { NSApp.applicationIconImage = img }
      replyHandler(nil, nil)
    default: replyHandler(nil, "unknown: \(name)")
    }
  }

  // 로그인: 시스템 로그인 창(ASWebAuthenticationSession)으로 연다. 구글은 앱 안 웹뷰 로그인을 막기 때문이다.
  // 위젯이 아무 주소나 열지 못하게 이 앱의 Supabase 로그인 주소와 돌아올 주소만 받는다(AuthCheck.swift).
  func authStart(_ o: [String: Any], _ reply: @escaping (Any?, String?) -> Void) {
    guard let s = o["url"] as? String, let url = URL(string: s), authURLAllowed(url),
          let scheme = o["scheme"] as? String, scheme == AUTH_SCHEME else { reply(nil, "허용하지 않는 로그인 주소예요"); return }
    // 앞 창이 열려 있으면 닫고 취소로 답한다(직접 cancel 한 창은 시스템이 끝났다고 알려 주지 않는다)
    if authSession != nil { authSession?.cancel(); endAuth(nil, "cancel") }
    authTurn += 1; let turn = authTurn
    let session = ASWebAuthenticationSession(url: url, callbackURLScheme: scheme) { [weak self] cb, err in
      DispatchQueue.main.async {
        guard let self = self, self.authTurn == turn else { return }   // 이미 다른 창으로 바뀌었으면 무시
        if let cb = cb { self.endAuth(cb.absoluteString, nil); return }
        let cancelled = (err as? ASWebAuthenticationSessionError)?.code == .canceledLogin
        self.endAuth(nil, cancelled ? "cancel" : (err?.localizedDescription ?? "로그인 실패"))
      }
    }
    session.presentationContextProvider = self
    authSession = session; authReply = reply
    if !session.start() { endAuth(nil, "로그인 창을 열지 못했어요") }
  }
  // 열린 로그인 창의 답을 위젯에 한 번만 보낸다
  func endAuth(_ value: Any?, _ error: String?) {
    let r = authReply; authReply = nil; authSession = nil; r?(value, error)
  }
  func presentationAnchor(for session: ASWebAuthenticationSession) -> ASPresentationAnchor { win }

  func num(_ v: Any?) -> CGFloat? { (v as? NSNumber).map { CGFloat($0.doubleValue) } }

  func setOptions(_ o: [String: Any]) {
    if let v = o["alwaysOnTop"] as? Bool { win.level = v ? .floating : .normal; applied["alwaysOnTop"] = v }
    if let v = o["resizable"] as? Bool {
      if v { win.styleMask.insert(.resizable) } else { win.styleMask.remove(.resizable) }
      applied["resizable"] = v
    }
    if let v = o["hasShadow"] as? Bool { win.hasShadow = v; applied["hasShadow"] = v }
    if let mw = num(o["minWidth"]), let mh = num(o["minHeight"]) {
      win.contentMinSize = NSSize(width: mw, height: mh); applied["minWidth"] = o["minWidth"]; applied["minHeight"] = o["minHeight"]
    }
    if let w = num(o["width"]), let h = num(o["height"]) {
      let f = win.frame   // 오른쪽 아래 모서리를 기준으로 크기를 바꾼다 (AppKit은 아래쪽이 y 원점)
      if f.width != w || f.height != h { win.setFrame(NSRect(x: f.maxX - w, y: f.minY, width: w, height: h), display: true, animate: true) }
      applied["width"] = o["width"]; applied["height"] = o["height"]
    }
    for k in ["frame", "transparent", "dragHeight"] { if let v = o[k] { applied[k] = v } }
  }

  // 유리 배경. macOS 26 이상이면 시스템 리퀴드 글래스(NSGlassEffectView), 아니면 흐림 효과(NSVisualEffectView)
  var liquid: NSView?
  func setGlass(_ o: [String: Any]) -> String {
    let on = o["on"] as? Bool ?? false
    let inset = num(o["inset"]) ?? 8, r = num(o["radius"]) ?? 19
    let dark = o["dark"] as? Bool ?? false
    let frame = glass.superview!.bounds.insetBy(dx: inset, dy: inset)
#if compiler(>=6.2)
    if #available(macOS 26.0, *) {
      glass.isHidden = true
      if liquid == nil {
        let g = NSGlassEffectView(frame: frame)
        g.autoresizingMask = [.width, .height]
        glass.superview!.addSubview(g, positioned: .below, relativeTo: web)
        liquid = g
      }
      let g = liquid as! NSGlassEffectView
      g.isHidden = !on
      g.frame = frame
      g.cornerRadius = r
      g.style = .clear   // 뒤가 비치는 투명한 유리 (기본 .regular는 뿌옇다)
      g.appearance = NSAppearance(named: dark ? .darkAqua : .aqua)
      return on ? "liquid" : "off"
    }
#endif
    glass.isHidden = !on
    guard on else { return "off" }
    glass.frame = frame
    let edge = r * 2 + 1
    let mask = NSImage(size: NSSize(width: edge, height: edge), flipped: false) { rect in
      NSColor.black.setFill(); NSBezierPath(roundedRect: rect, xRadius: r, yRadius: r).fill(); return true
    }
    mask.capInsets = NSEdgeInsets(top: r, left: r, bottom: r, right: r)
    mask.resizingMode = .stretch
    glass.maskImage = mask
    glass.appearance = NSAppearance(named: dark ? .vibrantDark : .vibrantLight)
    return "blur"
  }

  // MARK: 메뉴바

  func imageFrom(dataURL: String) -> NSImage? {
    guard let comma = dataURL.firstIndex(of: ","), let d = Data(base64Encoded: String(dataURL[dataURL.index(after: comma)...])) else { return nil }
    return NSImage(data: d)
  }

  func traySet(_ o: [String: Any]) {
    if tray == nil { tray = NSStatusBar.system.statusItem(withLength: NSStatusItem.variableLength) }
    guard let b = tray?.button else { return }
    if let s = o["icon"] as? String, let img = imageFrom(dataURL: s) {
      img.size = NSSize(width: 18, height: 18); img.isTemplate = true
      b.image = img; b.imagePosition = .imageLeft
    }
    if let t = o["title"] as? String { b.title = " " + t }
    if let t = o["toolTip"] as? String { b.toolTip = t }
    if let m = o["menu"] as? [[String: Any]] { lastMenu = m }
    buildMenu()
  }

  func buildMenu() {
    guard let tray = tray else { return }
    let menu = NSMenu()
    for m in lastMenu {
      if m["type"] as? String == "separator" { menu.addItem(.separator()); continue }
      let it = NSMenuItem(title: m["label"] as? String ?? "", action: nil, keyEquivalent: "")
      if let cb = m["cb"] as? String { it.target = self; it.action = #selector(menuClick(_:)); it.representedObject = cb }
      if m["type"] as? String == "checkbox" { it.state = (m["checked"] as? Bool ?? false) ? .on : .off }
      if m["enabled"] as? Bool == false { it.isEnabled = false }
      menu.addItem(it)
    }
    menu.addItem(.separator())
    if let v = newApp {
      let i = item(installing ? "새 버전 설치 중… (\(v))" : "새 버전 설치 (\(v))", #selector(installUpdate))
      i.isEnabled = !installing
      menu.addItem(i)
    }
    let chk = item(checking ? "업데이트 확인 중…" : "업데이트 확인", #selector(manualCheck))
    chk.isEnabled = !checking
    menu.addItem(chk)
    let c = (webState()["commit"] as? String).map { " · " + String($0.prefix(7)) } ?? ""
    let ver = NSMenuItem(title: "버전 \(appVersion)\(c)", action: nil, keyEquivalent: ""); ver.isEnabled = false
    menu.addItem(ver)
    menu.addItem(.separator())
    menu.addItem(item("종료", #selector(quit)))
    menu.autoenablesItems = false
    tray.menu = menu
  }
  func item(_ t: String, _ s: Selector) -> NSMenuItem { let i = NSMenuItem(title: t, action: s, keyEquivalent: ""); i.target = self; return i }
  @objc func menuClick(_ i: NSMenuItem) { if let cb = i.representedObject as? String { callback(cb) } }
  @objc func manualCheck() { checkUpdate(manual: true) }
  @objc func quit() { NSApp.terminate(nil) }

  // MARK: 알림

  func notify(title: String, body: String, url: URL? = nil, action: String? = nil, silent: Bool = false) {
    let c = UNMutableNotificationContent()
    c.title = title; c.body = body
    if !silent { c.sound = .default }
    if let u = url { c.userInfo = ["url": u.absoluteString] }
    if let a = action { c.userInfo = ["action": a] }
    UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: UUID().uuidString, content: c, trigger: nil))
  }
  func userNotificationCenter(_ c: UNUserNotificationCenter, willPresent n: UNNotification,
                              withCompletionHandler done: @escaping (UNNotificationPresentationOptions) -> Void) {
    if #available(macOS 11.0, *) { done([.banner, .sound]) } else { done([.alert, .sound]) }
  }
  func userNotificationCenter(_ c: UNUserNotificationCenter, didReceive r: UNNotificationResponse, withCompletionHandler done: @escaping () -> Void) {
    let info = r.notification.request.content.userInfo
    if info["action"] as? String == "install" { DispatchQueue.main.async { self.installUpdate() } }
    else if let s = info["url"] as? String, let u = URL(string: s) { NSWorkspace.shared.open(u) }
    else { win.orderFrontRegardless() }
    done()
  }

  // MARK: 단축키 (Carbon 핫키: 손쉬운 사용 권한 없이 동작)

  func installHotKeyHandler() {
    var spec = EventTypeSpec(eventClass: OSType(kEventClassKeyboard), eventKind: UInt32(kEventHotKeyPressed))
    InstallEventHandler(GetApplicationEventTarget(), { _, ev, ctx in
      var hk = EventHotKeyID()
      GetEventParameter(ev, EventParamName(kEventParamDirectObject), EventParamType(typeEventHotKeyID), nil,
                        MemoryLayout<EventHotKeyID>.size, nil, &hk)
      let me = Unmanaged<App>.fromOpaque(ctx!).takeUnretainedValue()
      if let cb = me.hotKeys[hk.id] { DispatchQueue.main.async { me.callback(cb) } }
      return noErr
    }, 1, &spec, Unmanaged.passUnretained(self).toOpaque(), nil)
  }

  func registerHotKey(_ acc: String, id: String) -> Bool {
    let keys: [String: Int] = ["A": kVK_ANSI_A, "B": kVK_ANSI_B, "C": kVK_ANSI_C, "D": kVK_ANSI_D, "E": kVK_ANSI_E, "F": kVK_ANSI_F,
      "G": kVK_ANSI_G, "H": kVK_ANSI_H, "I": kVK_ANSI_I, "J": kVK_ANSI_J, "K": kVK_ANSI_K, "L": kVK_ANSI_L, "M": kVK_ANSI_M,
      "N": kVK_ANSI_N, "O": kVK_ANSI_O, "P": kVK_ANSI_P, "Q": kVK_ANSI_Q, "R": kVK_ANSI_R, "S": kVK_ANSI_S, "T": kVK_ANSI_T,
      "U": kVK_ANSI_U, "V": kVK_ANSI_V, "W": kVK_ANSI_W, "X": kVK_ANSI_X, "Y": kVK_ANSI_Y, "Z": kVK_ANSI_Z,
      "0": kVK_ANSI_0, "1": kVK_ANSI_1, "2": kVK_ANSI_2, "3": kVK_ANSI_3, "4": kVK_ANSI_4,
      "5": kVK_ANSI_5, "6": kVK_ANSI_6, "7": kVK_ANSI_7, "8": kVK_ANSI_8, "9": kVK_ANSI_9]
    var mods: UInt32 = 0, code: Int? = nil
    for p in acc.split(separator: "+").map({ $0.trimmingCharacters(in: .whitespaces).uppercased() }) {
      switch p {
      case "ALT", "OPTION": mods |= UInt32(optionKey)
      case "SHIFT": mods |= UInt32(shiftKey)
      case "CMD", "COMMAND", "CMDORCTRL", "COMMANDORCONTROL", "SUPER", "META": mods |= UInt32(cmdKey)
      case "CTRL", "CONTROL": mods |= UInt32(controlKey)
      default: code = keys[p]
      }
    }
    guard let k = code else { return false }
    let hid = UInt32(hotKeys.count + 1)
    var ref: EventHotKeyRef?
    let st = RegisterEventHotKey(UInt32(k), mods, EventHotKeyID(signature: OSType(0x44554641), id: hid), GetApplicationEventTarget(), 0, &ref)
    guard st == noErr, let r = ref else { return false }
    hotKeys[hid] = id; hotKeyRefs.append(r)
    return true
  }

  // MARK: 화면 자동 업데이트
  // 위젯 화면(widget/)을 GitHub 최신 릴리스 태그에서 받아 support/web에 둔다. 받은 게 없으면 앱 안에 넣은 화면을 쓴다.
  // widget/app.json의 minApp보다 앱이 낮으면 화면을 받지 않는다. 릴리스가 아직 없으면 아무것도 받지 않는다.

  func get(_ url: String, json: Bool = false) async throws -> Data {
    var r = URLRequest(url: URL(string: url)!)
    r.cachePolicy = .reloadIgnoringLocalCacheData
    r.setValue("DrinkUpForest", forHTTPHeaderField: "User-Agent")
    if json { r.setValue("application/vnd.github+json", forHTTPHeaderField: "Accept") }
    let (d, res) = try await URLSession.shared.data(for: r)
    guard let h = res as? HTTPURLResponse, h.statusCode == 200 else { throw NSError(domain: "get", code: (res as? HTTPURLResponse)?.statusCode ?? -1) }
    return d
  }
  func gitSha(_ d: Data) -> String {
    var h = Insecure.SHA1()
    h.update(data: Data("blob \(d.count)\0".utf8)); h.update(data: d)
    return h.finalize().map { String(format: "%02x", $0) }.joined()
  }
  func listFiles(_ dir: URL) -> [String: URL] {
    var out: [String: URL] = [:]
    let base = dir.standardizedFileURL.path
    guard let en = FileManager.default.enumerator(at: dir, includingPropertiesForKeys: [.isDirectoryKey]) else { return out }
    for case let u as URL in en where (try? u.resourceValues(forKeys: [.isDirectoryKey]).isDirectory) != true {
      let p = u.standardizedFileURL.path
      out[String(p.dropFirst(base.count + 1))] = u
    }
    return out
  }

  func checkUpdate(manual: Bool) {
    if checking { return }
    checking = true; buildMenu()
    Task {
      var msg = "최신 화면이에요", reload = false
      do {
        // 최신 릴리스: 앱 새 버전과, 화면을 받을 커밋을 함께 정한다
        guard let rel = try JSONSerialization.jsonObject(with: try await get("https://api.github.com/repos/\(REPO)/releases/latest", json: true)) as? [String: Any],
              let tag = rel["tag_name"] as? String else { throw updateError("릴리스 정보를 읽지 못했어요") }
        let v = versionOf(tag: tag)
        if older(appVersion, v) {
          let zip = (rel["assets"] as? [[String: Any]] ?? []).first { $0["name"] as? String == UPDATE_ASSET }?["browser_download_url"] as? String
          await MainActor.run {
            newApp = v; newAppZip = zip.flatMap { URL(string: $0) }
            if toldApp != v { toldApp = v; notify(title: "새 앱 버전이 있어요", body: "\(v) — 이 알림이나 메뉴바의 「새 버전 설치」를 누르면 바로 설치해요.", action: "install") }
          }
        }
        let c = try JSONSerialization.jsonObject(with: try await get("https://api.github.com/repos/\(REPO)/commits/\(tag)", json: true)) as! [String: Any]
        let sha = c["sha"] as! String
        let treeSha = ((c["commit"] as! [String: Any])["tree"] as! [String: Any])["sha"] as! String
        let raw = { (f: String) in "https://raw.githubusercontent.com/\(REPO)/\(sha)/\(f)" }
        if webState()["commit"] as? String != sha {
          let t = try JSONSerialization.jsonObject(with: try await get("https://api.github.com/repos/\(REPO)/git/trees/\(treeSha)?recursive=1", json: true)) as! [String: Any]
          let files = (t["tree"] as! [[String: Any]]).filter { $0["type"] as? String == "blob" && ($0["path"] as? String ?? "").hasPrefix("widget/") }
          let paths = Set(files.map { $0["path"] as! String })
          guard paths.contains("widget/index.html") else { throw NSError(domain: "no index", code: 0) }
          var minApp = "0"
          if paths.contains("widget/app.json"),
             let o = try JSONSerialization.jsonObject(with: try await get(raw("widget/app.json"))) as? [String: Any] { minApp = o["minApp"] as? String ?? "0" }
          if older(appVersion, minApp) { msg = "새 화면은 새 앱 버전이 필요해요" }
          else {
            let fm = FileManager.default
            let have = listFiles(webDir())
            let tmp = support.appendingPathComponent("web.new")
            try? fm.removeItem(at: tmp)
            var changed = 0
            for f in files {
              let path = f["path"] as! String, want = f["sha"] as! String
              let rel = String(path.dropFirst("widget/".count)), dst = tmp.appendingPathComponent(rel)
              try fm.createDirectory(at: dst.deletingLastPathComponent(), withIntermediateDirectories: true)
              if let u = have[rel], let old = try? Data(contentsOf: u), gitSha(old) == want { try old.write(to: dst); continue }
              let d = try await get(raw(path))
              guard gitSha(d) == want else { throw NSError(domain: "sha mismatch \(rel)", code: 0) }
              try d.write(to: dst); changed += 1
            }
            let removed = have.keys.filter { !paths.contains("widget/" + $0) }.count
            let first = webState()["commit"] == nil
            try? fm.removeItem(at: cacheDir)
            try fm.moveItem(at: tmp, to: cacheDir)
            let st = try JSONSerialization.data(withJSONObject: ["commit": sha, "minApp": minApp, "at": Date().timeIntervalSince1970])
            try st.write(to: statePath)
            if changed > 0 || removed > 0 || first { msg = "화면을 새로 받았어요"; reload = changed > 0 || removed > 0 }
          }
        }
      } catch let e as NSError where e.domain == "get" && e.code == 404 {
        msg = "아직 나온 릴리스가 없어요"
      } catch {
        NSLog("update: \(error)")
        msg = "업데이트를 확인하지 못했어요 — 인터넷 연결을 봐 주세요"
      }
      await MainActor.run {
        checking = false; buildMenu()
        if reload { load() }
        if manual { notify(title: "Drink Up Forest", body: newApp.map { "\(msg) · 새 앱 버전 \($0)도 있어요" } ?? msg, silent: true) }
      }
    }
  }

  // MARK: 앱 업데이트 설치
  // 릴리스의 zip을 받아, 지금 앱과 같은 개발자(Team ID) · 같은 번들 ID로 서명됐고 버전이 맞는지 확인한 뒤
  // 앱을 바꿔 끼우고 다시 연다. ad-hoc으로 빌드한 앱(개발용)은 견줄 서명이 없어 릴리스 페이지만 연다.

  @objc func installUpdate() {
    guard let v = newApp, !installing else { return }
    let target = Bundle.main.bundleURL
    guard let zip = newAppZip, let team = signingTeam(target) else { NSWorkspace.shared.open(RELEASES); return }
    guard FileManager.default.isWritableFile(atPath: target.deletingLastPathComponent().path) else {
      notify(title: "직접 설치가 필요해요", body: "앱을 「응용 프로그램」 폴더로 옮긴 뒤 다시 눌러 주세요.", url: RELEASES); return
    }
    installing = true; buildMenu()
    Task {
      do {
        let fm = FileManager.default
        let dir = support.appendingPathComponent("update"), out = dir.appendingPathComponent("x")
        try? fm.removeItem(at: dir)
        try fm.createDirectory(at: dir, withIntermediateDirectories: true)
        let (tmp, res) = try await URLSession.shared.download(from: zip)
        guard (res as? HTTPURLResponse)?.statusCode == 200 else { throw updateError("내려받지 못했어요") }
        let file = dir.appendingPathComponent("app.zip")
        try fm.moveItem(at: tmp, to: file)
        try checkZipSafe(file)
        try runTool("/usr/bin/ditto", ["-x", "-k", file.path, out.path])
        guard let new = try fm.contentsOfDirectory(at: out, includingPropertiesForKeys: nil).first(where: { $0.pathExtension == "app" })
        else { throw updateError("zip 안에 앱이 없어요") }
        try verifyUpdate(new, team: team, identifier: BUNDLE_ID, version: v)
        _ = try launchSwap(pid: getpid(), new: new, target: target, backup: dir.appendingPathComponent("old.app"))
        await MainActor.run { NSApp.terminate(nil) }
      } catch {
        NSLog("install: \(error)")
        await MainActor.run {
          installing = false; buildMenu()
          notify(title: "업데이트를 설치하지 못했어요", body: "\(error.localizedDescription) — 릴리스 페이지에서 직접 받아 주세요.", url: RELEASES)
        }
      }
    }
  }
}

let app = NSApplication.shared
let delegate = App()
app.delegate = delegate
let mainMenu = NSMenu(), appItem = NSMenuItem()
mainMenu.addItem(appItem)
let appMenu = NSMenu()
appMenu.addItem(withTitle: "Drink Up Forest 종료", action: #selector(NSApplication.terminate(_:)), keyEquivalent: "q")
appItem.submenu = appMenu
app.mainMenu = mainMenu
app.setActivationPolicy(.regular)
app.run()
