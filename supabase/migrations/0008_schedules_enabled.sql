-- =============================================================================
--  0008_schedules_enabled.sql — Sakelar aktif/nonaktif per jadwal
--
--  Desain tab Jadwal (`desain/ui/orangtua-jadwal.png`) menampilkan sakelar pada
--  tiap jadwal. Orang tua mematikannya saat libur tanpa menghapus jadwal yang
--  sudah disusun — menghapus lalu menyusun ulang berarti mengetik hari dan jam
--  lagi.
--
--  **Mengapa kolom, bukan menghapus baris:** `PolicyEngine` hanya melihat jadwal
--  yang aktif; jadwal nonaktif tetap tersimpan sebagai aturan yang bisa
--  dinyalakan lagi. `enabled = false` berarti jadwal itu **tidak ditegakkan**,
--  bukan "ditegakkan sebagian".
--
--  Trigger `trg_schedules_ver`/`trg_schedules_audit` (`0003_triggers.sql`) sudah
--  terpasang di tabel ini, jadi perubahan `enabled` ikut menaikkan
--  `policy_meta.version` dan tercatat di `audit_log` tanpa trigger baru.
-- =============================================================================

alter table schedules
    add column if not exists enabled boolean not null default true;

comment on column schedules.enabled is
    'FALSE = jadwal disimpan tetapi tidak ditegakkan (sakelar di tab Jadwal).';
