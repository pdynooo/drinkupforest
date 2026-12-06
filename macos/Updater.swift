// 앱 업데이트에 쓰는 순수한 부분: 버전 비교 · 서명 확인 · 앱 바꿔 끼우기.
// main.swift 와 같이 빌드하고, test/UpdaterTests.swift 가 따로 시험한다(앱 상태에 기대지 않는다).
import Foundation
import Security

/// a가 b보다 낮은 버전인가 ("2.1.1" < "2.2.0")
func older(_ a: String, _ b: String) -> Bool {
  let x = a.split(separator: ".").map { Int($0) ?? 0 }, y = b.split(separator: ".").map { Int($0) ?? 0 }
  for i in 0..<3 {
    let p = i < x.count ? x[i] : 0, q = i < y.count ? y[i] : 0
    if p != q { return p < q }
  }
  return false
}

/// 릴리스 태그("v2.2.0")에서 버전("2.2.0")
func versionOf(tag: String) -> String { tag.hasPrefix("v") ? String(tag.dropFirst()) : tag }

func updateError(_ s: String) -> NSError { NSError(domain: "update", code: 0, userInfo: [NSLocalizedDescriptionKey: s]) }

/// 앱을 서명한 개발자의 Team ID. ad-hoc 서명(개발용 빌드)이면 nil.
func signingTeam(_ app: URL) -> String? {
  var sc: SecStaticCode?
  guard SecStaticCodeCreateWithPath(app as CFURL, [], &sc) == errSecSuccess, let code = sc else { return nil }
  var info: CFDictionary?
  guard SecCodeCopySigningInformation(code, SecCSFlags(rawValue: kSecCSSigningInformation), &info) == errSecSuccess else { return nil }
  return (info as? [String: Any])?[kSecCodeInfoTeamIdentifier as String] as? String
}

/// 내려받은 앱이 Apple 인증서 체인 · 같은 Team ID · 같은 번들 ID로 온전히 서명됐고 버전이 맞는지 본다. 아니면 던진다.
func verifyUpdate(_ app: URL, team: String, identifier: String, version: String) throws {
  var sc: SecStaticCode?, req: SecRequirement?
  let text = "anchor apple generic and identifier \"\(identifier)\" and certificate leaf[subject.OU] = \"\(team)\""
  guard SecStaticCodeCreateWithPath(app as CFURL, [], &sc) == errSecSuccess, let code = sc,
        SecRequirementCreateWithString(text as CFString, [], &req) == errSecSuccess, let r = req
  else { throw updateError("서명을 읽지 못했어요") }
  let flags = SecCSFlags(rawValue: kSecCSCheckAllArchitectures | kSecCSStrictValidate | kSecCSCheckNestedCode)
  let st = SecStaticCodeCheckValidity(code, flags, r)
  guard st == errSecSuccess else { throw updateError("서명이 맞지 않아요 (\(st))") }
  let v = Bundle(url: app)?.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String
  guard v == version else { throw updateError("버전이 맞지 않아요 (\(v ?? "?"))") }
}

/// 앱이 꺼지길 기다렸다가 target(.app)을 new로 바꾸고 다시 연다. 복사가 실패하면 원래 앱을 되돌린다.
/// 인자: $1 기다릴 pid · $2 새 앱 · $3 바꿀 앱 · $4 잠시 옮겨 둘 자리
let SWAP_SCRIPT = """
pid=$1 new=$2 target=$3 backup=$4
case "$target" in *.app) ;; *) exit 1 ;; esac
case "$backup" in *.app) ;; *) exit 1 ;; esac
[ -d "$new" ] || exit 1
while kill -0 "$pid" 2>/dev/null; do sleep 0.2; done
rm -rf "$backup"
if mv "$target" "$backup"; then
  if ditto "$new" "$target"; then rm -rf "$backup"; else rm -rf "$target"; mv "$backup" "$target"; fi
fi
[ -n "$DUFA_NO_OPEN" ] || open "$target"
"""

/// 바꿔 끼우는 스크립트를 따로 띄운다(앱이 꺼져도 계속 돈다). 부른 쪽이 곧바로 앱을 끈다.
func launchSwap(pid: Int32, new: URL, target: URL, backup: URL) throws -> Process {
  let p = Process()
  p.executableURL = URL(fileURLWithPath: "/bin/sh")
  p.arguments = ["-c", SWAP_SCRIPT, "swap", String(pid), new.path, target.path, backup.path]
  try p.run()
  return p
}

/// 명령을 돌려 표준 출력을 돌려준다. 실패하면 던진다
@discardableResult
func runTool(_ path: String, _ args: [String]) throws -> String {
  let p = Process(), out = Pipe()
  p.executableURL = URL(fileURLWithPath: path)
  p.arguments = args
  p.standardOutput = out
  try p.run()
  let d = out.fileHandleForReading.readDataToEndOfFile()   // 다 읽고 나서 기다린다(출력이 크면 막히지 않게)
  p.waitUntilExit()
  guard p.terminationStatus == 0 else { throw updateError("\(path) 실패 (\(p.terminationStatus))") }
  return String(decoding: d, as: UTF8.self)
}

/// zip 항목 이름이 풀 폴더 안에만 머무는지(절대 경로 · ".." 금지)
func zipNamesSafe(_ names: [String]) -> Bool {
  !names.isEmpty && names.allSatisfy { n in !n.hasPrefix("/") && !n.split(separator: "/").contains("..") }
}

/// 풀기 전에 zip 을 본다. 서명 확인은 푼 뒤에 하므로, 폴더 밖에 쓸 수 있는 항목(절대 경로 · ".." · 심볼릭 링크)이
/// 있으면 풀지 않는다. 우리 앱 zip 에는 심볼릭 링크가 없다.
func checkZipSafe(_ file: URL) throws {
  let names = try runTool("/usr/bin/zipinfo", ["-1", file.path]).split(separator: "\n").map(String.init)
  guard zipNamesSafe(names) else { throw updateError("zip 안 경로가 이상해요") }
  let long = try runTool("/usr/bin/zipinfo", [file.path])
  guard !long.split(separator: "\n").contains(where: { $0.hasPrefix("l") }) else { throw updateError("zip 안에 링크가 있어요") }
}
