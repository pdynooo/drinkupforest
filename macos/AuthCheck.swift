import Foundation

// 로그인 창으로 열어도 되는 주소: 이 앱의 Supabase 로그인(구글) 주소만. 시험: test/UpdaterTests.swift
let AUTH_HOST = "yxnkzkbujfktunlwuqca.supabase.co"
let AUTH_SCHEME = "dufa-auth"

func authURLAllowed(_ url: URL) -> Bool {
  guard url.scheme == "https", url.host == AUTH_HOST, url.path == "/auth/v1/authorize",
        let q = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems else { return false }
  let redirect = q.first { $0.name == "redirect_to" }?.value ?? ""
  return redirect.hasPrefix(AUTH_SCHEME + "://")
}
