// policy-app-rules — Orang tua mengubah aturan aplikasi anak.
// Kontrak: API.md §2 (PUT /policy/app-rules).
//
// Menerima SEBAGIAN daftar (hanya aplikasi yang berubah), bukan seluruh daftar,
// agar dua orang tua yang membuka layar bersamaan tidak saling menimpa.
import { corsHeaders, error, json } from "../_shared/cors.ts";
import { getClaims, serviceClient } from "../_shared/auth.ts";

const VALID_STATUS = new Set(["allowed", "blocked", "pending", "limited"]);

// Batas atas 24 jam. Nilai di luar itu pasti salah ketik (mis. 600 menit
// dimaksudkan 60) dan akan mengunci aplikasi sepanjang hari tanpa orang tua
// sadar — lebih baik ditolak dengan pesan yang jelas.
const MAX_LIMIT_MIN = 1440;

type RuleUpdate = {
  package_name?: string;
  status?: string;
  daily_limit_min?: number | null;
};

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "PUT") return error(405, "method_not_allowed");

  const claims = await getClaims(req);
  // Hanya sesi orang tua (user), bukan sesi perangkat.
  if (!claims?.sub) return error(401, "unauthorized", "Butuh sesi orang tua");

  const url = new URL(req.url);
  const childId = url.searchParams.get("child_id");
  if (!childId) return error(400, "bad_request", "child_id wajib");

  let body: RuleUpdate[];
  try {
    body = await req.json();
  } catch {
    return error(400, "bad_request", "JSON tidak valid");
  }
  if (!Array.isArray(body) || body.length === 0) {
    return error(400, "bad_request", "Kirim array aturan, minimal satu");
  }
  if (body.length > 200) {
    return error(400, "bad_request", "Terlalu banyak aturan dalam satu permintaan");
  }

  // Validasi seluruh isi lebih dulu — jangan menyimpan sebagian.
  for (const rule of body) {
    if (!rule?.package_name || typeof rule.package_name !== "string") {
      return error(400, "bad_request", "package_name wajib");
    }
    if (!rule.status || !VALID_STATUS.has(rule.status)) {
      return error(400, "bad_request", `status tidak dikenal: ${rule.status}`);
    }

    const batas = rule.daily_limit_min;
    // Batas hanya bermakna untuk status `limited`. `allowed` + batas tidak akan
    // pernah ditegakkan (`PolicyEngine` langsung ALLOW), dan `blocked` sudah
    // tertutup tanpa perlu angka. Menyimpannya berarti menjanjikan fitur yang
    // tidak berjalan (Larangan L8).
    if (rule.status === "limited") {
      if (typeof batas !== "number" || !Number.isInteger(batas) || batas < 1 || batas > MAX_LIMIT_MIN) {
        return error(400, "bad_request", `daily_limit_min harus bilangan bulat 1..${MAX_LIMIT_MIN}`);
      }
    } else if (batas !== undefined && batas !== null) {
      return error(400, "bad_request", "daily_limit_min hanya untuk status limited");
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

  const rows = body.map((r) => ({
    child_id: childId,
    package_name: r.package_name!,
    status: r.status!,
    // Batas yang tersimpan ditulis apa adanya. `null` = tanpa batas; nilai
    // `daily_limit_min` yang tidak dikirim berarti orang tua menghapus batasnya
    // (mis. mengubah "dibatasi" menjadi "diizinkan"), bukan mempertahankannya.
    daily_limit_min: r.daily_limit_min ?? null,
  }));

  const { error: upsertError } = await db
    .from("app_rules")
    .upsert(rows, { onConflict: "child_id,package_name" });
  if (upsertError) return error(500, "internal", "Gagal menyimpan aturan");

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
