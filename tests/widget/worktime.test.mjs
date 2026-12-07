// 위젯 출퇴근 계산 시험. widget/index.html 의 @worktime 블록을 꺼내 돌린다.
// 실행: TZ=Asia/Seoul node --test tests/widget/
import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";

const html = readFileSync(new URL("../../widget/index.html", import.meta.url), "utf8");
const block = html.match(/\/\/ @worktime-start\n([\s\S]*?)\/\/ @worktime-end/)?.[1];
assert.ok(block, "widget/index.html 에 @worktime 블록이 없어요");
const dayKey = (d = new Date()) => `${d.getFullYear()}-${String(d.getMonth()+1).padStart(2,"0")}-${String(d.getDate()).padStart(2,"0")}`;
const { HOUR, shiftMs, punchOf, workWindow, offDue, soonDue, overtimeMs, withOvertime, planOut } =
  new Function("dayKey", `${block}; return { HOUR, shiftMs, punchOf, workWindow, offDue, soonDue, overtimeMs, withOvertime, planOut };`)(dayKey);

const at = (d, h, m = 0) => new Date(2026, 11, d, h, m).getTime();   // 2026-12-d h:m (로컬 시간)
const base = { from: 10, to: 19, workH: 8, lunchH: 1, work: null };

test("출근 계산: 09:12 출근 → 근무 8 + 점심 1 = 18:12 퇴근", () => {
  const s = { ...base, work: { in: at(7, 9, 12) } };
  assert.equal(punchOf(s, at(7, 12)).out, at(7, 18, 12));
});

test("근무 · 점심 시간을 바꾸면 퇴근 시각이 따라 바뀐다 (점심 0 허용)", () => {
  assert.equal(shiftMs({ workH: 7.5, lunchH: 0 }), 7.5 * HOUR);
  assert.equal(shiftMs({ workH: 8, lunchH: 1.5 }), 9.5 * HOUR);
  assert.equal(shiftMs({}), 9 * HOUR);   // 예전 설정(값 없음)은 9시간
});

test("업무 시간 = 출근 기록 (출근한 날)", () => {
  const s = { ...base, work: { in: at(7, 8, 30) } };
  assert.deepEqual(workWindow(s, at(7, 11)), { from: at(7, 8, 30), to: at(7, 17, 30), punched: true });
});

test("출근을 안 누른 날은 기본 업무 시간", () => {
  assert.deepEqual(workWindow(base, at(7, 11)), { from: at(7, 10), to: at(7, 19), punched: false });
});

test("날짜가 바뀌면 출근 기록이 비워진다", () => {
  const s = { ...base, work: { in: at(7, 9) } };
  assert.equal(punchOf(s, at(8, 9)), null);
  assert.equal(workWindow(s, at(8, 11)).punched, false);
});

test("밤샘: 22:00 출근은 다음 날 07:00 퇴근까지 유효하고, 그 뒤에 비워진다", () => {
  const s = { ...base, work: { in: at(7, 22) } };
  assert.equal(punchOf(s, at(8, 3)).out, at(8, 7));
  assert.equal(punchOf(s, at(8, 7, 1)), null);
});

test("퇴근 알림 한 번: 퇴근 시각 전엔 안 가고, 지나면 가고, 보낸 뒤엔 다시 안 간다", () => {
  const s = { ...base, work: { in: at(7, 9), told: false } };
  assert.equal(offDue(s, at(7, 17, 59)), false);
  assert.equal(offDue(s, at(7, 18)), true);
  s.work.told = true;
  assert.equal(offDue(s, at(7, 18, 1)), false);
});

test("취소하면 알림 없음 · 3시간 넘게 지난 퇴근은 알리지 않음", () => {
  assert.equal(offDue({ ...base, work: null }, at(7, 18)), false);
  assert.equal(offDue({ ...base, work: { in: at(7, 9), told: false } }, at(7, 21, 1)), false);
});

// ---------- 퇴근 · 야근 (#23) ----------
test("퇴근을 누르면 업무 시간이 그때 끝나고 퇴근 알림이 오지 않는다", () => {
  const s = { ...base, work: { in: at(7, 9), out: at(7, 16, 30) } };
  assert.deepEqual(workWindow(s, at(7, 17)), { from: at(7, 9), to: at(7, 16, 30), punched: true });
  assert.equal(punchOf(s, at(7, 20)).done, true);
  assert.equal(offDue(s, at(7, 18)), false);
  assert.equal(soonDue(s, at(7, 17, 55)), false);
  assert.equal(overtimeMs(s, at(7, 20)), 0);
});

test("10분 전 알림: 17:50 ~ 18:00 사이 한 번, 정각부터는 퇴근 알림", () => {
  const s = { ...base, work: { in: at(7, 9) } };
  assert.equal(soonDue(s, at(7, 17, 49)), false);
  assert.equal(soonDue(s, at(7, 17, 50)), true);
  assert.equal(soonDue(s, at(7, 18)), false);
  assert.equal(offDue(s, at(7, 18)), true);
  s.work.soon = true;
  assert.equal(soonDue(s, at(7, 17, 55)), false);
});

test("야근: 누를 때마다 1시간 미루고, 미룬 시각에 다시 묻는다(10분 전은 다시 안 묻는다)", () => {
  const s = { ...base, work: { in: at(7, 9), told: true, soon: true } };
  s.work = withOvertime(s, at(7, 18, 5));          // 정각 알림 뒤 18:05 에 야근 → 19:05
  assert.equal(planOut(s, s.work), at(7, 19, 5));
  assert.equal(offDue(s, at(7, 19, 4)), false);
  assert.equal(soonDue(s, at(7, 18, 58)), false);
  assert.equal(offDue(s, at(7, 19, 5)), true);
  s.work = withOvertime(s, at(7, 18, 30));          // 미룬 시각 전에 또 누르면 그 시각에서 1시간
  assert.equal(planOut(s, s.work), at(7, 20, 5));
  assert.equal(workWindow(s, at(7, 19, 30)).to, at(7, 20, 5));
});

test("10분 전에 야근을 누르면 예정 시각에서 1시간 미룬다", () => {
  const s = { ...base, work: { in: at(7, 9), soon: true } };
  s.work = withOvertime(s, at(7, 17, 52));
  assert.equal(planOut(s, s.work), at(7, 19));
});

test("야근 시간 = 근무 + 점심이 끝난 뒤로 일한 만큼", () => {
  const s = { ...base, work: { in: at(7, 9), ext: 2 * HOUR, out: at(7, 19, 40) } };
  assert.equal(overtimeMs(s, at(7, 23)), HOUR + 40 * 60000);
  assert.equal(overtimeMs({ ...base, work: { in: at(7, 9) } }, at(7, 18, 30)), 30 * 60000);
});

test("밤샘 뒤 퇴근: 다음 날 아침에 퇴근하면 그날 동안 '퇴근함'으로 보인다", () => {
  const s = { ...base, work: { in: at(7, 22), out: at(8, 6, 30) } };
  assert.equal(punchOf(s, at(8, 12)).done, true);
  assert.equal(punchOf(s, at(9, 9)), null);
});
