// policy-daily-limit — Orang tua mengatur batas pemakaian total semua aplikasi.
// Kontrak: API.md §2 (PUT /policy/daily-limit).
//
// Batas ini berlaku untuk GABUNGAN seluruh aplikasi, jadi disimpan di tabel
// sendiri (`daily_limits`) — bukan pada satu baris `app_rules`.
import { corsHeaders, error, json } from "../_shared/cors.ts";
import { getClaims, serviceClient } from "../_shared/auth.ts";

// Sama dengan batas per aplikasi (24 jam). Nilai di luar itu pasti salah ketik
// dan akan mengunci HP anak sepanjang hari.
const MAX_LIMIT_MIN = 1440;

type Body = { daily_limit_min?: number | null };

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "PUT") return error(405, "method_not_allowed");

  const claims = await getClaims(req);
  // Hanya sesi orang tua (user), bukan sesi perangkat: perangkat anak tidak
  // boleh melonggarkan batasnya sendiri.
  if (!claims?.sub) return error(401, "unauthorized", "Butuh sesi orang tua");

  const url = new URL(req.url);
  const childId = url.searchParams.get("child_id");
  if (!childId) return error(400, "bad_request", "child_id wajib");

  let body: Body;
  try {
    body = await req.json();
  } catch {
    return error(400, "bad_request", "JSON tidak valid");
  }

  // Field yang tidak dikirim berarti "hapus batas" (`explicitNulls = false` di
  // klien, jadi `null` tidak pernah sampai ke kabel). Nilai yang dikirim harus
  // bilangan bulat 1..1440 — angka 0 akan mengunci semua aplikasi sepanjang hari.
  const batas = body?.daily_limit_min ?? null;
  if (batas !== null) {
    if (typeof batas !== "number" || !Number.isInteger(batas) || batas < 1 || batas > MAX_LIMIT_MIN) {
      return error(400, "bad_request", `daily_limit_min harus bilangan bulat 1..${MAX_LIMIT_MIN}`);
    }
  }

  const db = serviceClient();

  // Pastikan anak milik keluarga pemilik sesi ini.
  const { data: child } = await db
    .from("children")
    .select("id, family_id, families!inner(owner_id)")
    .eq("id", childId)
    .single();
  if (!child || (child as any).families?.owner_id !== claims.sub) {
    return error(403, "forbidden", "Anak bukan milik akun ini");
  }

  const { error: upsertError } = await db
    .from("daily_limits")
    .upsert(
      { child_id: childId, daily_limit_min: batas, updated_at: new Date().toISOString() },
      { onConflict: "child_id" },
    );
  if (upsertError) return error(500, "internal", "Gagal menyimpan batas harian");

  // Naikkan versi kebijakan agar perangkat anak menarik aturan baru.
  const { data: meta } = await db
    .from("policy_meta")
    .select("version")
    .eq("child_id", childId)
    .single();
  const nextVersion = (meta?.version ?? 0) + 1;

  await db
    .from("policy_meta")
    .upsert(
      { child_id: childId, version: nextVersion, updated_at: new Date().toISOString() },
      { onConflict: "child_id" },
    );

  return json({ policy_version: nextVersion });
});
