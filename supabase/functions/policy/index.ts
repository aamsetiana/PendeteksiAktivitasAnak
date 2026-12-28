// policy — Snapshot aturan untuk satu anak.
// Kontrak: API.md §2.
//
// Dua jenis pemanggil, dan keduanya harus dilayani:
//  1. PERANGKAT ANAK — menarik aturan miliknya sendiri. `child_id` diambil dari
//     klaim token perangkat; TIDAK boleh memilih anak lain.
//  2. ORANG TUA — membaca aturan anaknya untuk ditampilkan di tab Aplikasi.
//     Wajib mengirim `child_id`, dan kepemilikan anak diperiksa ke database.
//
// Sebelumnya hanya (1) yang didukung. Aplikasi orang tua memanggil endpoint ini
// dengan `child_id`, sehingga di Supabase nyata selalu dijawab 401 — tab Aplikasi
// hanya tampak berfungsi karena diuji dengan server tiruan.
import { corsHeaders, error, json } from "../_shared/cors.ts";
import { getClaims, serviceClient } from "../_shared/auth.ts";

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "GET") return error(405, "method_not_allowed");

  const claims = await getClaims(req);
  if (!claims) return error(401, "unauthorized");

  const url = new URL(req.url);
  const since = Number(url.searchParams.get("since") ?? "0");
  const diminta = url.searchParams.get("child_id");
  const db = serviceClient();

  // Tentukan anak yang boleh dibaca, berdasarkan jenis sesi.
  let childId: string;
  if (claims.child_id) {
    // Sesi perangkat: hanya anaknya sendiri. Abaikan child_id dari query agar
    // satu perangkat tidak bisa membaca aturan anak lain.
    childId = claims.child_id;
  } else if (claims.sub) {
    // Sesi orang tua: child_id wajib, dan harus miliknya.
    if (!diminta) return error(400, "bad_request", "child_id wajib untuk sesi orang tua");
    const { data: child } = await db
      .from("children")
      .select("id, families!inner(owner_id)")
      .eq("id", diminta)
      .single();
    if (!child || (child as any).families?.owner_id !== claims.sub) {
      return error(403, "forbidden", "Anak bukan milik akun ini");
    }
    childId = diminta;
  } else {
    return error(401, "unauthorized");
  }

  const { data: meta } = await db
    .from("policy_meta").select("version").eq("child_id", childId).maybeSingle();
  const current = meta?.version ?? 1;

  if (since >= current && since > 0) {
    // Tidak ada perubahan → 304 (tanpa body).
    // `since = 0` selalu meminta isi lengkap (dipakai aplikasi orang tua).
    return new Response(null, { status: 304, headers: corsHeaders });
  }

  const [child, dailyLimit, appRules, categoryRules, webRules, webCat, schedules, grants] =
    await Promise.all([
      db.from("children").select("age_profile").eq("id", childId).single(),
      // Batas total semua aplikasi. `maybeSingle` karena barisnya baru ada
      // setelah orang tua pernah menetapkan batas — belum ada berarti `null`.
      db.from("daily_limits").select("daily_limit_min").eq("child_id", childId).maybeSingle(),
      db.from("app_rules").select("*").eq("child_id", childId),
      db.from("category_rules").select("*").eq("child_id", childId),
      db.from("web_rules").select("*").eq("child_id", childId),
      db.from("web_category_policy").select("*").eq("child_id", childId),
      db.from("schedules").select("*").eq("child_id", childId),
      db.from("time_grants").select("target,expires_at").eq("child_id", childId)
        .gt("expires_at", new Date().toISOString()),
    ]);

  return json({
    policy_version: current,
    age_profile: child.data?.age_profile ?? "sd_awal",
    generated_at: new Date().toISOString(),
    // `null` = orang tua belum menetapkan batas total. Klien tidak boleh
    // menggantinya dengan angka bawaan (Larangan L8).
    daily_limit_min: dailyLimit.data?.daily_limit_min ?? null,
    app_rules: appRules.data ?? [],
    category_rules: categoryRules.data ?? [],
    web_rules: webRules.data ?? [],
    web_category_policy: webCat.data ?? [],
    schedules: schedules.data ?? [],
    time_grants: grants.data ?? [],
  });
});
