// schedules — Orang tua membuat, mengubah, dan menghapus jadwal anak (FR-08).
// Kontrak: API.md §2.
//
// Satu function menangani tiga bentuk permintaan karena semuanya menyentuh tabel
// yang sama. Supabase meneruskan path tambahan ke function, jadi:
//   POST   /schedules?child_id=<uuid>   → buat jadwal
//   PUT    /schedules/{id}              → ganti seluruh isi jadwal (termasuk `enabled`)
//   DELETE /schedules/{id}              → hapus jadwal
//
// **Mengapa PUT mengirim keadaan lengkap, bukan tambalan:** sakelar aktif/nonaktif
// dan isi jadwal disimpan di baris yang sama. Bila PUT hanya menambal field yang
// dikirim, dua orang tua yang membuka layar bersamaan bisa menghasilkan jadwal
// yang tidak pernah dipilih siapa pun (nama baru dengan jam lama, atau sebaliknya).
//
// **Mengapa `allowed_packages` ditolak untuk `lock_all`:** pada mode itu
// `PolicyEngine` mengunci semua aplikasi tanpa melihat allowlist, jadi menyimpan
// daftar paket berarti menjanjikan aturan yang tidak pernah ditegakkan
// (Larangan L8). Sama seperti `daily_limit_min` yang hanya untuk `limited`.
import { corsHeaders, error, json } from "../_shared/cors.ts";
import { getClaims, serviceClient } from "../_shared/auth.ts";

const VALID_MODE = new Set(["lock_all", "allow_only"]);
const TIME_RE = /^([01]\d|2[0-3]):[0-5]\d(:[0-5]\d)?$/;

// Batas wajar agar satu anak tidak menumpuk jadwal tanpa akhir. Bukan aturan
// keamanan — hanya penjaga salah pakai (mis. tombol tertekan berulang).
const MAX_SCHEDULES = 20;

type ScheduleBody = {
  name?: string | null;
  days?: unknown;
  start_time?: unknown;
  end_time?: unknown;
  mode?: unknown;
  allowed_packages?: unknown;
  enabled?: unknown;
};

type Normalized = {
  name: string;
  days: number[];
  start_time: string;
  end_time: string;
  mode: string;
  allowed_packages: string[];
  enabled: boolean;
};

/** Ambil `{id}` dari path `…/schedules/{id}`. */
function scheduleId(pathname: string): string | null {
  const m = pathname.match(/\/schedules\/([0-9a-fA-F-]+)\/?$/);
  return m ? m[1] : null;
}

/**
 * Validasi isi jadwal. Mengembalikan pesan galat (string) atau bentuk normal.
 *
 * Seluruh isi diperiksa lebih dulu — jangan menyimpan sebagian.
 *
 * @param defaultEnabled nilai `enabled` bila klien tidak mengirimnya. Untuk
 *   jadwal baru `true`; untuk PUT, nilai yang tersimpan — supaya klien yang
 *   belum mengenal field ini tidak menyalakan jadwal yang sengaja dimatikan
 *   orang tua.
 */
function normalize(body: ScheduleBody, defaultEnabled: boolean): Normalized | string {
  const name = typeof body?.name === "string" ? body.name.trim() : "";
  if (name.length === 0) return "name wajib diisi";
  if (name.length > 60) return "name maksimal 60 karakter";

  if (!Array.isArray(body.days) || body.days.length === 0) {
    return "days wajib berisi minimal satu hari (1..7, Senin = 1)";
  }
  for (const d of body.days) {
    if (typeof d !== "number" || !Number.isInteger(d) || d < 1 || d > 7) {
      return "days harus berisi angka bulat 1..7 (Senin = 1)";
    }
  }
  // Duplikat dibuang dan diurutkan: `days` adalah himpunan hari, bukan daftar.
  const days = Array.from(new Set(body.days as number[])).sort((a, b) => a - b);

  const start = body.start_time;
  const end = body.end_time;
  if (typeof start !== "string" || !TIME_RE.test(start)) {
    return "start_time harus berformat HH:MM";
  }
  if (typeof end !== "string" || !TIME_RE.test(end)) {
    return "end_time harus berformat HH:MM";
  }

  const mode = body.mode;
  if (typeof mode !== "string" || !VALID_MODE.has(mode)) {
    return "mode harus 'lock_all' atau 'allow_only'";
  }

  const paket = body.allowed_packages ?? [];
  if (!Array.isArray(paket) || paket.some((p) => typeof p !== "string")) {
    return "allowed_packages harus berupa daftar nama paket";
  }
  const allowed = (paket as string[]).map((p) => p.trim()).filter((p) => p.length > 0);
  if (mode === "lock_all" && allowed.length > 0) {
    // Mode `lock_all` mengunci semua aplikasi; allowlist tidak akan pernah
    // dibaca `PolicyEngine`. Menyimpannya = aturan yang tidak berjalan.
    return "allowed_packages hanya untuk mode allow_only";
  }
  if (mode === "allow_only" && allowed.length === 0) {
    // `allow_only` tanpa satu paket pun berarti mengunci semuanya — sama dengan
    // `lock_all` tetapi dengan nama yang menjanjikan sebaliknya. Orang tua
    // mengira sudah memilih aplikasi padahal tidak ada yang boleh dibuka.
    return "allowed_packages wajib berisi minimal satu paket untuk mode allow_only";
  }

  if (body.enabled !== undefined && typeof body.enabled !== "boolean") {
    return "enabled harus boolean";
  }

  return {
    name,
    days,
    start_time: start,
    end_time: end,
    mode,
    allowed_packages: mode === "allow_only" ? allowed : [],
    enabled: body.enabled ?? defaultEnabled,
  };
}

/** Pastikan anak milik keluarga pemilik sesi ini. */
async function ownsChild(
  db: ReturnType<typeof serviceClient>,
  childId: string,
  ownerId: string,
): Promise<boolean> {
  const { data: child } = await db
    .from("children")
    .select("id, families!inner(owner_id)")
    .eq("id", childId)
    .single();
  return !!child && (child as any).families?.owner_id === ownerId;
}

/**
 * Versi kebijakan terkini setelah menulis.
 *
 * Trigger `trg_schedules_ver` (`0003_triggers.sql`) sudah menaikkannya, jadi di
 * sini cukup dibaca — menaikkannya lagi hanya membuat versi melompat dua kali
 * tanpa gunanya.
 */
async function currentVersion(
  db: ReturnType<typeof serviceClient>,
  childId: string,
): Promise<number> {
  const { data: meta } = await db
    .from("policy_meta")
    .select("version")
    .eq("child_id", childId)
    .maybeSingle();
  return meta?.version ?? 1;
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });

  const claims = await getClaims(req);
  // Hanya sesi orang tua (user), bukan sesi perangkat: perangkat anak tidak
  // boleh melonggarkan jadwalnya sendiri.
  if (!claims?.sub) return error(401, "unauthorized", "Butuh sesi orang tua");

  const db = serviceClient();
  const url = new URL(req.url);
  const id = scheduleId(url.pathname);

  // --- Orang tua membuat jadwal baru ---
  if (req.method === "POST" && !id) {
    const childId = url.searchParams.get("child_id");
    if (!childId) return error(400, "bad_request", "child_id wajib");

    let body: ScheduleBody;
    try {
      body = await req.json();
    } catch {
      return error(400, "bad_request", "JSON tidak valid");
    }
    const isi = normalize(body, true);
    if (typeof isi === "string") return error(400, "bad_request", isi);

    if (!(await ownsChild(db, childId, claims.sub))) {
      return error(403, "forbidden", "Anak bukan milik akun ini");
    }

    const { count } = await db
      .from("schedules")
      .select("id", { count: "exact", head: true })
      .eq("child_id", childId);
    if ((count ?? 0) >= MAX_SCHEDULES) {
      return error(400, "bad_request", `Maksimal ${MAX_SCHEDULES} jadwal per anak`);
    }

    const { data: created, error: insErr } = await db
      .from("schedules")
      .insert({ child_id: childId, ...isi })
      .select("id")
      .single();
    if (insErr || !created) return error(500, "internal", "Gagal menyimpan jadwal");

    return json({ id: created.id, policy_version: await currentVersion(db, childId) });
  }

  // Sisanya menyangkut satu jadwal yang sudah ada.
  if (!id) return error(405, "method_not_allowed");
  if (req.method !== "PUT" && req.method !== "DELETE") {
    return error(405, "method_not_allowed");
  }

  // Ambil dulu pemiliknya: `child_id` tidak pernah datang dari klien di sini,
  // jadi satu-satunya sumber kebenaran adalah barisnya sendiri.
  const { data: existing } = await db
    .from("schedules")
    .select("id, child_id, name, days, start_time, end_time, mode, allowed_packages, enabled, children!inner(families!inner(owner_id))")
    .eq("id", id)
    .single();
  if (!existing) return error(404, "not_found", "Jadwal tidak ditemukan");
  if ((existing as any).children?.families?.owner_id !== claims.sub) {
    return error(403, "forbidden", "Jadwal bukan milik akun ini");
  }
  const childId = (existing as any).child_id as string;

  if (req.method === "DELETE") {
    const { error: delErr } = await db.from("schedules").delete().eq("id", id);
    if (delErr) return error(500, "internal", "Gagal menghapus jadwal");
    return json({ id, policy_version: await currentVersion(db, childId) });
  }

  // PUT: keadaan lengkap. Field yang tidak dikirim berarti `enabled` tetap
  // seperti yang tersimpan — klien yang belum mengenal sakelar ini tidak boleh
  // menyalakan jadwal yang sengaja dimatikan orang tua.
  let body: ScheduleBody;
  try {
    body = await req.json();
  } catch {
    return error(400, "bad_request", "JSON tidak valid");
  }
  const isi = normalize(body, (existing as any).enabled !== false);
  if (typeof isi === "string") return error(400, "bad_request", isi);

  const { error: updErr } = await db.from("schedules").update(isi).eq("id", id);
  if (updErr) return error(500, "internal", "Gagal menyimpan jadwal");

  return json({ id, policy_version: await currentVersion(db, childId) });
});
