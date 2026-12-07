// Updater.swift · AuthCheck.swift 시험. 돌리기:
//   swiftc -parse-as-library -o build/updater-tests Updater.swift AuthCheck.swift test/UpdaterTests.swift && build/updater-tests
// 환경 변수
//   WORK=폴더          시험용 앱을 만들 폴더(없으면 build/test-work)
//   SIGNED_APP=앱 경로  Developer ID로 서명된 앱이 있으면 서명 확인 시험도 돈다
//   AD_HOC_APP=앱 경로  ad-hoc 서명 앱(예: dist/Drink Up Forest.app)
import Foundation

var failed = 0, passed = 0
func check(_ ok: Bool, _ name: String) {
  if ok { passed += 1; print("통과  \(name)") } else { failed += 1; print("실패  \(name)") }
}
func throwsError(_ f: () throws -> Void) -> Bool { do { try f(); return false } catch { return true } }

@main struct UpdaterTests {
  static func main() throws {
    let env = ProcessInfo.processInfo.environment
    let fm = FileManager.default

    // 버전 비교
    check(older("2.1.1", "2.2.0"), "2.1.1 < 2.2.0")
    check(!older("2.2.0", "2.2.0"), "같은 버전은 낮지 않다")
    check(!older("2.10.0", "2.9.9"), "2.10.0 > 2.9.9 (숫자로 비교)")
    check(older("2.2", "2.2.1"), "자리 수가 달라도 비교")
    check(versionOf(tag: "v2.2.0") == "2.2.0" && versionOf(tag: "2.2.0") == "2.2.0", "태그에서 버전")

    // zip 항목 이름: 폴더 밖으로 나가는 것은 거부
    check(zipNamesSafe(["Drink Up Forest.app/", "Drink Up Forest.app/Contents/Info.plist"]), "보통 zip 경로 통과")
    check(!zipNamesSafe(["../evil.txt"]) && !zipNamesSafe(["a/../../evil"]), "\"..\" 경로 거부")
    check(!zipNamesSafe(["/Users/x/evil"]), "절대 경로 거부")
    check(!zipNamesSafe([]), "빈 zip 거부")
    check(zipNamesSafe(["a/..b/c"]), "\"..\" 로 시작하는 이름은 괜찮다")

    // 로그인 창: 이 앱의 Supabase 구글 로그인 주소만 연다
    let A = "https://yxnkzkbujfktunlwuqca.supabase.co/auth/v1/authorize?provider=google&redirect_to=dufa-auth%3A%2F%2Fcallback&code_challenge=x&code_challenge_method=s256"
    check(authURLAllowed(URL(string: A)!), "로그인 주소 허용")
    check(!authURLAllowed(URL(string: A.replacingOccurrences(of: "https://", with: "http://"))!), "http 로그인 주소 거부")
    check(!authURLAllowed(URL(string: A.replacingOccurrences(of: "yxnkzkbujfktunlwuqca", with: "evil"))!), "다른 Supabase 프로젝트 거부")
    check(!authURLAllowed(URL(string: "https://yxnkzkbujfktunlwuqca.supabase.co.evil.com/auth/v1/authorize?redirect_to=dufa-auth://x")!), "비슷한 도메인 거부")
    check(!authURLAllowed(URL(string: A.replacingOccurrences(of: "dufa-auth%3A%2F%2Fcallback", with: "https%3A%2F%2Fevil.com"))!), "다른 곳으로 돌아가는 주소 거부")
    check(!authURLAllowed(URL(string: "https://yxnkzkbujfktunlwuqca.supabase.co/rest/v1/drinks")!), "로그인 아닌 경로 거부")
    check(!authURLAllowed(URL(string: A.replacingOccurrences(of: "provider=google", with: "provider=github"))!), "구글 아닌 로그인 거부")
    check(!authURLAllowed(URL(string: A + "&provider=github")!), "로그인 종류를 두 번 주면 거부")
    check(!authURLAllowed(URL(string: A + "&scopes=https%3A%2F%2Fwww.googleapis.com%2Fauth%2Fgmail.readonly")!), "추가 권한(scopes) 요청 거부")

    // ad-hoc 앱은 Team ID가 없고, 검증도 통과하지 않는다
    if let p = env["AD_HOC_APP"] {
      let u = URL(fileURLWithPath: p)
      check(signingTeam(u) == nil, "ad-hoc 앱은 Team ID 없음")
      check(throwsError { try verifyUpdate(u, team: "CCX6HUC3AC", identifier: "com.pdynooo.drinkupforest", version: "2.1.1") }, "ad-hoc 앱은 설치 거부")
    }

    // Developer ID 앱: 맞으면 통과, 하나라도 다르거나 변조되면 거부
    if let p = env["SIGNED_APP"] {
      let u = URL(fileURLWithPath: p)
      let b = Bundle(url: u)!
      let id = b.bundleIdentifier!, ver = b.object(forInfoDictionaryKey: "CFBundleShortVersionString") as! String
      let team = signingTeam(u)
      check(team != nil, "서명 앱의 Team ID 읽기 (\(team ?? "-"))")
      if let t = team {
        check(!throwsError { try verifyUpdate(u, team: t, identifier: id, version: ver) }, "같은 팀 · ID · 버전이면 통과")
        check(throwsError { try verifyUpdate(u, team: "AAAAAAAAAA", identifier: id, version: ver) }, "다른 Team ID 거부")
        check(throwsError { try verifyUpdate(u, team: t, identifier: "com.example.other", version: ver) }, "다른 번들 ID 거부")
        check(throwsError { try verifyUpdate(u, team: t, identifier: id, version: "0.0.1") }, "버전이 다르면 거부")
        if let work = env["WORK"] {
          let copy = URL(fileURLWithPath: work).appendingPathComponent("tampered.app")
          try? fm.removeItem(at: copy)
          try runTool("/usr/bin/ditto", [u.path, copy.path])
          check(!throwsError { try verifyUpdate(copy, team: t, identifier: id, version: ver) }, "그대로 복사한 앱은 통과")
          let plist = copy.appendingPathComponent("Contents/Info.plist")
          var d = try Data(contentsOf: plist); d.append(contentsOf: Array("<!-- x -->".utf8)); try d.write(to: plist)
          check(throwsError { try verifyUpdate(copy, team: t, identifier: id, version: ver) }, "변조된 앱 거부")
        }
      }
    }

    // 앱 바꿔 끼우기: 기다렸다가 교체, 새 앱이 없으면 원래 앱 유지
    let work = URL(fileURLWithPath: env["WORK"] ?? "build/test-work").appendingPathComponent("swap")
    try? fm.removeItem(at: work)
    try fm.createDirectory(at: work, withIntermediateDirectories: true)
    func makeApp(_ name: String, _ text: String) throws -> URL {
      let u = work.appendingPathComponent(name)
      try fm.createDirectory(at: u.appendingPathComponent("Contents"), withIntermediateDirectories: true)
      try text.write(to: u.appendingPathComponent("Contents/v.txt"), atomically: true, encoding: .utf8)
      return u
    }
    func read(_ u: URL) -> String? { try? String(contentsOf: u.appendingPathComponent("Contents/v.txt"), encoding: .utf8) }
    setenv("DUFA_NO_OPEN", "1", 1)

    let target = try makeApp("Target.app", "old"), new = try makeApp("New.app", "new")
    let waiter = Process(); waiter.executableURL = URL(fileURLWithPath: "/bin/sleep"); waiter.arguments = ["1"]; try waiter.run()
    let s1 = try launchSwap(pid: waiter.processIdentifier, new: new, target: target, backup: work.appendingPathComponent("old.app"))
    usleep(300_000)
    check(read(target) == "old", "앱이 꺼지기 전에는 바꾸지 않는다")
    s1.waitUntilExit()
    check(read(target) == "new", "앱이 꺼지면 새 앱으로 바뀐다")
    check(!fm.fileExists(atPath: work.appendingPathComponent("old.app").path), "옮겨 둔 옛 앱은 지운다")

    let t2 = try makeApp("Keep.app", "keep")
    let s2 = try launchSwap(pid: 999_999, new: work.appendingPathComponent("Missing.app"), target: t2, backup: work.appendingPathComponent("old2.app"))
    s2.waitUntilExit()
    check(s2.terminationStatus != 0 && read(t2) == "keep", "새 앱이 없으면 원래 앱 그대로")

    let s3 = try launchSwap(pid: 999_999, new: new, target: work, backup: work.appendingPathComponent("old3.app"))
    s3.waitUntilExit()
    check(s3.terminationStatus != 0 && fm.fileExists(atPath: work.path), ".app 이 아닌 경로는 건드리지 않는다")

    // 실제 zip: 보통 zip 은 통과, 심볼릭 링크가 든 zip 은 거부
    let zdir = work.appendingPathComponent("zip")
    try fm.createDirectory(at: zdir.appendingPathComponent("plain.app/Contents"), withIntermediateDirectories: true)
    try "x".write(to: zdir.appendingPathComponent("plain.app/Contents/a.txt"), atomically: true, encoding: .utf8)
    try runTool("/usr/bin/ditto", ["-c", "-k", "--keepParent", zdir.appendingPathComponent("plain.app").path, zdir.appendingPathComponent("plain.zip").path])
    check(!throwsError { try checkZipSafe(zdir.appendingPathComponent("plain.zip")) }, "보통 zip 은 풀어도 된다")
    try fm.createDirectory(at: zdir.appendingPathComponent("link.app/Contents"), withIntermediateDirectories: true)
    try fm.createSymbolicLink(atPath: zdir.appendingPathComponent("link.app/Contents/home").path, withDestinationPath: NSHomeDirectory())
    try runTool("/usr/bin/ditto", ["-c", "-k", "--keepParent", zdir.appendingPathComponent("link.app").path, zdir.appendingPathComponent("link.zip").path])
    check(throwsError { try checkZipSafe(zdir.appendingPathComponent("link.zip")) }, "심볼릭 링크가 든 zip 거부")

    print("\n\(passed)개 통과, \(failed)개 실패")
    exit(failed == 0 ? 0 : 1)
  }
}
