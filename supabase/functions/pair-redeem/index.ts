// pair-redeem — Perangkat anak menukar kode menjadi token perangkat terbatas.
// Kontrak: API.md §1. Token punya klaim device_id + child_id (app_metadata).
// Rate limit: maksimal 5 percobaan per kode.
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";
import { corsHeaders, error, json } from "../_shared/cors.ts";
import { serviceClient } from "../_shared/auth.ts";

const MAX_ATTEMPTS = 5;

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "POST") return error(405, "method_not_allowed");

  let body: { code?: string; device?: Record<string, unknown> };
  try {
    body = await req.json();
  } catch {
    return error(400, "bad_request", "JSON tidak valid");
  }
  const { code, device = {} } = body;
  if (!code) return error(400, "bad_request", "Kode wajib");

  const db = serviceClient();

  const { data: pc } = await db
    .from("pairing_codes")
    .select("*")
    .eq("code", code)
    .single();

  if (!pc) return error(404, "not_found", "Kode tidak ditemukan");
  if (pc.used) return error(409, "code_used", "Kode sudah dipakai");
  if (new Date(pc.expires_at).getTime() < Date.now()) {
    return error(410, "code_expired", "Kode kedaluwarsa");
  }
  if ((pc.attempts ?? 0) >= MAX_ATTEMPTS) {
    return error(429, "rate_limited", "Terlalu banyak percobaan");
  }

  // Naikkan counter percobaan.
  await db.from("pairing_codes")
    .update({ attempts: (pc.attempts ?? 0) + 1 })
    .eq("code", code);

  // Buat baris device.
  const { data: dev, error: devErr } = await db.from("devices").insert({
    child_id: pc.child_id,
    model: (device.model as string) ?? null,
    agent_version: (device.agent_version as string) ?? null,
    mode: "standard",
    last_seen: new Date().toISOString(),
  }).select("id").single();
  if (devErr || !dev) return error(500, "internal", devErr?.message);

  // Buat "user" perangkat lewat Admin API (email sintetis + klaim di app_metadata).
  const email = `device-${dev.id}@penjagaanak.internal`;
  const password = crypto.randomUUID() + crypto.randomUUID();
  const { data: authUser, error: authErr } = await db.auth.admin.createUser({
    email,
    password,
    email_confirm: true,
    app_metadata: { device_id: dev.id, child_id: pc.child_id, role: "device" },
  });
  if (authErr || !authUser?.user) return error(500, "internal", authErr?.message);

  // Simpan akun auth perangkat di baris `devices`. Tanpa ini, penghapusan anak
  // (FR-15 AC2) meninggalkan akun auth yatim: token perangkat yang sudah bocor
  // masih bisa di-refresh selamanya, dan `app_metadata`-nya masih menyebut
  // `child_id` anak yang sudah dihapus.
  //
  // Kegagalan di sini TIDAK boleh diabaikan: pairing yang tetap "berhasil"
  // padahal akun auth-nya tidak tercatat menghasilkan akun yang tidak bisa
  // ditemukan saat orang tua meminta hapus permanen. Akun yang sudah terlanjur
  // dibuat langsung dihapus lagi supaya tidak ada yang yatim.
  const { error: simpanErr } = await db
    .from("devices").update({ auth_user_id: authUser.user.id }).eq("id", dev.id);
  if (simpanErr) {
    await db.auth.admin.deleteUser(authUser.user.id);
    return error(500, "internal", simpanErr.message);
  }

  // Login untuk memperoleh access token (membawa klaim app_metadata).
  const anon = createClient(
    Deno.env.get("SUPABASE_URL")!,
    Deno.env.get("SUPABASE_ANON_KEY")!,
    { auth: { persistSession: false } },
  );
  const { data: signIn, error: signErr } = await anon.auth.signInWithPassword({
    email,
    password,
  });
  if (signErr || !signIn.session) return error(500, "internal", signErr?.message);

  // Tandai kode terpakai + simpan hash token (untuk pencabutan).
  await db.from("pairing_codes").update({ used: true }).eq("code", code);
  await db.from("device_tokens").insert({
    device_id: dev.id,
    token_hash: await sha256(signIn.session.access_token),
  });

  const { data: meta } = await db
    .from("policy_meta").select("version").eq("child_id", pc.child_id).single();

  return json({
    device_id: dev.id,
    device_token: signIn.session.access_token,
    // Refresh token ikut dikirim: `access_token` Supabase hanya berumur ±1 jam.
    // Tanpa ini, HP anak kehilangan akses aturan setelah satu jam dan diam-diam
    // memakai simpanan terakhir — perangkat tampak terlindungi padahal aturannya
    // membeku. `expires_in` dipakai klien untuk memperbarui sebelum kedaluwarsa.
    refresh_token: signIn.session.refresh_token,
    expires_in: signIn.session.expires_in,
    child_id: pc.child_id,
    policy_version: meta?.version ?? 1,
  });
});

async function sha256(input: string): Promise<string> {
  const buf = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(input));
  return Array.from(new Uint8Array(buf)).map((b) => b.toString(16).padStart(2, "0")).join("");
}
