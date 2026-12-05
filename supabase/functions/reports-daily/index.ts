// reports-daily — Laporan pemakaian harian untuk layar Beranda orang tua.
// Kontrak: API.md §5 (GET /reports/daily?child_id=…&from=…&to=…).
//
// Membaca agregat `usage_daily`, bukan event mentah: orang tua hanya butuh
// ringkasan, dan event mentah tidak boleh meninggalkan server lebih dari perlu
// (SECURITY-PRIVACY.md — minimalkan data anak yang dikirim ke perangkat).
import { corsHeaders, error, json } from "../_shared/cors.ts";
import { getClaims, serviceClient } from "../_shared/auth.ts";

const DAY_MS = 24 * 60 * 60 * 1000;

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "GET") return error(405, "method_not_allowed");

  const claims = await getClaims(req);
  if (!claims?.sub) return error(401, "unauthorized", "Butuh sesi orang tua");

  const url = new URL(req.url);
  const childId = url.searchParams.get("child_id");
  const from = url.searchParams.get("from");
  const to = url.searchParams.get("to");
  if (!childId || !from || !to) {
    return error(400, "bad_request", "child_id, from, dan to wajib");
  }

  // Rentang dibatasi: laporan panjang bukan kebutuhan layar, dan permintaan
  // tanpa batas bisa membebani database.
  const fromMs = Date.parse(from);
  const toMs = Date.parse(to);
  if (Number.isNaN(fromMs) || Number.isNaN(toMs)) {
    return error(400, "bad_request", "Tanggal harus berformat YYYY-MM-DD");
  }
  if (toMs < fromMs) return error(400, "bad_request", "to harus setelah from");
  if (toMs - fromMs > 31 * DAY_MS) {
    return error(400, "bad_request", "Rentang maksimal 31 hari");
  }

  const db = serviceClient();

  // Kepemilikan anak diperiksa eksplisit: service role melewati RLS.
  const { data: child } = await db
    .from("children")
    .select("id, families!inner(owner_id)")
    .eq("id", childId)
    .single();
  if (!child || (child as any).families?.owner_id !== claims.sub) {
    return error(403, "forbidden", "Anak bukan milik akun ini");
  }

  const { data, error: dbErr } = await db
    .from("usage_daily")
    .select("day, package_name, total_ms")
    .eq("child_id", childId)
    .gte("day", from)
    .lte("day", to)
    .order("day", { ascending: true });
  if (dbErr) return error(500, "internal", "Gagal membaca laporan");

  // Kelompokkan per hari. Hari tanpa baris **tidak** dibuatkan entri nol:
  // "belum ada data" harus berbeda dari "pemakaian nol" (Larangan L8).
  const perHari = new Map<string, { total: number; byPackage: any[] }>();
  for (const row of data ?? []) {
    const day = String((row as any).day);
    const entry = perHari.get(day) ?? { total: 0, byPackage: [] };
    const ms = Number((row as any).total_ms ?? 0);
    entry.total += ms;
    entry.byPackage.push({ package_name: (row as any).package_name, total_ms: ms });
    perHari.set(day, entry);
  }

  const days = [...perHari.entries()].map(([day, v]) => ({
    day,
    total_ms: v.total,
    by_package: v.byPackage.sort((a, b) => b.total_ms - a.total_ms),
  }));

  return json({ days });
});
