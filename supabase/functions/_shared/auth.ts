// _shared/auth.ts — Verifikasi JWT & ekstraksi klaim.
import { createClient, SupabaseClient } from "https://esm.sh/@supabase/supabase-js@2";

export type Claims = {
  sub?: string;      // user id (orang tua)
  device_id?: string; // device id (perangkat anak)
  child_id?: string;  // child id (perangkat anak)
  role: string;
};

/** Client dengan service role (bypass RLS) untuk operasi internal. */
export function serviceClient(): SupabaseClient {
  return createClient(
    Deno.env.get("SUPABASE_URL")!,
    Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,
    { auth: { persistSession: false } },
  );
}

/** Ambil klaim dari header Authorization. Null bila tidak valid. */
export async function getClaims(req: Request): Promise<Claims | null> {
  const auth = req.headers.get("Authorization") ?? "";
  const token = auth.replace(/^Bearer\s+/i, "");
  if (!token) return null;
  const supa = createClient(
    Deno.env.get("SUPABASE_URL")!,
    Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,
    { auth: { persistSession: false } },
  );
  const { data, error } = await supa.auth.getUser(token);
  if (error || !data.user) return null;
  const meta = (data.user.app_metadata ?? {}) as Record<string, unknown>;
  return {
    sub: data.user.id,
    device_id: meta.device_id as string | undefined,
    child_id: meta.child_id as string | undefined,
    role: data.user.role ?? "authenticated",
  };
}
