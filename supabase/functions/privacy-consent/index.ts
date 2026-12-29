// privacy-consent — Persetujuan kebijakan privasi orang tua (FR-01 AC2).
// Kontrak: API.md §6a.
//
// **Mengapa endpoint ini ada:** persetujuan privasi adalah dasar pemrosesan
// data anak menurut UU PDP No. 27/2022 (RANCANGAN.md §10.1). Yang wajib dicatat
// adalah **versi kebijakan + waktu + identitas pemberi**. Sebelum ini centang
// di layar masuk hanya hidup di memori lalu hilang — tidak ada bukti apa pun
// bila suatu saat diminta.
//
// **Mengapa versi diambil dari klien, bukan ditimpa versi terbaru server:**
// mencatat "versi 2" untuk orang yang membaca teks versi 1 adalah catatan
// palsu. Server hanya menolak versi yang bentuknya tidak masuk akal.
//
// Otorisasi: hanya sesi orang tua (JWT user). Sesi perangkat DITOLAK — HP anak
// tidak punya urusan dengan persetujuan orang tuanya.
import { corsHeaders, error, json } from "../_shared/cors.ts";
import { getClaims, serviceClient } from "../_shared/auth.ts";

/**
 * Versi teks kebijakan yang saat ini ditampilkan aplikasi (`PrivacyPolicy.VERSION`
 * di core-data). Harus sama persis dengan konstan di klien — bila berbeda,
 * aplikasi akan menanyakan versi yang tidak dikenal lalu menolak mencatat.
 */
const CURRENT_POLICY_VERSION = "1";

/** Bentuk versi yang diterima: "1", "1.1", "2.0.1". Sama dengan CHECK di 0010. */
const VERSION_RE = /^[0-9]+(\.[0-9]+)*$/;
const MAX_VERSION_LEN = 20;

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "GET" && req.method !== "POST") {
    return error(405, "method_not_allowed");
  }

  const claims = await getClaims(req);
  // Sesi perangkat punya `device_id` dan tidak punya `sub`; tolak keduanya.
  if (!claims?.sub || claims.device_id) {
    return error(401, "unauthorized", "Butuh sesi orang tua");
  }

  const db = serviceClient();

  if (req.method === "GET") {
    const { data, error: dbErr } = await db
      .from("privacy_consents")
      .select("policy_version, consented_at")
      .eq("user_id", claims.sub)
      .order("consented_at", { ascending: false });
    if (dbErr) return error(500, "internal", "Gagal membaca catatan persetujuan");

    return json({
      current_policy_version: CURRENT_POLICY_VERSION,
      consents: data ?? [],
    });
  }

  // ---- POST: catat persetujuan ----
  let body: { policy_version?: unknown };
  try {
    body = await req.json();
  } catch {
    return error(400, "bad_request", "JSON tidak valid");
  }

  const version = typeof body.policy_version === "string" ? body.policy_version.trim() : "";
  if (version.length === 0) return error(400, "bad_request", "policy_version wajib");
  if (version.length > MAX_VERSION_LEN || !VERSION_RE.test(version)) {
    return error(400, "bad_request", "policy_version tidak valid");
  }

  // Email pemberi diambil dari **sesi terverifikasi**, bukan dari body: nilai
  // yang dikirim klien bisa diisi apa saja, dan catatan persetujuan yang
  // identitasnya bisa dipalsukan bukan bukti.
  const { data: userData } = await db.auth.admin.getUserById(claims.sub);
  const email = userData?.user?.email ?? null;

  // Idempoten: pengguna yang menekan tombol dua kali atau mengulang setelah
  // jaringan putus tidak boleh menghasilkan baris kembar. Baris lama tidak
  // ditimpa — waktu persetujuan pertama itulah yang berlaku.
  const { error: insErr } = await db
    .from("privacy_consents")
    .upsert(
      {
        user_id: claims.sub,
        consented_email: email,
        policy_version: version,
      },
      { onConflict: "user_id,policy_version", ignoreDuplicates: true },
    );
  if (insErr) return error(500, "internal", "Gagal menyimpan persetujuan");

  const { data: row, error: readErr } = await db
    .from("privacy_consents")
    .select("policy_version, consented_at")
    .eq("user_id", claims.sub)
    .eq("policy_version", version)
    .single();
  if (readErr || !row) return error(500, "internal", "Gagal membaca persetujuan tersimpan");

  return json({
    policy_version: row.policy_version,
    consented_at: row.consented_at,
    current_policy_version: CURRENT_POLICY_VERSION,
  });
});
