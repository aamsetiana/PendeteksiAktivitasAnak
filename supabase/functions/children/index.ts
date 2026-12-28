// children — Profil anak milik akun orang tua.
// Kontrak: API.md §1a.
//
// Mengapa endpoint ini ada: alur pairing butuh `child_id`, dan `child_id` hanya
// bisa dibuat setelah orang tua punya keluarga. Tanpa endpoint ini, aplikasi
// orang tua bisa masuk tetapi tidak pernah bisa membuat kode pairing — semua
// layar berikutnya buntu.
//
// Otorisasi: hanya sesi orang tua (JWT user). Sesi perangkat DITOLAK, karena
// perangkat anak tidak boleh membuat atau mengubah profil anak.
import { corsHeaders, error, json } from "../_shared/cors.ts";
import { getClaims, serviceClient } from "../_shared/auth.ts";

/** Tahun lahir → profil usia (PRD FR-01). Di luar rentang → null (belum diisi). */
function ageProfileFor(birthYear: unknown): string | null {
  if (typeof birthYear !== "number" || !Number.isFinite(birthYear)) return null;
  const now = new Date().getFullYear();
  const usia = now - birthYear;
  if (usia < 0 || usia > 25) return null;
  // SD awal: ≤ 9 tahun; SD akhir: 10–12. Di atas itu tetap SD akhir (paling longgar
  // yang tersedia) — bukan membuka tanpa aturan, karena default tetap BLOCK.
  return usia <= 9 ? "sd_awal" : "sd_akhir";
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "GET" && req.method !== "POST") {
    return error(405, "method_not_allowed");
  }

  const claims = await getClaims(req);
  // Sesi perangkat punya `child_id` dan tidak punya `sub`; tolak di sini.
  if (!claims?.sub || claims.device_id) {
    return error(401, "unauthorized", "Butuh sesi orang tua");
  }

  const db = serviceClient();

  if (req.method === "GET") {
    const { data: family } = await db
      .from("families").select("id").eq("owner_id", claims.sub).maybeSingle();

    if (!family) return json({ children: [] });

    const { data: children, error: listError } = await db
      .from("children")
      .select("id, name, birth_year, age_profile, created_at")
      .eq("family_id", family.id)
      .order("created_at", { ascending: true });
    if (listError) return error(500, "internal", "Gagal membaca daftar anak");

    const daftar = children ?? [];

    // Status perangkat ikut dikirim: layar Beranda perlu tahu apakah HP anak
    // benar-benar sudah terhubung. Menampilkan "terlindungi" hanya karena profil
    // anak ada adalah klaim yang belum benar (Larangan L8).
    //
    // `last_seen` diperbarui oleh `POST /heartbeat` (tiap 15 menit lewat
    // HeartbeatWorker, dan tiap 10 menit selama launcher terbuka). Nilainya
    // diteruskan apa adanya — `null` bila perangkat belum pernah melapor — dan
    // aplikasi menampilkannya sebagai "terakhir melapor", bukan "terakhir
    // terlihat": tidak ada pemantauan layar (ADR-008).
    //
    // `protection_ok` adalah klaim **perangkat** (aturan diterapkan + izin Akses
    // penggunaan & notifikasi masih ada), bukan kesimpulan server. Beberapa
    // perangkat bisa melapor berbeda; `protection_ok` hanya `true` bila **semua**
    // perangkat anak itu melapor `true` — satu HP yang bocor sudah cukup membuat
    // perlindungan tidak utuh.
    let devices: Array<{
      child_id: string;
      last_seen: string | null;
      protection_ok: boolean;
    }> = [];
    if (daftar.length > 0) {
      const { data: deviceRows } = await db
        .from("devices")
        .select("child_id, last_seen, protection_ok")
        .in("child_id", daftar.map((c) => c.id));
      devices = deviceRows ?? [];
    }

    return json({
      children: daftar.map((c) => {
        const milikAnak = devices.filter((d) => d.child_id === c.id);
        return {
          ...c,
          device_count: milikAnak.length,
          last_seen_at: milikAnak
            .map((d) => d.last_seen)
            .filter((v): v is string => typeof v === "string")
            .sort()
            .at(-1) ?? null,
          // `null` = belum ada perangkat yang pernah melapor, bukan `false`:
          // "belum tahu" dan "tidak terlindungi" adalah dua keadaan berbeda.
          protection_ok: milikAnak.length === 0
            ? null
            : milikAnak.every((d) => d.protection_ok === true),
        };
      }),
    });
  }

  // ---- POST: buat profil anak ----
  let body: { name?: string; birth_year?: number };
  try {
    body = await req.json();
  } catch {
    return error(400, "bad_request", "JSON tidak valid");
  }

  const name = typeof body.name === "string" ? body.name.trim() : "";
  if (!name) return error(400, "bad_request", "Nama anak wajib diisi");
  if (name.length > 60) return error(400, "bad_request", "Nama anak terlalu panjang");

  // Keluarga dibuat sekali saat anak pertama ditambahkan.
  let familyId: string;
  const { data: existing } = await db
    .from("families").select("id").eq("owner_id", claims.sub).maybeSingle();

  if (existing) {
    familyId = existing.id;
  } else {
    const { data: created, error: famError } = await db
      .from("families")
      .insert({ owner_id: claims.sub })
      .select("id")
      .single();
    if (famError || !created) return error(500, "internal", "Gagal membuat keluarga");
    familyId = created.id;
  }

  const { data: child, error: childError } = await db
    .from("children")
    .insert({
      family_id: familyId,
      name,
      birth_year: typeof body.birth_year === "number" ? body.birth_year : null,
      age_profile: ageProfileFor(body.birth_year),
    })
    .select("id, name, birth_year, age_profile")
    .single();
  if (childError || !child) return error(500, "internal", "Gagal menyimpan profil anak");

  // Baris versi awal, supaya perangkat yang baru pairing punya acuan versi.
  await db.from("policy_meta").upsert(
    { child_id: child.id, version: 1 },
    { onConflict: "child_id" },
  );

  return json(child, 201);
});
