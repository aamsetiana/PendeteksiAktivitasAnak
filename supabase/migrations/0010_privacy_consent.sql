-- =============================================================================
--  0010_privacy_consent.sql — Persetujuan privasi tercatat di server
--
--  **Celah yang ditutup:** `RANCANGAN.md` §10.1, `PRD.md` FR-01 AC2, dan
--  `SECURITY-PRIVACY.md` §2 menjanjikan persetujuan orang tua/wali **dicatat**
--  (versi kebijakan + waktu + identitas pemberi). Sebelum ini centang "Saya
--  setuju Kebijakan Privasi & UU PDP" hanya hidup di memori layar masuk lalu
--  hilang begitu layar ditutup: tidak ada bukti siapa menyetujui versi
--  kebijakan mana, kapan. Padahal persetujuan itu adalah **dasar pemrosesan**
--  data anak menurut UU PDP No. 27/2022 — tanpa catatan, tidak ada yang bisa
--  ditunjukkan bila diminta.
--
--  **Kenapa satu baris per (akun, versi), bukan satu baris per akun:** orang tua
--  bisa menyetujui versi kebijakan yang berbeda dari waktu ke waktu. Baris lama
--  tidak ditimpa — riwayat persetujuan itulah buktinya. `unique (user_id,
--  policy_version)` membuat permintaan ulang (retry setelah jaringan putus)
--  idempoten, bukan baris kembar.
--
--  **Kenapa tabel ini tanpa akses tulis dari aplikasi:** satu-satunya penulis
--  adalah Edge Function `privacy-consent` (service role) yang mengambil
--  identitas pemberi dari sesi terverifikasi. Bila klien boleh menulis langsung
--  lewat PostgREST, kolom `consented_email` bisa diisi apa saja dan catatan
--  persetujuan berhenti menjadi bukti.
-- =============================================================================

create table if not exists privacy_consents (
    id uuid primary key default gen_random_uuid(),
    -- Identitas pemberi persetujuan: akun orang tua pemilik sesi.
    user_id uuid not null references auth.users (id) on delete cascade,
    -- Email pada saat persetujuan diberikan, diambil server dari sesi (bukan
    -- dari body permintaan). Disimpan terpisah karena email akun bisa berubah;
    -- catatan persetujuan harus tetap menyebut siapa yang menyetujui waktu itu.
    consented_email text,
    -- Versi teks kebijakan yang benar-benar ditampilkan aplikasi saat orang tua
    -- mencentang. Server TIDAK menaikkannya sendiri ke versi terbaru: mencatat
    -- "versi 2" untuk orang yang membaca teks versi 1 adalah catatan palsu.
    policy_version text not null
        check (policy_version ~ '^[0-9]+(\.[0-9]+)*$' and char_length(policy_version) <= 20),
    consented_at timestamptz not null default now(),
    unique (user_id, policy_version)
);

comment on table privacy_consents is
    'Riwayat persetujuan kebijakan privasi orang tua (UU PDP: dasar pemrosesan).';
comment on column privacy_consents.policy_version is
    'Versi teks kebijakan yang ditampilkan aplikasi saat persetujuan diberikan.';

create index if not exists idx_privacy_consents_user
    on privacy_consents (user_id, consented_at desc);

-- -----------------------------------------------------------------------------
--  RLS: orang tua hanya melihat persetujuannya sendiri; perangkat anak tidak
--  melihat apa pun.
--
--  Tidak ada policy INSERT/UPDATE/DELETE: catatan persetujuan bersifat
--  append-only dan hanya ditulis Edge Function lewat service role. Baris yang
--  bisa disunting pemiliknya bukan bukti persetujuan.
--
--  `current_device_id() is null` menjaga token perangkat (yang juga punya
--  `auth.uid()` sendiri) tidak pernah menyentuh tabel ini — sama seperti
--  `device_tokens`/`audit_log` yang tertutup untuk JWT perangkat.
-- -----------------------------------------------------------------------------
alter table privacy_consents enable row level security;

drop policy if exists privacy_consents_owner_read on privacy_consents;
create policy privacy_consents_owner_read on privacy_consents
    for select using (user_id = auth.uid() and current_device_id() is null);

-- -----------------------------------------------------------------------------
--  Jejak audit.
--
--  `audit_log` adalah tempat akuntabilitas (SECURITY-PRIVACY.md §2). Trigger
--  dipakai, bukan insert dari Edge Function, supaya jalur penulisan mana pun
--  (termasuk skrip perbaikan manual) ikut tercatat.
-- -----------------------------------------------------------------------------
create or replace function log_privacy_consent()
returns trigger language plpgsql security definer set search_path = public as $$
begin
    insert into audit_log (actor_id, family_id, action, target, detail)
    values (
        new.user_id,
        (select id from families where owner_id = new.user_id limit 1),
        'consent',
        'privacy_consents',
        jsonb_build_object(
            'policy_version', new.policy_version,
            'consented_at', new.consented_at
        )
    );
    return new;
end;
$$;

drop trigger if exists trg_privacy_consents_audit on privacy_consents;
create trigger trg_privacy_consents_audit
    after insert on privacy_consents
    for each row execute function log_privacy_consent();
