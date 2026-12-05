// access-requests — Permintaan izin dari anak (FR-07).
// Kontrak: API.md §4.
//
// Satu function menangani tiga bentuk permintaan karena semuanya menyentuh tabel
// yang sama. Supabase meneruskan path tambahan ke function, jadi:
//   GET  /access-requests?status=pending      → orang tua melihat antrean
//   POST /access-requests                     → perangkat anak mengajukan izin
//   POST /access-requests/{id}/decision       → orang tua memutuskan
import { corsHeaders, error, json } from "../_shared/cors.ts";
import { getClaims, serviceClient } from "../_shared/auth.ts";

type CreateBody = {
  child_id?: string;
  target_type?: string;
  target?: string;
  reason?: string | null;
};

type DecisionBody = {
  decision?: string;
  grant_minutes?: number | null;
};

/** Ambil `{id}` dari path `…/access-requests/{id}/decision`. */
function decisionId(pathname: string): string | null {
  const m = pathname.match(/\/access-requests\/([^/]+)\/decision\/?$/);
  return m ? m[1] : null;
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });

  const claims = await getClaims(req);
  if (!claims) return error(401, "unauthorized");

  const url = new URL(req.url);

  // --- Orang tua memutuskan satu permintaan ---
  if (req.method === "POST" && decisionId(url.pathname)) {
    if (!claims.sub) return error(401, "unauthorized", "Butuh sesi orang tua");
    const id = decisionId(url.pathname)!;

    let body: DecisionBody;
    try {
      body = await req.json();
    } catch {
      return error(400, "bad_request", "JSON tidak valid");
    }
    const decision = body.decision === "approve" ? "approved" : "denied";
    const grantMinutes = decision === "approved" ? (body.grant_minutes ?? null) : null;
    if (grantMinutes !== null && (!Number.isInteger(grantMinutes) || grantMinutes <= 0 || grantMinutes > 240)) {
      return error(400, "bad_request", "grant_minutes harus 1..240");
    }

    const db = serviceClient();

    // Permintaan harus milik anak dari keluarga orang tua ini.
    const { data: request } = await db
      .from("access_requests")
      .select("id, child_id, target_type, target, status, children!inner(families!inner(owner_id))")
      .eq("id", id)
      .single();
    if (!request) return error(404, "not_found", "Permintaan tidak ditemukan");
    if ((request as any).children?.families?.owner_id !== claims.sub) {
      return error(403, "forbidden", "Permintaan bukan milik akun ini");
    }
    if ((request as any).status !== "pending") {
      return error(409, "conflict", "Permintaan ini sudah diputuskan");
    }

    const { error: updErr } = await db
      .from("access_requests")
      .update({
        status: decision,
        grant_minutes: grantMinutes,
        decided_at: new Date().toISOString(),
      })
      .eq("id", id)
      .eq("status", "pending"); // kunci optimistis: jangan menimpa keputusan lain
    if (updErr) return error(500, "internal", "Gagal menyimpan keputusan");

    // Izin yang disetujui menjadi grant berbatas waktu.
    let expiresAt: string | null = null;
    if (decision === "approved" && grantMinutes) {
      expiresAt = new Date(Date.now() + grantMinutes * 60_000).toISOString();
      await db.from("time_grants").insert({
        child_id: (request as any).child_id,
        target: (request as any).target,
        expires_at: expiresAt,
      });
    }

    // Buka aplikasinya di allowlist — tetapi HANYA untuk target aplikasi.
    // Menulis domain atau "tambahan waktu" ke `app_rules` akan membuat baris
    // `package_name` berisi "contoh.com"/"waktu-bermain" yang tidak pernah cocok
    // dengan paket mana pun, dan membuat daftar aturan berisi entri palsu.
    // Domain diatur lewat `web_rules` (belum dibangun); tambahan waktu cukup
    // menjadi `time_grants` di atas.
    if (decision === "approved" && (request as any).target_type === "app") {
      await db.from("app_rules").upsert(
        {
          child_id: (request as any).child_id,
          package_name: (request as any).target,
          status: "allowed",
          daily_limit_min: null,
        },
        { onConflict: "child_id,package_name" },
      );
    }

    // Naikkan versi kebijakan agar perangkat anak menarik perubahan.
    const { data: meta } = await db
      .from("policy_meta").select("version").eq("child_id", (request as any).child_id).maybeSingle();
    const nextVersion = (meta?.version ?? 0) + 1;
    await db.from("policy_meta").upsert(
      { child_id: (request as any).child_id, version: nextVersion, updated_at: new Date().toISOString() },
      { onConflict: "child_id" },
    );

    return json({ status: decision, grant_expires_at: expiresAt, policy_version: nextVersion });
  }

  if (req.method === "GET") {
    // --- Orang tua melihat daftar permintaan anaknya ---
    if (!claims.sub) return error(401, "unauthorized", "Butuh sesi orang tua");

    const url = new URL(req.url);
    const status = url.searchParams.get("status") ?? "pending";
    if (!["pending", "approved", "denied", "expired", "all"].includes(status)) {
      return error(400, "bad_request", "status tidak dikenal");
    }

    const db = serviceClient();

    // Kumpulkan anak milik keluarga orang tua ini, lalu ambil permintaannya.
    const { data: children, error: childErr } = await db
      .from("children")
      .select("id, families!inner(owner_id)")
      .eq("families.owner_id", claims.sub);
    if (childErr) return error(500, "internal", "Gagal membaca data anak");

    const ids = (children ?? []).map((c: any) => c.id);
    // Tanpa anak: daftar kosong, bukan galat — orang tua baru mungkin belum pairing.
    if (ids.length === 0) return json({ items: [] });

    let query = db
      .from("access_requests")
      .select("id, child_id, target_type, target, reason, status, created_at")
      .in("child_id", ids)
      .order("created_at", { ascending: false })
      .limit(100);
    if (status !== "all") query = query.eq("status", status);

    const { data, error: listErr } = await query;
    if (listErr) return error(500, "internal", "Gagal membaca permintaan");
    return json({ items: data ?? [] });
  }

  if (req.method === "POST") {
    // --- Perangkat anak membuat permintaan ---
    if (!claims.child_id) return error(401, "unauthorized", "Butuh sesi perangkat");

    let body: CreateBody;
    try {
      body = await req.json();
    } catch {
      return error(400, "bad_request", "JSON tidak valid");
    }

    const targetType = body.target_type ?? "app";
    if (!["app", "domain", "time"].includes(targetType)) {
      return error(400, "bad_request", "target_type harus 'app', 'domain', atau 'time'");
    }
    if (!body.target || typeof body.target !== "string") {
      return error(400, "bad_request", "target wajib");
    }

    // Perangkat hanya boleh membuat permintaan untuk anaknya sendiri. Klaim
    // perangkat yang menentukan, bukan child_id di body — kalau tidak, satu
    // perangkat bisa membanjiri permintaan anak lain.
    const childId = claims.child_id;

    const db = serviceClient();

    // Cegah antrean ganda: satu target yang masih pending tidak perlu diajukan
    // dua kali. Anak menekan tombol berkali-kali bukan alasan membanjiri layar
    // orang tua.
    const { data: existing } = await db
      .from("access_requests")
      .select("id")
      .eq("child_id", childId)
      .eq("target", body.target)
      .eq("status", "pending")
      .maybeSingle();
    if (existing) {
      return json({ request_id: existing.id, status: "pending" });
    }

    const { data: created, error: insErr } = await db
      .from("access_requests")
      .insert({
        child_id: childId,
        target_type: targetType,
        target: body.target,
        reason: body.reason?.slice(0, 200) ?? null,
      })
      .select("id, status, created_at")
      .single();
    if (insErr || !created) return error(500, "internal", "Gagal menyimpan permintaan");

    return json({ request_id: created.id, status: created.status });
  }

  return error(405, "method_not_allowed");
});
