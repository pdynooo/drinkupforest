// 워치 연결 코드. 설계: docs/안드로이드.md 「워치 연결 코드」
//   워치 start            → { code: 6자리, secret }   (5분 유효, IP 마다 10분에 10번, 살아 있는 코드는 모두 합쳐 1000개까지)
//   폰   claim {code}     + 폰 로그인 토큰 → 그 코드에 내 계정을 묶는다(10분에 10번까지)
//   워치 poll {secret}    → 묶였으면 그 계정의 새 세션(access · refresh). 한 번만 받는다
// 표 watch_pairs · watch_pair_tries · watch_pair_starts 는 RLS 로 막혀 있고 이 함수(service role)만 쓴다.
// 게이트웨이 JWT 검사는 끈다(워치는 로그인 전이라 토큰이 없다). claim 은 아래에서 직접 토큰을 검사한다.
import { createClient } from "npm:@supabase/supabase-js@2.49.1";

const URL = Deno.env.get("SUPABASE_URL")!;
const SERVICE = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
const ANON = Deno.env.get("SUPABASE_ANON_KEY")!;
const admin = createClient(URL, SERVICE, { auth: { persistSession: false, autoRefreshToken: false } });

const TTL_MS = 5 * 60 * 1000;
const TRIES = 10, TRY_WINDOW_MS = 10 * 60 * 1000;
// 코드를 대량으로 쥐어 두고 남의 잘못 넣은 코드를 기다리는 것을 막는다(보안 리뷰 2026-12-07)
const STARTS_PER_IP = 10, MAX_ACTIVE = 1000;

const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
const b64url = (b: Uint8Array) => btoa(String.fromCharCode(...b)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
async function sha256(t: string) {
  const d = new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(t)));
  return [...d].map((x) => x.toString(16).padStart(2, "0")).join("");
}
function sixDigits() {
  // 나머지 치우침이 없게 4294000000 이상은 버린다
  const a = new Uint32Array(1);
  do crypto.getRandomValues(a); while (a[0] >= 4294000000);
  return String(a[0] % 1000000).padStart(6, "0");
}

async function start(req: Request) {
  const now = Date.now();
  const nowIso = new Date(now).toISOString(), windowIso = new Date(now - TRY_WINDOW_MS).toISOString();
  await admin.from("watch_pairs").delete().lt("expires_at", nowIso);
  await admin.from("watch_pair_tries").delete().lt("at", windowIso);
  await admin.from("watch_pair_starts").delete().lt("at", windowIso);
  // 먼저 기록하고 센다(동시에 여러 번 불러도 넘지 못하게)
  const ip = (req.headers.get("x-forwarded-for") || "").split(",")[0].trim() || "unknown";
  const ip_hash = await sha256("dufa-watch:" + ip);
  await admin.from("watch_pair_starts").insert({ ip_hash });
  const { count: mine } = await admin.from("watch_pair_starts").select("*", { count: "exact", head: true }).eq("ip_hash", ip_hash).gte("at", windowIso);
  if ((mine ?? 0) > STARTS_PER_IP) return json({ error: "너무 많이 시도했어요. 10분 뒤 다시 해 주세요" }, 429);
  const { count: active } = await admin.from("watch_pairs").select("*", { count: "exact", head: true }).gt("expires_at", nowIso);
  if ((active ?? 0) >= MAX_ACTIVE) return json({ error: "잠시 뒤 다시 해 주세요" }, 503);
  const secret = b64url(crypto.getRandomValues(new Uint8Array(32)));
  const secret_hash = await sha256(secret);
  for (let i = 0; i < 5; i++) {
    const code = sixDigits();
    const { error } = await admin.from("watch_pairs").insert({ code, secret_hash, expires_at: new Date(now + TTL_MS).toISOString() });
    if (!error) return json({ code, secret, expires_in: TTL_MS / 1000 });
  }
  return json({ error: "잠시 뒤 다시 해 주세요" }, 503);
}

async function claim(req: Request, code: unknown) {
  const tok = (req.headers.get("Authorization") || "").replace(/^Bearer\s+/i, "");
  const { data: u, error } = await admin.auth.getUser(tok);
  if (error || !u?.user) return json({ error: "로그인이 필요해요" }, 401);
  // 먼저 기록하고 센다(동시 요청으로 횟수 제한을 넘지 못하게)
  await admin.from("watch_pair_tries").insert({ user_id: u.user.id });
  const since = new Date(Date.now() - TRY_WINDOW_MS).toISOString();
  const { count } = await admin.from("watch_pair_tries").select("*", { count: "exact", head: true }).eq("user_id", u.user.id).gte("at", since);
  if ((count ?? 0) > TRIES) return json({ error: "너무 많이 시도했어요. 10분 뒤 다시 해 주세요" }, 429);
  if (typeof code !== "string" || !/^\d{6}$/.test(code)) return json({ error: "숫자 6자리를 넣어 주세요" }, 400);
  const { data } = await admin.from("watch_pairs").update({ user_id: u.user.id })
    .eq("code", code).is("user_id", null).gt("expires_at", new Date().toISOString()).select("code");
  if (!data?.length) return json({ error: "코드가 맞지 않거나 시간이 지났어요. 워치에서 새 코드를 받아 주세요" }, 404);
  return json({ ok: true });
}

async function poll(secret: unknown) {
  if (typeof secret !== "string" || secret.length < 40) return json({ error: "잘못된 요청이에요" }, 400);
  const h = await sha256(secret);
  const { data: row } = await admin.from("watch_pairs").select("user_id,expires_at").eq("secret_hash", h).maybeSingle();
  if (!row || new Date(row.expires_at).getTime() < Date.now()) return json({ error: "코드 시간이 지났어요. 새 코드를 받아 주세요" }, 410);
  if (!row.user_id) return json({ waiting: true });
  // 한 번만: 지우기에 성공한 요청만 세션을 받는다
  const { data: del } = await admin.from("watch_pairs").delete().eq("secret_hash", h).not("user_id", "is", null).select("user_id");
  if (!del?.length) return json({ error: "이미 쓴 코드예요" }, 410);
  const { data: usr } = await admin.auth.admin.getUserById(del[0].user_id);
  const email = usr?.user?.email;
  if (!email) return json({ error: "이 계정으로는 워치 로그인을 만들 수 없어요" }, 500);
  // 일회용 로그인 토큰을 만들어(메일은 보내지 않는다) 바로 세션으로 바꾼다
  const { data: link, error: le } = await admin.auth.admin.generateLink({ type: "magiclink", email });
  if (le || !link?.properties?.hashed_token) return json({ error: "로그인을 만들지 못했어요" }, 500);
  const r = await fetch(`${URL}/auth/v1/verify`, {
    method: "POST",
    headers: { apikey: ANON, "Content-Type": "application/json" },
    body: JSON.stringify({ type: "magiclink", token_hash: link.properties.hashed_token }),
  });
  if (!r.ok) return json({ error: "로그인을 만들지 못했어요" }, 500);
  return json(await r.json());
}

Deno.serve(async (req) => {
  if (req.method !== "POST") return json({ error: "POST 만 받아요" }, 405);
  let body: { action?: string; code?: unknown; secret?: unknown };
  try { body = await req.json(); } catch { return json({ error: "잘못된 요청이에요" }, 400); }
  try {
    if (body.action === "start") return await start(req);
    if (body.action === "claim") return await claim(req, body.code);
    if (body.action === "poll") return await poll(body.secret);
    return json({ error: "모르는 요청이에요" }, 400);
  } catch (e) {
    console.error(e);
    return json({ error: "서버 오류예요" }, 500);
  }
});
