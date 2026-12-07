import Foundation

// 로그인 창으로 열어도 되는 주소: 이 앱의 Supabase 로그인(구글) 주소만. 시험: test/UpdaterTests.swift
let AUTH_HOST = "yxnkzkbujfktunlwuqca.supabase.co"
let AUTH_SCHEME = "dufa-auth"

func authURLAllowed(_ url: URL) -> Bool {
  guard url.scheme == "https", url.host == AUTH_HOST, url.path == "/auth/v1/authorize",
        let q = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems else { return false }
  let redirect = q.first { $0.name == "redirect_to" }?.value ?? ""
  // 구글 로그인만, 기본 정보(이메일 · 프로필)만: 바뀐 화면이 메일 같은 더 넓은 권한을 달라고 하지 못하게 scopes 는 받지 않는다
  let provider = q.filter { $0.name == "provider" }.map { $0.value ?? "" }
  return redirect.hasPrefix(AUTH_SCHEME + "://") && provider == ["google"] && !q.contains { $0.name == "scopes" }
}
