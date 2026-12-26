// events-batch — Perangkat mengirim batch event dengan dedup via event_id.
// Kontrak: API.md §3. Hanya menerima event milik device sendiri (klaim).
import { corsHeaders, error, json } from "../_shared/cors.ts";
import { getClaims, serviceClient } from "../_shared/auth.ts";

type EventIn = {
  event_id: string;
  ts: string;
  type: "app" | "web";
  package_name?: string;
  domain?: string;
  action?: string;
  duration_ms?: number;
  /**
   * Tanggal lokal perangkat (`YYYY-MM-DD`).
   *
   * Dikirim klien karena hanya perangkat yang tahu zona waktunya. Tanpa ini
   * server mengelompokkan hari dengan tanggal UTC: pemakaian 00:00–07:00 WIB
   * jatuh ke tanggal kemarin dan laporan orang tua menampilkan hari yang salah.
   */
  local_day?: string;
};

/** Tanggal `YYYY-MM-DD` yang valid? Dipakai untuk menolak nilai asal-asalan. */
function isValidDay(v: unknown): v is string {
  if (typeof v !== "string" || !/^\d{4}-\d{2}-\d{2}$/.test(v)) return false;
  const d = new Date(`${v}T00:00:00Z`);
  return !Number.isNaN(d.getTime()) && d.toISOString().slice(0, 10) === v;
}

/**
 * Ambil `local_day` dari event, atau `null` bila tidak ada/tidak valid.
 *
 * Nilai yang tidak masuk akal tidak boleh membuat seluruh batch ditolak:
 * lebih baik satu event jatuh ke perkiraan tanggal UTC daripada event anak
 * hilang karena satu field rusak.
 */
function safeLocalDay(e: EventIn): string | null {
  return isValidDay(e.local_day) ? e.local_day : null;
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "POST") return error(405, "method_not_allowed");

  const claims = await getClaims(req);
  if (!claims?.device_id) return error(401, "unauthorized", "Butuh sesi perangkat");
  const deviceId = claims.device_id;

  let body: { events?: EventIn[] };
  try {
    body = await req.json();
  } catch {
    return error(400, "bad_request", "JSON tidak valid");
  }
  const events = body.events ?? [];
  if (!Array.isArray(events) || events.length > 500) {
    return error(400, "bad_request", "events harus array <= 500");
  }

  const db = serviceClient();

  const appRows = events
    .filter((e) => e.type === "app")
    .map((e) => ({
      device_id: deviceId,
      event_id: e.event_id,
      ts: e.ts,
      package_name: e.package_name!,
      event: e.action ?? null,
      duration_ms: e.duration_ms ?? 0,
      local_day: safeLocalDay(e),
    }));

  const webRows = events
    .filter((e) => e.type === "web")
    .map((e) => ({
      device_id: deviceId,
      event_id: e.event_id,
      ts: e.ts,
      domain: e.domain!,
      action: e.action ?? null,
    }));

  let accepted = 0;
  if (appRows.length) {
    const { data } = await db.from("app_events")
      .upsert(appRows, { onConflict: "event_id,ts", ignoreDuplicates: true })
      .select("event_id");
    accepted += data?.length ?? 0;
  }
  if (webRows.length) {
    const { data } = await db.from("web_events")
      .upsert(webRows, { onConflict: "event_id,ts", ignoreDuplicates: true })
      .select("event_id");
    accepted += data?.length ?? 0;
  }

  const duplicates = events.length - accepted;

  // Perbarui last_seen saat ada aktivitas.
  await db.from("devices")
    .update({ last_seen: new Date().toISOString() })
    .eq("id", deviceId);

  // Ringkas event yang baru masuk ke `usage_daily` **sekarang**, bukan menunggu
  // cron. Inilah yang membuat "Aktivitas hari ini" di Beranda orang tua terisi
  // dalam hitungan detik (FR-04 AC2: < 5 menit). Sebelumnya agregasi hanya
  // berjalan sekali sehari untuk hari kemarin, jadi laporan hari berjalan selalu
  // kosong.
  //
  // Rentangnya diambil dari tanggal event di batch ini: perangkat yang offline
  // beberapa hari lalu mengirim antriannya akan langsung mengisi hari-hari
  // lamanya juga (FR-04 AC4).
  //
  // Kegagalan agregasi **tidak** menggagalkan penerimaan event: event sudah
  // tersimpan, dan cron `aggregate_usage_daily` akan menghitungnya ulang. Batch
  // yang ditolak justru membuat perangkat mengirim ulang hal yang sama terus.
  //
  // Agregasi tetap dijalankan walau semua event batch ini ternyata duplikat:
  // justru itu yang memulihkan keadaan bila panggilan sebelumnya gagal (event
  // sudah masuk tetapi ringkasannya belum). Fungsinya idempoten, jadi aman.
  if (appRows.length) {
    // `p_child = null` berarti **semua** anak, jadi jangan pernah memanggil
    // fungsi itu tanpa anak yang jelas. Klaim token normalnya sudah memuat
    // `child_id`; bila tidak, ambil dari baris perangkat.
    let childId = claims.child_id ?? null;
    if (!childId) {
      const { data: device } = await db.from("devices")
        .select("child_id").eq("id", deviceId).single();
      childId = device?.child_id ?? null;
    }

    const days = appRows
      .map((r) => r.local_day ?? (typeof r.ts === "string" ? r.ts.slice(0, 10) : null))
      .filter((d): d is string => isValidDay(d))
      .sort();
    if (childId && days.length) {
      const from = days[0];
      const to = days[days.length - 1];
      // Batasi ke 7 hari terakhir: `app_events` dipangkas retensi, dan rentang
      // yang terlalu panjang membuat hitung ulang menurunkan angka yang dulu
      // benar (lihat 0006_usage_local_day.sql).
      const cutoff = new Date(Date.now() - 7 * 24 * 60 * 60 * 1000)
        .toISOString().slice(0, 10);
      const p_from = from < cutoff ? cutoff : from;
      if (p_from <= to) {
        await db.rpc("aggregate_usage_range", {
          p_child: childId,
          p_from,
          p_to: to,
        });
      }
    }
  }

  const { data: meta } = await db
    .from("policy_meta").select("version").eq("child_id", claims.child_id).single();

  return json({
    accepted,
    duplicates,
    policy_version: meta?.version ?? 1,
  });
});
