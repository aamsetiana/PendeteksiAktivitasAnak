-- =============================================================================
--  seed.sql — Data contoh untuk pengembangan lokal (supabase db reset).
--  JANGAN dijalankan di produksi. Membuat 1 keluarga demo + 1 anak + aturan.
-- =============================================================================

-- Keluarga demo (owner_id sengaja null: tidak terhubung ke auth.users nyata).
insert into families (id, owner_id)
values ('00000000-0000-0000-0000-000000000001', null)
on conflict (id) do nothing;

insert into children (id, family_id, name, birth_year, age_profile)
values ('00000000-0000-0000-0000-0000000000aa',
        '00000000-0000-0000-0000-000000000001',
        'Anak Demo', 2016, 'sd_awal')
on conflict (id) do nothing;

insert into policy_meta (child_id, version)
values ('00000000-0000-0000-0000-0000000000aa', 1)
on conflict (child_id) do nothing;

insert into app_rules (child_id, package_name, app_label, category, status, daily_limit_min)
values
    ('00000000-0000-0000-0000-0000000000aa', 'com.duolingo', 'Duolingo', 'education', 'allowed', null),
    ('00000000-0000-0000-0000-0000000000aa', 'com.mobile.legends', 'Mobile Legends', 'games', 'blocked', null)
on conflict (child_id, package_name) do nothing;

insert into category_rules (child_id, category, status, daily_limit_min)
values
    ('00000000-0000-0000-0000-0000000000aa', 'social', 'blocked', null),
    ('00000000-0000-0000-0000-0000000000aa', 'video', 'limited', 60)
on conflict (child_id, category) do nothing;

insert into web_rules (child_id, domain, status)
values ('00000000-0000-0000-0000-0000000000aa', 'sekolah.example.id', 'allow')
on conflict (child_id, domain) do nothing;

insert into schedules (child_id, name, days, start_time, end_time, mode, allowed_packages)
values (
    '00000000-0000-0000-0000-0000000000aa',
    'Jam Belajar',
    array[1, 2, 3, 4, 5],
    '15:00', '17:00', 'allow_only',
    array['com.duolingo']
);
