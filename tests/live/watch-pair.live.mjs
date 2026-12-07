// 워치 연결 코드(supabase/functions/watch-pair) 실제 시험. CI 에서는 돌지 않는다.
// 실행: DUFA_TEST_PW=<시험 계정 비밀번호> node --test tests/live/watch-pair.live.mjs
import { test } from "node:test";
import assert from "node:assert/strict";

const SB = "https://yxnkzkbujfktunlwuqca.supabase.co", KEY = "sb_publishable_rZN2QjzSA6xxfIFUE_d_Jw_G6iEvlTz";   // 공개용 publishable 키(권한은 RLS). gitleaks:allow
const PW = process.env.DUFA_TEST_PW;
const login = async who => {
  const r = await fetch(`${SB}/auth/v1/token?grant_type=password`, { method: "POST", headers: { apikey: KEY, "Content-Type": "application/json" }, body: JSON.stringify({ email: `dufa-test-${who}@dufa.test`, password: PW }) });
  assert.equal(r.status, 200, `${who} 로그인`); const j = await r.json(); return { tok: j.access_token, uid: j.user.id };
};
const fn = async (body, tok = KEY) => {
  const r = await fetch(`${SB}/functions/v1/watch-pair`, { method: "POST", headers: { apikey: KEY, Authorization: `Bearer ${tok}`, "Content-Type": "application/json" }, body: JSON.stringify(body) });
  return { status: r.status, j: await r.json().catch(() => ({})) };
};

test("워치 연결: 코드 받기 → 폰이 연결 → 워치가 그 계정 세션을 한 번만 받는다", { skip: !PW && "DUFA_TEST_PW 없음" }, async () => {
  const A = await login("a");
  const s = await fn({ action: "start" });
  assert.equal(s.status, 200); assert.match(s.j.code, /^\d{6}$/); assert.ok(s.j.secret.length >= 40);
  assert.deepEqual((await fn({ action: "poll", secret: s.j.secret })).j, { waiting: true }, "연결 전에는 기다림");
  assert.equal((await fn({ action: "claim", code: s.j.code })).status, 401, "로그인 안 한 claim 거절");
  assert.equal((await fn({ action: "claim", code: s.j.code }, A.tok)).status, 200, "폰(a)이 연결");
  assert.equal((await fn({ action: "claim", code: s.j.code }, A.tok)).status, 404, "같은 코드 두 번 연결 거절");
  const p = await fn({ action: "poll", secret: s.j.secret });
  assert.equal(p.status, 200); assert.equal(p.j.user.id, A.uid, "워치는 a 계정 세션"); assert.ok(p.j.access_token && p.j.refresh_token);
  assert.equal((await fn({ action: "poll", secret: s.j.secret })).status, 410, "세션은 한 번만");
  // 워치 세션으로 a 기록을 읽을 수 있다
  const r = await fetch(`${SB}/rest/v1/settings?select=user_id`, { headers: { apikey: KEY, Authorization: `Bearer ${p.j.access_token}` } });
  assert.equal(r.status, 200);
  await fetch(`${SB}/auth/v1/logout?scope=local`, { method: "POST", headers: { apikey: KEY, Authorization: `Bearer ${p.j.access_token}` } });
});

test("워치 연결: 틀린 secret · 틀린 코드 모양은 거절", { skip: !PW && "DUFA_TEST_PW 없음" }, async () => {
  const B = await login("b");
  assert.equal((await fn({ action: "poll", secret: "x".repeat(43) })).status, 410);
  assert.equal((await fn({ action: "poll", secret: "short" })).status, 400);
  assert.equal((await fn({ action: "claim", code: "12ab56" }, B.tok)).status, 400);
  assert.equal((await fn({ action: "nope" })).status, 400);
});
