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
};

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

  const { data: meta } = await db
    .from("policy_meta").select("version").eq("child_id", claims.child_id).single();

  return json({
    accepted,
    duplicates,
    policy_version: meta?.version ?? 1,
  });
});
