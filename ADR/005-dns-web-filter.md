# ADR-005: Filter Web Berbasis DNS Lokal (VpnService)

- Status: Accepted
- Tanggal: 2026-01-01

## Konteks
Perlu memfilter situs tanpa meneruskan data ke server VPN, dan tetap murah.

## Keputusan
`VpnService` membuat TUN lokal, hanya menangani DNS query. Domain dicek ke PolicyEngine. Block → NXDOMAIN/halaman kunci. SafeSearch via DNS rewrite. Blocklist dari CDN statis.

## Alasan
- Hemat server & kuota; data tidak keluar.
- Cukup untuk kategori domain.

## Konsekuensi
- Tidak menyaring konten di dalam HTTPS/bundel aplikasi → batas yang harus dikomunikasikan jujur.
- Perlu deteksi VPN dicabut (`onRevoke`).
- Bisa dipaksa always-on di mode Device Owner.
