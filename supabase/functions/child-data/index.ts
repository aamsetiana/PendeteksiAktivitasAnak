// child-data — Hak subjek data: ekspor & hapus permanen data anak (FR-15).
// Kontrak: API.md §6b.
//
//   GET    /child-data?child_id=<uuid>  → ekspor seluruh data anak (JSON)
//   DELETE /child-data?child_id=<uuid>  → hapus permanen data anak
//
// **Mengapa kedua tindakan ada di satu function:** keduanya adalah hak subjek
// data yang sama (UU PDP No. 27/2022, RANCANGAN.md §10.1) dan keduanya harus
// memeriksa kepemilikan anak dengan cara yang sama. Dua function terpisah
// menggandakan pemeriksaan otorisasi — bagian yang paling mahal bila salah.
//
// **Mengapa ekspor dikirim sebagai JSON, bukan CSV:** isinya bertingkat (aturan
// per aplikasi, jadwal dengan daftar hari, pemakaian harian per paket). CSV
// memaksa salah satu tingkat dibuang atau diratakan, dan yang diratakan hilang
// dari bukti. Orang tua bisa menyimpan file JSON ini; ia format teks biasa yang
// bisa dibuka aplikasi apa pun.
//
// **Mengapa ekspor TIDAK menyertakan `devices.fcm_token`:** itu kredensial push
// perangkat, bukan data tentang anak. Ekspor yang memuatnya menjadikan berkas
// yang dibagikan ke mana saja sebagai kunci untuk mengirim notifikasi ke HP
// anak.
import { corsHeaders, error, json } from "../_shared/cors.ts";
import { getClaims, serviceClient } from "../_shared/auth.ts";

/**
 * Batas baris event mentah per jenis dalam satu ekspor.
 *
 * Event mentah dipangkas retensi (7–30 hari), tetapi satu anak bisa
 * menghasilkan puluhan ribu baris dalam rentang itu. Ekspor yang tidak dibatasi
 * bisa kehabisan memori function dan mengirim JSON belasan MB ke HP orang tua —
 * gagal di tengah jalan, dan orang tua tidak punya berkas apa pun. Yang
 * dipotong **dinyatakan** (`events_truncated`, `events_total`), bukan disembunyikan
 * (Larangan L8).
 */
const MAX_EVENTS = 2000;

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "GET" && req.method !== "DELETE") {
    return error(405, "method_not_allowed");
  }

  const claims = await getClaims(req);
  // Sesi perangkat tidak punya `sub`. HP anak tidak boleh mengekspor atau
  // menghapus datanya sendiri — hak itu milik orang tua/wali.
  if (!claims?.sub || claims.device_id) {
    return error(401, "unauthorized", "Butuh sesi orang tua");
  }

  const url = new URL(req.url);
  const childId = url.searchParams.get("child_id");
  if (!childId) return error(400, "bad_request", "child_id wajib");

  const db = serviceClient();

  // Kepemilikan diperiksa eksplisit: service role melewati RLS, jadi tanpa
  // pemeriksaan ini siapa pun yang punya akun bisa mengekspor — atau menghapus —
  // data anak keluarga lain.
  const { data: child } = await db
    .from("children")
    .select("id, name, birth_year, age_profile, created_at, families!inner(owner_id)")
    .eq("id", childId)
    .maybeSingle();
  if (!child || (child as any).families?.owner_id !== claims.sub) {
    return error(403, "forbidden", "Anak bukan milik akun ini");
  }

  if (req.method === "DELETE") {
    return hapusAnak(db, childId, claims.sub);
  }
  return eksporAnak(db, childId);
});

/** Ekspor seluruh data satu anak. */
async function eksporAnak(
  db: ReturnType<typeof serviceClient>,
  childId: string,
): Promise<Response> {
  const [
    child,
    devices,
    appRules,
    categoryRules,
    webRules,
    webCategory,
    schedules,
    dailyLimit,
    accessRequests,
    grants,
    usage,
    alerts,
    appEvents,
    webEvents,
  ] = await Promise.all([
    db.from("children")
      .select("id, name, birth_year, age_profile, created_at")
      .eq("id", childId).single(),
    // `fcm_token` sengaja tidak dipilih — lihat komentar kepala berkas.
    db.from("devices")
      .select("id, model, agent_version, mode, last_seen, protection_ok, policy_version_applied, created_at")
      .eq("child_id", childId).order("created_at", { ascending: true }),
    db.from("app_rules").select("package_name, app_label, category, status, daily_limit_min")
      .eq("child_id", childId).order("package_name", { ascending: true }),
    db.from("category_rules").select("category, status, daily_limit_min")
      .eq("child_id", childId).order("category", { ascending: true }),
    db.from("web_rules").select("domain, status")
      .eq("child_id", childId).order("domain", { ascending: true }),
    db.from("web_category_policy").select("category, action")
      .eq("child_id", childId).order("category", { ascending: true }),
    db.from("schedules")
      .select("id, name, days, start_time, end_time, mode, allowed_packages, enabled")
      .eq("child_id", childId).order("start_time", { ascending: true }),
    db.from("daily_limits").select("daily_limit_min, updated_at")
      .eq("child_id", childId).maybeSingle(),
    db.from("access_requests")
      .select("id, target_type, target, reason, status, grant_minutes, created_at, decided_at")
      .eq("child_id", childId).order("created_at", { ascending: false }),
    db.from("time_grants").select("target, expires_at")
      .eq("child_id", childId).order("expires_at", { ascending: true }),
    db.from("usage_daily").select("day, package_name, total_ms")
      .eq("child_id", childId).order("day", { ascending: false }),
    db.from("alerts").select("type, detail, created_at, seen")
      .eq("child_id", childId).order("created_at", { ascending: false }),
    eventRows(db, "app_events", childId, "package_name, event, duration_ms, local_day"),
    eventRows(db, "web_events", childId, "domain, action"),
  ]);

  // Kegagalan membaca salah satu bagian tidak boleh menghasilkan berkas yang
  // tampak lengkap: orang tua akan mengira itulah seluruh data anaknya.
  const gagal = [
    child.error, devices.error, appRules.error, categoryRules.error, webRules.error,
    webCategory.error, schedules.error, dailyLimit.error, accessRequests.error,
    grants.error, usage.error, alerts.error, appEvents.error, webEvents.error,
  ].find((e) => e);
  if (gagal) return error(500, "internal", "Gagal membaca data anak");

  return json({
    exported_at: new Date().toISOString(),
    format_version: 1,
    child: child.data,
    devices: devices.data ?? [],
    rules: {
      apps: appRules.data ?? [],
      categories: categoryRules.data ?? [],
      web_domains: webRules.data ?? [],
      web_categories: webCategory.data ?? [],
      schedules: schedules.data ?? [],
      // `null` = orang tua belum menetapkan batas total (bukan nol).
      daily_limit_min: dailyLimit.data?.daily_limit_min ?? null,
    },
    access_requests: accessRequests.data ?? [],
    time_grants: grants.data ?? [],
    // Agregat harian disimpan lebih lama daripada event mentah (DATABASE.md §6).
    usage_daily: usage.data ?? [],
    alerts: alerts.data ?? [],
    app_events: appEvents.rows,
    web_events: webEvents.rows,
    events_truncated: appEvents.truncated || webEvents.truncated,
    events_total: { app: appEvents.total, web: webEvents.total },
  });
}

/**
 * Ambil event mentah milik anak ini (lewat perangkatnya).
 *
 * Event mentah tidak punya `child_id` — ia menempel pada `devices`. Subquery
 * `devices!inner(child_id)` memfilter di database, bukan di function: menarik
 * semua event lalu membuang yang bukan milik anak ini akan mengirim data
 * keluarga lain melewati memori function.
 */
async function eventRows(
  db: ReturnType<typeof serviceClient>,
  table: "app_events" | "web_events",
  childId: string,
  columns: string,
): Promise<{ rows: unknown[]; total: number; truncated: boolean; error: unknown }> {
  // `devices!inner(...)` wajib ada di daftar kolom, bukan hanya di filter:
  // tanpa join itu PostgREST menolak `devices.child_id` sebagai kolom tak dikenal
  // dan ekspor gagal total.
  const { data, error: err, count } = await db
    .from(table)
    .select(`${columns}, ts, devices!inner(child_id)`, { count: "exact" })
    .eq("devices.child_id", childId)
    .order("ts", { ascending: false })
    .limit(MAX_EVENTS);
  // Galat diteruskan, bukan diubah menjadi daftar kosong: berkas ekspor yang
  // tampak lengkap padahal event-nya hilang adalah data palsu (Larangan L8).
  if (err) return { rows: [], total: 0, truncated: false, error: err };
  // Kolom join dibuang dari hasil: `child_id` sudah ada di `child.id`, dan
  // mengulangnya di setiap baris event hanya memperbesar berkas.
  const rows = (data ?? []).map((row) => {
    const { devices: _devices, ...rest } = row as Record<string, unknown>;
    return rest;
  });
  const total = count ?? rows.length;
  return { rows, total, truncated: total > rows.length, error: null };
}

/**
 * Hapus permanen seluruh data anak (FR-15 AC2).
 *
 * Urutan yang dipakai:
 *  1. kumpulkan akun auth perangkat (`devices.auth_user_id`) — setelah barisnya
 *     dihapus, referensi itu hilang;
 *  2. panggil `delete_child_data()` — satu transaksi, semua tabel anak terhapus;
 *  3. hapus akun auth perangkat lewat Admin API.
 *
 * **Mengapa akun auth dihapus terakhir:** bila langkah 2 gagal, perangkat masih
 * punya kredensial yang berfungsi dan orang tua cukup mengulang. Urutan
 * sebaliknya mematikan HP anak lebih dulu lalu gagal menghapus datanya.
 *
 * **Mengapa jumlah akun yang gagal dihapus dilaporkan:** akun auth yatim berarti
 * token perangkat yang sudah bocor masih bisa di-refresh. Menyembunyikannya
 * membuat orang tua mengira penghapusan tuntas (Larangan L8).
 */
async function hapusAnak(
  db: ReturnType<typeof serviceClient>,
  childId: string,
  actorId: string,
): Promise<Response> {
  const { data: deviceRows } = await db
    .from("devices").select("auth_user_id").eq("child_id", childId);
  const authIds = (deviceRows ?? [])
    .map((d) => d.auth_user_id as string | null)
    .filter((v): v is string => typeof v === "string");

  const { data: counts, error: rpcErr } = await db.rpc("delete_child_data", {
    p_child: childId,
    p_actor: actorId,
  });
  if (rpcErr) return error(500, "internal", "Gagal menghapus data anak");
  // `null` = anak tidak ada (atau sudah dihapus lebih dulu).
  if (!counts) return error(404, "not_found", "Anak tidak ditemukan");

  let dihapus = 0;
  for (const id of authIds) {
    const { error: authErr } = await db.auth.admin.deleteUser(id);
    if (!authErr) dihapus++;
  }

  return json({
    deleted: counts,
    device_accounts_deleted: dihapus,
    device_accounts_failed: authIds.length - dihapus,
  });
}
