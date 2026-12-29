package id.penjagaanak.core.data.consent

/**
 * Satu bagian teks Kebijakan Privasi untuk ditampilkan di dalam aplikasi.
 *
 * Setiap bagian memiliki [id] unik yang selaras dengan jangkar pada salinan
 * publik (`docs/kebijakan-privasi.md` dan `docs/kebijakan-privasi.html`), agar
 * rujukan pengguna maupun uji anti-drift dapat memeriksa kesesuaiannya.
 */
data class PrivacyPolicySection(
    val id: String,
    val title: String,
    val paragraphs: List<String>,
    val bullets: List<String> = emptyList(),
)

/**
 * Sumber kebenaran teks Kebijakan Privasi versi yang ditampilkan aplikasi ini.
 *
 * **Mengapa disimpan di `core-data`:** layar masuk (`SignInScreen`) dan layar
 * Privasi (`PrivacyScreen`) harus menampilkan teks yang sama persis dengan
 * [PrivacyPolicy.VERSION] yang dicatat ke server. Menaruhnya di satu objek
 * mencegah kedua layar menampilkan isi yang berbeda, serta memungkinkan uji unit
 * memeriksa konsistensi terhadap `docs/kebijakan-privasi.md`,
 * `docs/kebijakan-privasi.html`, dan Edge Function `privacy-consent`.
 *
 * Setiap perubahan isi kebijakan wajib menaikkan [PrivacyPolicy.VERSION] dan
 * `CURRENT_POLICY_VERSION` di `supabase/functions/privacy-consent/index.ts`.
 */
object PrivacyPolicyDocument {
    /** Versi teks ini; selalu mengikuti [PrivacyPolicy.VERSION]. */
    val version: String get() = PrivacyPolicy.VERSION

    const val EFFECTIVE_DATE = "29 Desember 2026"
    const val TITLE = "Kebijakan Privasi Penjaga Anak"
    const val SUBTITLE =
        "Ringkas, transparan, dan tanpa penyadapan isi pesan atau layar anak. " +
            "Disusun mengacu pada UU PDP No. 27 Tahun 2022."
    const val CONTROLLER_NAME = "Pengelola Proyek Penjaga Anak"
    const val REPOSITORY_URL = "https://github.com/aamsetiana/PendeteksiAktivitasAnak"
    const val CONTACT_ISSUES_URL = "https://github.com/aamsetiana/PendeteksiAktivitasAnak/issues"
    const val PUBLIC_DOC_URL =
        "https://github.com/aamsetiana/PendeteksiAktivitasAnak/blob/main/docs/kebijakan-privasi.md"

    val sections: List<PrivacyPolicySection> = listOf(
        PrivacyPolicySection(
            id = "prinsip",
            title = "Ringkasan & Prinsip Utama",
            paragraphs = listOf(
                "Penjaga Anak adalah sistem kontrol orang tua untuk anak Sekolah Dasar yang " +
                    "terdiri atas dua aplikasi Android (Aplikasi Orang Tua dan Agen Anak) " +
                    "serta backend berbasis Supabase.",
                "Aplikasi ini bukan aplikasi mata-mata. Pemrosesan data dibatasi pada " +
                    "kebutuhan aturan waktu layar keluarga, dijalankan secara transparan " +
                    "di perangkat anak, dan menghormati hak Anda sebagai orang tua atau wali.",
            ),
            bullets = listOf(
                "Transparan: Agen Anak selalu menampilkan notifikasi tetap saat memantau pemakaian aplikasi dan tidak menyembunyikan ikon aplikasinya.",
                "Data minimal: hanya informasi aplikasi, durasi pemakaian, aturan, jadwal, dan status perlindungan perangkat.",
                "Tanpa iklan atau pelacak: tidak ada SDK iklan maupun analitik perilaku pihak ketiga di Agen Anak, dan data tidak dijual atau dimonetisasi.",
            ),
        ),
        PrivacyPolicySection(
            id = "pengendali",
            title = "Pengendali Data & Kanal Kontak",
            paragraphs = listOf(
                "Untuk repositori resmi ini ($REPOSITORY_URL), pengendali data adalah " +
                    "$CONTROLLER_NAME. Pertanyaan privasi, laporan celah keamanan non-sensitif, " +
                    "maupun permintaan terkait hak subjek data (termasuk penghapusan akun orang tua) " +
                    "dapat diajukan melalui GitHub Issues: $CONTACT_ISSUES_URL.",
                "Peringatan privasi: GitHub Issues bersifat publik. Jangan menuliskan kata sandi, " +
                    "token akses, nama lengkap anak, alamat email pribadi, tangkapan layar pribadi, " +
                    "atau isi berkas ekspor JSON di dalam issue publik.",
                "Jika seseorang memasang dan menjalankan server Supabase sendiri (self-host) " +
                    "dari kode sumber proyek ini, pengelola instansi server tersebut bertanggung " +
                    "jawab penuh sebagai pengendali data bagi keluarga yang memakai servernya.",
            ),
        ),
        PrivacyPolicySection(
            id = "persetujuan",
            title = "Dasar Pemrosesan & Persetujuan Orang Tua/Wali",
            paragraphs = listOf(
                "Pemrosesan data anak di Penjaga Anak didasarkan pada persetujuan eksplisit " +
                    "orang tua atau wali yang sah sesuai UU PDP No. 27 Tahun 2022 (termasuk " +
                    "ketentuan perlindungan data pribadi anak pada Pasal 25).",
                "Anda tidak dapat menggunakan Aplikasi Orang Tua sebelum mencentang persetujuan " +
                    "terhadap kebijakan ini. Saat Anda masuk atau mendaftar, server mencatat " +
                    "versi kebijakan yang Anda setujui, waktu persetujuan menurut jam server, " +
                    "serta alamat email akun pada tabel privacy_consents. Jika pencatatan ini " +
                    "gagal, sesi lokal langsung dibatalkan agar aplikasi tidak digunakan tanpa " +
                    "bukti persetujuan.",
                "Riwayat persetujuan yang tercatat di server dapat Anda periksa kapan saja " +
                    "di menu Lainnya, lalu Privasi & persetujuan.",
            ),
        ),
        PrivacyPolicySection(
            id = "data-disimpan",
            title = "Data yang Kami Kumpulkan & Simpan",
            paragraphs = listOf(
                "Hanya data yang dibutuhkan agar fitur kontrol orang tua bekerja yang dicatat " +
                    "oleh server dan perangkat:",
            ),
            bullets = listOf(
                "Akun orang tua: alamat email dan kredensial autentikasi yang dikelola Supabase Auth.",
                "Profil anak: nama panggilan atau nama anak, tahun lahir (opsional), dan profil usia (sd_awal atau sd_akhir).",
                "Informasi perangkat anak: model perangkat, versi aplikasi agen, mode perlindungan, status izin perlindungan (protection_ok), persentase baterai (bila terbaca sistem, jika tidak dikirim kosong), waktu terakhir melapor (last_seen), serta versi aturan yang telah diterapkan.",
                "Aturan, jadwal, dan izin sementara: aturan per aplikasi (nama paket, label atau kategori bila tersedia, status, batas menit harian), batas total harian seluruh aplikasi, jadwal beserta daftar paket yang diizinkan, permintaan izin anak beserta alasan singkat dan keputusan orang tua, serta izin sementara (time_grants).",
                "Aktivitas pemakaian aplikasi: nama paket aplikasi, jenis kejadian, durasi per sesi, waktu kejadian, tanggal lokal perangkat (local_day), dan ringkasan durasi harian (usage_daily). Skema server juga menyiapkan aturan domain (web_rules) dan log nama domain saja (web_events, tanpa URL lengkap atau isi halaman) untuk filter web di versi mendatang, namun fitur tersebut belum diaktifkan pada versi aplikasi saat ini.",
                "Audit dan peringatan: catatan perubahan aturan serta satu baris bukti penghapusan data anak (audit_log), dan peringatan status perangkat seperti perangkat berhenti melapor (alerts).",
                "Penyimpanan lokal di perangkat: token akses dan token penyegaran disimpan terenkripsi (EncryptedSharedPreferences dengan kunci di Android Keystore) di kedua aplikasi. Aplikasi Orang Tua menyimpan profil aktif (nama tampilan opsional, ID anak, nama anak) di DataStore. Agen Anak menyimpan salinan aturan offline (policy_snapshot), ringkasan pemakaian harian 30 hari (daily_usage), dan antrean event sementara (event_queue). Daftar aplikasi terpasang dibaca lokal untuk menyusun launcher anak dan tidak dikirim massal ke server.",
            ),
        ),
        PrivacyPolicySection(
            id = "data-tidak-diambil",
            title = "Data yang Tidak Pernah Kami Kumpulkan",
            paragraphs = listOf(
                "Sebagai batas etika dan prinsip minimisasi data, Penjaga Anak tidak pernah " +
                    "mengakses, membaca, atau mengirim data berikut:",
            ),
            bullets = listOf(
                "Isi pesan, obrolan, SMS, email, maupun daftar kontak.",
                "Tangkapan layar, rekaman layar, foto, kamera, maupun rekaman mikrofon.",
                "Ketukan tombol (keylogger) atau kata sandi anak.",
                "Isi halaman web atau URL lengkap di dalam lalu lintas HTTPS.",
                "Lokasi GPS secara real-time.",
                "Pengenal iklan atau SDK analitik pelacak perilaku pihak ketiga.",
            ),
        ),
        PrivacyPolicySection(
            id = "tujuan-izin",
            title = "Tujuan Pemrosesan & Izin Android",
            paragraphs = listOf(
                "Data di atas digunakan semata-mata untuk menegakkan aturan dan jadwal yang " +
                    "Anda tetapkan, menampilkan ringkasan durasi pemakaian harian, memproses " +
                    "permintaan tambahan waktu dari anak, dan memberi tahu apakah izin " +
                    "perlindungan di perangkat anak masih aktif.",
                "Izin Android yang benar-benar dipakai Agen Anak pada versi saat ini:",
            ),
            bullets = listOf(
                "Akses penggunaan (PACKAGE_USAGE_STATS): mengukur durasi pemakaian aplikasi agar batas waktu harian dan laporan durasi akurat.",
                "Daftar aplikasi (QUERY_ALL_PACKAGES): menampilkan aplikasi yang diizinkan di launcher anak. Daftar ini hanya diproses di perangkat.",
                "Layanan latar depan (FOREGROUND_SERVICE dan FOREGROUND_SERVICE_SPECIAL_USE): menjaga pencatatan pemakaian berjalan dengan notifikasi tetap yang terlihat oleh anak.",
                "Mulai ulang otomatis (RECEIVE_BOOT_COMPLETED): menghidupkan kembali layanan pemantau setelah HP anak dinyalakan ulang.",
                "Notifikasi (POST_NOTIFICATIONS): menampilkan notifikasi status pemantauan di HP anak (dan dipakai Aplikasi Orang Tua saat fitur notifikasi diaktifkan).",
                "Internet dan status jaringan (INTERNET dan ACCESS_NETWORK_STATE): menyinkronkan aturan, permintaan izin, laporan status perangkat, dan antrean event ke server.",
                "Belum dipakai pada versi ini: izin VPN DNS lokal (BIND_VPN_SERVICE), layanan Aksesibilitas (AccessibilityService), dan Device Admin atau Device Owner belum aktif di versi aplikasi saat ini.",
            ),
        ),
        PrivacyPolicySection(
            id = "retensi",
            title = "Jangka Waktu Penyimpanan (Retensi)",
            paragraphs = listOf(
                "Data tidak disimpan lebih lama dari keperluan fungsional dan akuntabilitas:",
            ),
            bullets = listOf(
                "Event mentah pemakaian (app_events dan web_events): dihapus otomatis setiap hari setelah masa retensi bawaan 30 hari. Pengelola server dapat mengaturnya dalam rentang 7 hingga 30 hari melalui pengaturan app.event_retention_days.",
                "Ringkasan durasi harian (usage_daily): disimpan lebih lama daripada event mentah untuk keperluan laporan riwayat, hingga Anda menghapus data anak.",
                "Peringatan perangkat (alerts): dihapus otomatis setiap hari setelah 90 hari.",
                "Riwayat lokal di HP anak (daily_usage): dibersihkan otomatis setelah 30 hari.",
                "Catatan persetujuan (privacy_consents) dan baris bukti penghapusan (audit_log): disimpan sebagai bukti dasar pemrosesan dan akuntabilitas kepatuhan.",
                "Cadangan mingguan server (backup): alur backup GitHub Actions menyimpan berkas dump terpisah selama 30 hari. Data yang baru dihapus dari server utama masih dapat tersisa di berkas cadangan lama sampai masa simpan 30 hari tersebut berakhir.",
            ),
        ),
        PrivacyPolicySection(
            id = "keamanan-pihak-ketiga",
            title = "Keamanan & Pemroses Data",
            paragraphs = listOf(
                "Seluruh komunikasi ke server menggunakan koneksi terenkripsi (TLS/HTTPS). " +
                    "Di sisi basis data, Row Level Security (RLS) memisahkan data antar keluarga " +
                    "sehingga akun lain tidak dapat membaca data anak Anda. Token perangkat anak " +
                    "dibatasi hanya untuk satu anak terkait, token lokal disimpan terenkripsi " +
                    "menggunakan Android Keystore, dan pencadangan otomatis OS Android dimatikan " +
                    "(allowBackup=false) pada kedua aplikasi.",
                "Infrastruktur backend proyek ini dirancang di atas Supabase (basis data Postgres, " +
                    "autentikasi, dan Edge Functions). Layanan push notification (Firebase Cloud " +
                    "Messaging) dan pelaporan error aplikasi (Crashlytics) belum terpasang pada " +
                    "versi aplikasi saat ini. Jika salah satu layanan tersebut ditambahkan di rilis " +
                    "berikutnya, kebijakan ini akan diperbarui lebih dulu sebelum digunakan.",
                "Kami tidak membagikan atau menjual data pribadi Anda maupun anak Anda kepada " +
                    "jaringan iklan atau pialang data.",
            ),
        ),
        PrivacyPolicySection(
            id = "hak-anda",
            title = "Hak Anda sebagai Orang Tua/Wali",
            paragraphs = listOf(
                "Sesuai UU PDP No. 27 Tahun 2022, Anda dapat menjalankan hak atas data Anda " +
                    "dan anak Anda melalui fitur berikut:",
            ),
            bullets = listOf(
                "Hak informasi dan riwayat persetujuan: baca teks lengkap kebijakan ini serta lihat versi dan waktu persetujuan yang tercatat di server melalui menu Lainnya, lalu Privasi & persetujuan.",
                "Hak akses dan ekspor data: unduh salinan data anak dalam format JSON melalui menu Lainnya, lalu Data anak, kemudian Ekspor data. Berkas disimpan ke lokasi yang Anda pilih di perangkat. Kredensial push perangkat (fcm_token) tidak pernah ikut diekspor. Event mentah dibatasi maksimal 2.000 baris terbaru per jenis agar berkas tetap dapat diproses HP, dan pemotongan tersebut dinyatakan apa adanya lewat kolom events_truncated dan events_total.",
                "Hak hapus permanen data anak: hapus seluruh data satu anak dalam satu transaksi melalui menu Lainnya, lalu Data anak, kemudian Hapus permanen data anak. Profil anak, perangkat, aturan, jadwal, permintaan izin, izin sementara, event mentah, ringkasan harian, peringatan, baris audit lama milik anak, serta akun autentikasi perangkat anak ikut dihapus. Server menyisakan satu baris bukti penghapusan di audit_log berisi waktu, aktor, jumlah baris yang terhapus, dan ID anak tanpa nama anak. Bila penghapusan akun autentikasi perangkat gagal, aplikasi melaporkannya apa adanya.",
                "Penghapusan akun orang tua dan penarikan persetujuan: fitur penghapusan akun orang tua secara mandiri belum tersedia di dalam aplikasi. Untuk sementara, hapus data anak Anda melalui aplikasi, lalu ajukan permintaan penghapusan akun melalui $CONTACT_ISSUES_URL tanpa mencantumkan kata sandi, token, atau data pribadi sensitif di issue publik.",
            ),
        ),
        PrivacyPolicySection(
            id = "perubahan",
            title = "Perubahan Kebijakan Privasi",
            paragraphs = listOf(
                "Setiap perubahan isi kebijakan ini akan menaikkan nomor versi dan memperbarui " +
                    "tanggal berlaku. Aplikasi hanya mencatat persetujuan terhadap versi teks " +
                    "yang benar-benar ditampilkan kepada Anda.",
                "Jika versi kebijakan pada aplikasi lebih baru daripada catatan persetujuan " +
                    "di server, layar Privasi & persetujuan akan memberi tahu status tersebut " +
                    "agar Anda dapat membaca isi terbaru dan memberikan persetujuan ulang.",
            ),
        ),
    )
}
