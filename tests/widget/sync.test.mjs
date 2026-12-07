// 위젯 동기화 순수 함수 시험. widget/index.html 의 @sync 블록을 꺼내 돌린다.
// 실행: TZ=Asia/Seoul node --test tests/widget/*.test.mjs
import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { createHash } from "node:crypto";

const html = readFileSync(new URL("../../widget/index.html", import.meta.url), "utf8");
const block = html.match(/\/\/ @sync-start\n([\s\S]*?)\/\/ @sync-end/)?.[1];
assert.ok(block, "widget/index.html 에 @sync 블록이 없어요");
const F = new Function(`${block}; return { pickSettings, applySettings, validWork, uuid, isoMs, toRow, mergeRows, forAccount, sha256, b64url, parseCallback };`)();

const e = (id, ml, t) => ({ id, ml, t });
const T = Date.parse("2026-12-07T01:00:00Z");

test("서버 줄을 합친다: 새 기록은 더하고, 같은 id 는 바꾸고, deleted 는 뺀다", () => {
  const log = { "2026-12-07": [e("a", 250, T), e("b", 250, T + 60e3)] };
  const out = F.mergeRows(log, [
    { id: "b", day: "2026-12-07", t: new Date(T + 60e3).toISOString(), ml: 500, deleted: false },
    { id: "a", day: "2026-12-07", t: new Date(T).toISOString(), ml: 250, deleted: true },
    { id: "c", day: "2026-12-07", t: "2026-12-07T00:30:00.123456+00:00", ml: 125, deleted: false }
  ]);
  assert.deepEqual(out["2026-12-07"].map(x => [x.id, x.ml]), [["c", 125], ["b", 500]]);   // 시각 순
  assert.equal(log["2026-12-07"].length, 2, "원래 기록은 바꾸지 않는다");
});

test("같은 줄을 두 번 합쳐도 결과가 같다", () => {
  const rows = [{ id: "x", day: "2026-12-06", t: new Date(T).toISOString(), ml: 250, deleted: false }];
  const once = F.mergeRows({}, rows);
  assert.deepEqual(F.mergeRows(once, rows), once);
});

test("아직 안 올린 로컬 변경은 서버 줄로 덮지 않는다 (되돌리기 뒤 받기)", () => {
  const out = F.mergeRows({ "2026-12-07": [] }, [{ id: "a", day: "2026-12-07", t: new Date(T).toISOString(), ml: 250, deleted: false }], { a: { deleted: true } });
  assert.deepEqual(out["2026-12-07"], []);
});

test("계정을 바꿔 로그인하면 다른 계정 기록은 빼고, 이 계정 것 · 로그아웃 중 기록만 올린다", () => {
  const got = F.mergeRows({}, [{ id: "a1", day: "2026-12-07", t: new Date(T).toISOString(), ml: 250, deleted: false }], {}, "A");
  assert.equal(got["2026-12-07"][0].u, "A", "받은 기록에 계정을 남긴다");
  const log = { "2026-12-07": [...got["2026-12-07"], e("off", 125, T + 1)], "2026-12-06": [{ ...e("a2", 250, T - 864e5), u: "A" }] };
  const asB = F.forAccount(log, "B");
  assert.deepEqual(Object.keys(asB.log), ["2026-12-07"], "A 기록만 있던 날은 비운다");
  assert.deepEqual(asB.mine.map(([k, x]) => [k, x.id]), [["2026-12-07", "off"]]);
  const asA = F.forAccount(log, "A");
  assert.deepEqual(asA.mine.map(([, x]) => x.id).sort(), ["a1", "a2", "off"]);
  assert.equal(log["2026-12-06"].length, 1, "원래 기록은 바꾸지 않는다");
});

test("설정은 범위 안 숫자만 받고, 기기별 설정(스킨 · 모드)은 맞추지 않는다", () => {
  const s = { goal: 2000, cup: 250, every: 60, from: 10, to: 19, workH: 8, lunchH: 1, skin: "night" };
  F.applySettings(s, { goal: 2500, cup: "999", every: 9999, workH: 7.5, lunchH: 0, skin: "white" });
  assert.deepEqual([s.goal, s.cup, s.every, s.workH, s.lunchH, s.skin], [2500, 250, 60, 7.5, 0, "night"]);
  assert.deepEqual(Object.keys(F.pickSettings(s)).sort(), ["cup", "every", "from", "goal", "lunchH", "to", "workH"]);
});

test("출근 기록 검사", () => {
  assert.deepEqual(F.validWork({ in: T, told: 1, x: 1 }), { in: T, told: true, soon: false, ext: 0, out: null });
  // 퇴근 · 야근(#23): 퇴근은 출근 뒤 시각만, 야근 미룸은 0~24시간만 받는다
  assert.deepEqual(F.validWork({ in: T, out: T + 5, ext: 3600000, soon: 1 }), { in: T, told: false, soon: true, ext: 3600000, out: T + 5 });
  assert.deepEqual(F.validWork({ in: T, out: T - 5, ext: 99 * 3600000 }), { in: T, told: false, soon: false, ext: 0, out: null });
  assert.equal(F.validWork({ in: "x" }), null);
  assert.equal(F.validWork(null), null);
});

test("SHA-256 은 node 결과와 같다 (로그인 PKCE)", () => {
  for (const s of ["", "abc", "a".repeat(55), "a".repeat(56), "a".repeat(64), "한글 검증값 " + "x".repeat(200)]) {
    const b = new TextEncoder().encode(s);
    assert.equal(Buffer.from(F.sha256(b)).toString("hex"), createHash("sha256").update(b).digest("hex"), JSON.stringify(s.slice(0, 10)));
  }
  assert.equal(F.b64url(F.sha256(new TextEncoder().encode("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))), "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM");   // RFC 7636 부록 B
});

test("돌아온 주소에서 code · 오류를 읽는다", () => {
  assert.deepEqual(F.parseCallback("dufa-auth://callback?code=abc123"), { code: "abc123", error: null });
  assert.deepEqual(F.parseCallback("dufa-auth://callback#error=access_denied&error_description=user+denied"), { code: null, error: "user denied" });
});

test("서버 시각(마이크로초) 읽기 · uuid 모양 · 줄 만들기", () => {
  assert.equal(F.isoMs("2026-12-07T01:00:00.123456+00:00"), T + 123);
  assert.match(F.uuid(), /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/);
  assert.deepEqual(F.toRow("2026-12-07", e("a", 250, T), true), { id: "a", day: "2026-12-07", t: "2026-12-07T01:00:00.000Z", ml: 250, deleted: true });
});
