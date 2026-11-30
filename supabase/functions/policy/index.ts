// policy — Perangkat anak menarik snapshot aturan bila versi lebih baru.
// Kontrak: API.md §2. Hanya sesi perangkat (klaim device_id/child_id).
import { corsHeaders, error, json } from "../_shared/cors.ts";
import { getClaims, serviceClient } from "../_shared/auth.ts";

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "GET") return error(405, "method_not_allowed");

  const claims = await getClaims(req);
  if (!claims?.child_id) return error(401, "unauthorized", "Butuh sesi perangkat");

  const childId = claims.child_id;
  const url = new URL(req.url);
  const since = Number(url.searchParams.get("since") ?? "0");

  const db = serviceClient();

  const { data: meta } = await db
    .from("policy_meta").select("version").eq("child_id", childId).single();
  const current = meta?.version ?? 1;

  if (since >= current) {
    // Tidak ada perubahan → 304 (tanpa body).
    return new Response(null, { status: 304, headers: corsHeaders });
  }

  const [child, appRules, categoryRules, webRules, webCat, schedules, grants] =
    await Promise.all([
      db.from("children").select("age_profile").eq("id", childId).single(),
      db.from("app_rules").select("*").eq("child_id", childId),
      db.from("category_rules").select("*").eq("child_id", childId),
      db.from("web_rules").select("*").eq("child_id", childId),
      db.from("web_category_policy").select("*").eq("child_id", childId),
      db.from("schedules").select("*").eq("child_id", childId),
      db.from("time_grants").select("target,expires_at").eq("child_id", childId)
        .gt("expires_at", new Date().toISOString()),
    ]);

  return json({
    policy_version: current,
    age_profile: child.data?.age_profile ?? "sd_awal",
    generated_at: new Date().toISOString(),
    app_rules: appRules.data ?? [],
    category_rules: categoryRules.data ?? [],
    web_rules: webRules.data ?? [],
    web_category_policy: webCat.data ?? [],
    schedules: schedules.data ?? [],
    time_grants: grants.data ?? [],
  });
});
