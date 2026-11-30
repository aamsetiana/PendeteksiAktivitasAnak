// pair-create — Orang tua membuat kode pairing (6 digit, 10 menit, sekali pakai).
// Kontrak: API.md §1. Butuh sesi orang tua (JWT user).
import { corsHeaders, error, json } from "../_shared/cors.ts";
import { getClaims, serviceClient } from "../_shared/auth.ts";

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "POST") return error(405, "method_not_allowed");

  const claims = await getClaims(req);
  if (!claims?.sub) return error(401, "unauthorized");

  let childId: string | undefined;
  try {
    ({ child_id: childId } = await req.json());
  } catch {
    return error(400, "bad_request", "JSON tidak valid");
  }
  if (!childId) return error(400, "bad_request", "child_id wajib");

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

  // Kode 6 digit unik, berlaku 10 menit.
  const code = String(Math.floor(100000 + Math.random() * 900000));
  const expiresAt = new Date(Date.now() + 10 * 60 * 1000).toISOString();

  const { error: insErr } = await db.from("pairing_codes").insert({
    code,
    child_id: childId,
    expires_at: expiresAt,
    used: false,
    attempts: 0,
  });
  if (insErr) return error(500, "internal", insErr.message);

  return json({
    code,
    qr_payload: `penjagaanak://pair?c=${code}`,
    expires_at: expiresAt,
  });
});
