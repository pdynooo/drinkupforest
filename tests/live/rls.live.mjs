// 실제 Supabase 에 붙어 보는 권한 시험(CI 에서는 돌지 않음). 시험 계정 dufa-test-a/b@dufa.test 가 있어야 한다.
// 실행: DUFA_TEST_PW=<시험 계정 비밀번호> node --test tests/live/rls.live.mjs
import { test } from "node:test";
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";

const SB = "https://yxnkzkbujfktunlwuqca.supabase.co", KEY = "sb_publishable_rZN2QjzSA6xxfIFUE_d_Jw_G6iEvlTz";   // 공개용 publishable 키(권한은 RLS). gitleaks:allow
const PW = process.env.DUFA_TEST_PW;
const login = async who => {
  const r = await fetch(`${SB}/auth/v1/token?grant_type=password`, { method: "POST", headers: { apikey: KEY, "Content-Type": "application/json" }, body: JSON.stringify({ email: `dufa-test-${who}@dufa.test`, password: PW }) });
  assert.equal(r.status, 200, `${who} 로그인`); return (await r.json()).access_token;
};
const rest = (tok, path, opt = {}) => fetch(`${SB}/rest/v1/${path}`, { ...opt, headers: { apikey: KEY, ...(tok ? { Authorization: `Bearer ${tok}` } : {}), "Content-Type": "application/json", ...opt.headers } });

test("권한: 본인 기록만 보이고, 남의 기록은 읽거나 바꿀 수 없다", { skip: !PW && "DUFA_TEST_PW 없음" }, async () => {
  const [a, b] = await Promise.all([login("a"), login("b")]);
  const id = randomUUID(), row = { id, day: "2026-12-07", t: new Date().toISOString(), ml: 250, deleted: false };
  let r = await rest(a, "drinks?on_conflict=id", { method: "POST", headers: { Prefer: "resolution=merge-duplicates,return=minimal" }, body: JSON.stringify([row]) });
  assert.equal(r.status, 201, "a 가 올리기");
  r = await rest(a, "drinks?on_conflict=id", { method: "POST", headers: { Prefer: "resolution=merge-duplicates,return=minimal" }, body: JSON.stringify([row]) });
  assert.ok([200, 201].includes(r.status), `같은 기록 두 번 올려도 됨 (${r.status})`);
  assert.equal((await (await rest(a, `drinks?id=eq.${id}&select=id`)).json()).length, 1, "a 는 보인다");
  assert.equal((await (await rest(b, `drinks?id=eq.${id}&select=id`)).json()).length, 0, "b 는 안 보인다");
  r = await rest(b, "drinks?on_conflict=id", { method: "POST", headers: { Prefer: "resolution=merge-duplicates,return=minimal" }, body: JSON.stringify([{ ...row, ml: 1 }]) });
  assert.ok(r.status >= 400, `b 가 a 기록 덮어쓰기 거부 (${r.status})`);
  r = await rest(b, `drinks?id=eq.${id}`, { method: "PATCH", body: JSON.stringify({ deleted: true }) });
  assert.equal((await (await rest(a, `drinks?id=eq.${id}&select=deleted,ml`)).json())[0].deleted, false, "b 의 고치기는 a 기록에 닿지 않는다");
  r = await rest(null, "drinks?select=id");
  assert.ok(r.status >= 400 || (await r.json()).length === 0, "로그인 안 하면 못 읽는다");
  r = await rest(b, "drinks?on_conflict=id", { method: "POST", headers: { Prefer: "return=minimal" }, body: JSON.stringify([{ ...row, id: randomUUID(), user_id: "00000000-0000-0000-0000-000000000000" }]) });
  assert.ok(r.status >= 400, "남의 user_id 로 넣기 거부");
  r = await rest(a, `drinks?id=eq.${id}`, { method: "DELETE" });
  assert.equal((await (await rest(a, `drinks?id=eq.${id}&select=id`)).json()).length, 1, "줄 지우기는 막혀 있다(deleted 표시로만)");
  await rest(a, `drinks?id=eq.${id}`, { method: "PATCH", body: JSON.stringify({ deleted: true }) });
});

test("설정: 사용자당 한 줄, 남의 설정은 안 보인다", { skip: !PW && "DUFA_TEST_PW 없음" }, async () => {
  const [a, b] = await Promise.all([login("a"), login("b")]);
  for (const goal of [2000, 2100]) {
    const r = await rest(a, "settings?on_conflict=user_id", { method: "POST", headers: { Prefer: "resolution=merge-duplicates,return=representation" }, body: JSON.stringify({ data: { goal }, work: null }) });
    assert.ok([200, 201].includes(r.status)); assert.equal((await r.json())[0].data.goal, goal);
  }
  assert.equal((await (await rest(a, "settings?select=data")).json()).length, 1, "a 설정 한 줄");
  const bs = await (await rest(b, "settings?select=data")).json();
  assert.ok(bs.every(x => x.data.goal !== 2100), "b 에게 a 설정이 안 보인다");
  const r = await rest(a, "settings?on_conflict=user_id", { method: "POST", headers: { Prefer: "resolution=merge-duplicates" }, body: JSON.stringify({ data: { x: "y".repeat(5000) } }) });
  assert.ok(r.status >= 400, "너무 큰 설정 거부");
});
