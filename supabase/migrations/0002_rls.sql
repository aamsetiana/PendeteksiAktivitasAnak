-- =============================================================================
--  0002_rls.sql — Row Level Security untuk semua tabel
--  Sumber: DATABASE.md §4 (matriks RLS). Default: deny semua, kecuali policy.
--  Token device di klaim JWT: request.jwt.claims->>'device_id'.
-- =============================================================================

-- ---------- Fungsi bantu ----------
create or replace function is_family_owner(fid uuid)
returns boolean language sql stable security definer set search_path = public as $$
    select exists (
        select 1 from families f
        where f.id = fid and f.owner_id = auth.uid()
    );
$$;

create or replace function child_family(child uuid)
returns uuid language sql stable security definer set search_path = public as $$
    select family_id from children where id = child;
$$;

-- Klaim device_id dari JWT (null bila bukan sesi perangkat).
create or replace function current_device_id()
returns uuid language sql stable as $$
    select nullif(current_setting('request.jwt.claims', true)::json ->> 'device_id', '')::uuid;
$$;

-- Apakah device ini milik anak tersebut?
create or replace function device_owns_child(p_child uuid)
returns boolean language sql stable security definer set search_path = public as $$
    select exists (
        select 1 from devices d
        where d.id = current_device_id() and d.child_id = p_child
    );
$$;

-- =============================================================================
--  families
-- =============================================================================
alter table families enable row level security;

drop policy if exists families_owner_select on families;
create policy families_owner_select on families
    for select using (owner_id = auth.uid());

drop policy if exists families_owner_update on families;
create policy families_owner_update on families
    for update using (owner_id = auth.uid())
    with check (owner_id = auth.uid());

drop policy if exists families_owner_insert on families;
create policy families_owner_insert on families
    for insert with check (owner_id = auth.uid());

-- =============================================================================
--  children
-- =============================================================================
alter table children enable row level security;

drop policy if exists children_owner on children;
create policy children_owner on children
    for all using (is_family_owner(family_id))
    with check (is_family_owner(family_id));

drop policy if exists children_device_read on children;
create policy children_device_read on children
    for select using (device_owns_child(id));

-- =============================================================================
--  devices
-- =============================================================================
alter table devices enable row level security;

drop policy if exists devices_owner on devices;
create policy devices_owner on devices
    for all using (is_family_owner(child_family(child_id)))
    with check (is_family_owner(child_family(child_id)));

drop policy if exists devices_self_read on devices;
create policy devices_self_read on devices
    for select using (id = current_device_id());

drop policy if exists devices_self_update on devices;
create policy devices_self_update on devices
    for update using (id = current_device_id())
    with check (id = current_device_id());

-- =============================================================================
--  Tabel aturan: baca pemilik + baca device anaknya
--  (app_rules, category_rules, web_rules, web_category_policy, schedules, policy_meta)
-- =============================================================================
do $$
declare
    t text;
begin
    foreach t in array array['app_rules', 'category_rules', 'web_rules', 'web_category_policy', 'schedules', 'policy_meta'] loop
        execute format('alter table %I enable row level security;', t);

        execute format('drop policy if exists %I on %I;', t || '_owner', t);
        execute format(
            'create policy %I on %I for all using (is_family_owner(child_family(child_id))) with check (is_family_owner(child_family(child_id)));',
            t || '_owner', t);

        execute format('drop policy if exists %I on %I;', t || '_device_read', t);
        execute format(
            'create policy %I on %I for select using (device_owns_child(child_id));',
            t || '_device_read', t);
    end loop;
end $$;

-- =============================================================================
--  access_requests
-- =============================================================================
alter table access_requests enable row level security;

drop policy if exists access_requests_owner on access_requests;
create policy access_requests_owner on access_requests
    for select using (is_family_owner(child_family(child_id)));

drop policy if exists access_requests_owner_update on access_requests;
create policy access_requests_owner_update on access_requests
    for update using (is_family_owner(child_family(child_id)))
    with check (is_family_owner(child_family(child_id)));

drop policy if exists access_requests_device_insert on access_requests;
create policy access_requests_device_insert on access_requests
    for insert with check (device_owns_child(child_id));

drop policy if exists access_requests_device_read on access_requests;
create policy access_requests_device_read on access_requests
    for select using (device_owns_child(child_id));

-- =============================================================================
--  time_grants
-- =============================================================================
alter table time_grants enable row level security;

drop policy if exists time_grants_owner on time_grants;
create policy time_grants_owner on time_grants
    for all using (is_family_owner(child_family(child_id)))
    with check (is_family_owner(child_family(child_id)));

drop policy if exists time_grants_device_read on time_grants;
create policy time_grants_device_read on time_grants
    for select using (device_owns_child(child_id));

-- =============================================================================
--  app_events / web_events
-- =============================================================================
alter table app_events enable row level security;

drop policy if exists app_events_device_insert on app_events;
create policy app_events_device_insert on app_events
    for insert with check (device_id = current_device_id());

drop policy if exists app_events_owner_read on app_events;
create policy app_events_owner_read on app_events
    for select using (
        exists (
            select 1 from devices d
            join children c on c.id = d.child_id
            where d.id = app_events.device_id and is_family_owner(c.family_id)
        )
    );

drop policy if exists app_events_device_read on app_events;
create policy app_events_device_read on app_events
    for select using (device_id = current_device_id());

alter table web_events enable row level security;

drop policy if exists web_events_device_insert on web_events;
create policy web_events_device_insert on web_events
    for insert with check (device_id = current_device_id());

drop policy if exists web_events_owner_read on web_events;
create policy web_events_owner_read on web_events
    for select using (
        exists (
            select 1 from devices d
            join children c on c.id = d.child_id
            where d.id = web_events.device_id and is_family_owner(c.family_id)
        )
    );

drop policy if exists web_events_device_read on web_events;
create policy web_events_device_read on web_events
    for select using (device_id = current_device_id());

-- =============================================================================
--  usage_daily (baca keluarga; tulis oleh cron/service role)
-- =============================================================================
alter table usage_daily enable row level security;

drop policy if exists usage_daily_owner_read on usage_daily;
create policy usage_daily_owner_read on usage_daily
    for select using (is_family_owner(child_family(child_id)));

-- =============================================================================
--  alerts
-- =============================================================================
alter table alerts enable row level security;

drop policy if exists alerts_owner on alerts;
create policy alerts_owner on alerts
    for select using (is_family_owner(child_family(child_id)));

drop policy if exists alerts_owner_update on alerts;
create policy alerts_owner_update on alerts
    for update using (is_family_owner(child_family(child_id)))
    with check (is_family_owner(child_family(child_id)));

-- =============================================================================
--  device_tokens & audit_log  (tanpa akses via JWT; hanya service role/Edge Functions)
-- =============================================================================
alter table device_tokens enable row level security;
alter table audit_log enable row level security;

drop policy if exists audit_log_owner_read on audit_log;
create policy audit_log_owner_read on audit_log
    for select using (is_family_owner(family_id));

-- =============================================================================
--  pairing_codes: hanya service role (Edge Function redeem). Tanpa policy = deny.
-- =============================================================================
alter table pairing_codes enable row level security;
