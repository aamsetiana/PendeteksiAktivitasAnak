-- =============================================================================
--  0003_triggers.sql — Trigger versi aturan + audit perubahan
--  Sumber: DATABASE.md §5.
-- =============================================================================

-- Naikkan policy_meta.version setiap aturan berubah.
create or replace function bump_policy_version()
returns trigger language plpgsql security definer set search_path = public as $$
declare
    cid uuid;
begin
    cid := coalesce(new.child_id, old.child_id);
    insert into policy_meta (child_id, version, updated_at)
        values (cid, 1, now())
    on conflict (child_id) do update
        set version = policy_meta.version + 1,
            updated_at = now();
    return coalesce(new, old);
end;
$$;

-- Catat perubahan aturan ke audit_log.
create or replace function log_policy_change()
returns trigger language plpgsql security definer set search_path = public as $$
begin
    insert into audit_log (actor_id, family_id, action, target, detail)
    values (
        auth.uid(),
        child_family(coalesce(new.child_id, old.child_id)),
        tg_op,
        tg_table_name,
        to_jsonb(coalesce(new, old))
    );
    return coalesce(new, old);
end;
$$;

-- Pasang dua trigger ke setiap tabel aturan.
do $$
declare
    t text;
begin
    foreach t in array array['app_rules', 'category_rules', 'web_rules', 'web_category_policy', 'schedules'] loop
        execute format('drop trigger if exists trg_%s_ver on %I;', t, t);
        execute format(
            'create trigger trg_%s_ver after insert or update or delete on %I for each row execute function bump_policy_version();',
            t, t);

        execute format('drop trigger if exists trg_%s_audit on %I;', t, t);
        execute format(
            'create trigger trg_%s_audit after insert or update or delete on %I for each row execute function log_policy_change();',
            t, t);
    end loop;
end $$;
