// heartbeat — Perangkat melapor status proteksi & baterai.
// Kontrak: API.md §4. Response: policy_version terkini (pemicu tarik aturan).
import { corsHeaders, error, json } from "../_shared/cors.ts";
import { getClaims, serviceClient } from "../_shared/auth.ts";

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "POST") return error(405, "method_not_allowed");

  const claims = await getClaims(req);
  if (!claims?.device_id) return error(401, "unauthorized", "Butuh sesi perangkat");

  let body: {
    battery_pct?: number;
    protection_ok?: boolean;
    agent_version?: string;
    applied_policy_version?: number;
  };
  try {
    body = await req.json();
  } catch {
    return error(400, "bad_request", "JSON tidak valid");
  }

  const db = serviceClient();
  await db.from("devices").update({
    last_seen: new Date().toISOString(),
    heartbeat_at: new Date().toISOString(),
    battery_pct: body.battery_pct ?? null,
    // `?? true` akan mengklaim perlindungan aktif hanya karena field-nya tidak
    // dikirim. Laporan yang tidak menyebut status proteksi harus dianggap **tidak
    // terlindungi** — lebih baik orang tua diberi tahu terlalu hati-hati daripada
    // diberi rasa aman palsu (Larangan L8).
    protection_ok: body.protection_ok ?? false,
    agent_version: body.agent_version ?? null,
    policy_version_applied: body.applied_policy_version ?? 0,
  }).eq("id", claims.device_id);

  const { data: meta } = await db
    .from("policy_meta").select("version").eq("child_id", claims.child_id).single();

  return json({ policy_version: meta?.version ?? 1 });
});
