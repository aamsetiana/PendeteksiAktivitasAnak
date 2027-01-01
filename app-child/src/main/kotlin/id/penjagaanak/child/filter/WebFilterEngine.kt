package id.penjagaanak.child.filter

import id.penjagaanak.core.policy.PolicyEngine
import id.penjagaanak.core.policy.PolicyInput
import id.penjagaanak.core.policy.PolicyRules
import id.penjagaanak.core.policy.ReasonCode
import id.penjagaanak.core.policy.RuleStatus
import id.penjagaanak.core.policy.ScheduleMode
import id.penjagaanak.core.policy.TargetType
import id.penjagaanak.core.policy.TimeGrant
import java.time.Instant
import java.time.ZoneId

/** Mode evaluasi default untuk domain yang tidak cocok aturan eksplisit. */
enum class WebFilterMode {
    /** Mode standar FR-10/ADR-005: izinkan domain aman, blokir daftar & aturan blokir. */
    BLOCKLIST_FIRST,

    /** Mode ketat ADR-002: hanya izinkan emergency, webAllow, dan grant aktif. */
    ALLOWLIST_ONLY,
}

/** Input tunggal evaluasi filter web DNS lokal. */
data class WebFilterInput(
    val domain: String,
    val rules: PolicyRules,
    val grants: List<TimeGrant> = emptyList(),
    val tamperLocked: Boolean = false,
    val isEmergencyTarget: Boolean = false,
    val now: Instant,
    val zone: ZoneId,
    val mode: WebFilterMode = WebFilterMode.BLOCKLIST_FIRST,
    val safeSearchEnabled: Boolean = true,
    val enforceYoutubeRestricted: Boolean = true,
)

/** Keputusan akhir mesin filter web untuk satu domain. */
sealed interface WebFilterDecision {
    data class Allow(
        val domain: String,
        val reason: ReasonCode,
    ) : WebFilterDecision

    data class RewriteSafeSearch(
        val domain: String,
        val rewriteHost: String,
        val provider: SafeSearchProvider,
        val reason: ReasonCode,
    ) : WebFilterDecision

    data class Block(
        val domain: String,
        val reason: ReasonCode,
        val matchedRule: String? = null,
    ) : WebFilterDecision
}

/**
 * Mesin keputusan filter web DNS lokal (RANCANGAN §3.3, PRD FR-10, ADR-005).
 *
 * TODO(fase-4): belum ada pemanggil di produksi. Mesin ini baru akan dipakai
 * `VpnDnsService` saat filter web diaktifkan (ROADMAP Fase 4: "VPN DNS lokal +
 * blocklist"). Sampai saat itu ia hanya diuji unit test.
 *
 * Urutan evaluasi dibuat deterministik dan fail-safe (Larangan L6):
 * 1. Domain rusak/tidak valid -> `Block(UNKNOWN_TARGET)`
 * 2. Allowlist darurat -> `Allow(EMERGENCY_ALLOWLIST)` (menang bahkan saat tamper)
 * 3. Tamper lock -> `Block(TAMPER_LOCKED)`
 * 4. Jadwal aktif `LOCK_ALL` -> `Block(SCHEDULE_BLOCK)`
 * 5. `webAllow` vs `webBlock` (paling spesifik menang; seri dimenangkan `webAllow`)
 * 6. `TimeGrant` aktif (menang atas `webBlock` dan blocklist karena izin domain
 *    dari server hanya menulis `time_grants`, API.md §4)
 * 7. `webBlock` yang cocok
 * 8. `DomainBlocklist` (kecuali kategori secara eksplisit `ALLOWED`)
 * 9. Default mode (`ALLOWLIST_ONLY` via [PolicyEngine] -> BLOCK; `BLOCKLIST_FIRST` -> ALLOW)
 */
class WebFilterEngine(
    private val blocklist: DomainBlocklist = DomainBlocklist.EMPTY,
    private val policyEngine: PolicyEngine = PolicyEngine(),
) {

    fun evaluate(input: WebFilterInput): WebFilterDecision {
        // 1. Fail-safe: domain rusak tidak pernah diteruskan ke upstream.
        val normalized = DomainName.normalize(input.domain)
            ?: return WebFilterDecision.Block(input.domain, ReasonCode.UNKNOWN_TARGET)

        // 2. Allowlist darurat tetap dibuka agar koneksi kontrol/darurat tidak mati.
        val isEmergency = input.isEmergencyTarget ||
            DomainName.matchesAny(normalized, input.rules.emergencyAllowlist) != null
        if (isEmergency) {
            return WebFilterDecision.Allow(normalized, ReasonCode.EMERGENCY_ALLOWLIST)
        }

        // 3. Mode lockdown karena tamper.
        if (input.tamperLocked) {
            return WebFilterDecision.Block(normalized, ReasonCode.TAMPER_LOCKED)
        }

        // 4. Hanya jadwal LOCK_ALL yang mengunci seluruh DNS. Jadwal ALLOW_ONLY
        // (mis. Jam Belajar untuk aplikasi Duolingo/Wikipedia) sengaja dibiarkan
        // agar aplikasi belajar yang diizinkan tetap bisa mengakses internet.
        val lockAllSchedule = input.rules.schedules.firstOrNull {
            it.mode == ScheduleMode.LOCK_ALL && it.isActiveAt(input.now, input.zone)
        }
        if (lockAllSchedule != null) {
            return WebFilterDecision.Block(
                domain = normalized,
                reason = ReasonCode.SCHEDULE_BLOCK,
                matchedRule = lockAllSchedule.id,
            )
        }

        // 5. Aturan domain orang tua: pilih yang paling spesifik; seri -> webAllow.
        val allowMatch = DomainName.matchesAny(normalized, input.rules.webAllow)
        val blockMatch = DomainName.matchesAny(normalized, input.rules.webBlock)
        if (allowMatch != null && (blockMatch == null || allowMatch.length >= blockMatch.length)) {
            return allowOrSafeSearch(normalized, ReasonCode.WEB_ALLOWLIST, input)
        }

        // 6. Grant sementara aktif menang atas webBlock dan blocklist.
        val activeGrantTargets = input.grants
            .asSequence()
            .filter { it.expiresAt.isAfter(input.now) }
            .mapTo(HashSet()) { it.target }
        if (DomainName.matchesAny(normalized, activeGrantTargets) != null) {
            return allowOrSafeSearch(normalized, ReasonCode.TIME_GRANT, input)
        }

        // 7. Aturan blokir domain orang tua.
        if (blockMatch != null) {
            return WebFilterDecision.Block(
                domain = normalized,
                reason = ReasonCode.WEB_BLOCKLIST,
                matchedRule = "web_block:$blockMatch",
            )
        }

        // 8. Blocklist lokal + pengecualian kategori eksplisit `ALLOWED`.
        val blocklistHit = blocklist.match(normalized)
        if (blocklistHit != null) {
            val categoryStatus = input.rules.webCategoryRules[blocklistHit.category]
            if (categoryStatus == RuleStatus.ALLOWED) {
                return allowOrSafeSearch(normalized, ReasonCode.CATEGORY_ALLOW, input)
            }
            return WebFilterDecision.Block(
                domain = normalized,
                reason = ReasonCode.WEB_BLOCKLIST,
                matchedRule = "blocklist:${blocklistHit.category}:${blocklistHit.matchedDomain}",
            )
        }

        // 9. Fallback sesuai mode.
        if (input.mode == WebFilterMode.ALLOWLIST_ONLY) {
            val result = policyEngine.evaluate(
                PolicyInput(
                    now = input.now,
                    zone = input.zone,
                    targetType = TargetType.DOMAIN,
                    target = normalized,
                    category = null,
                    tamperLocked = false,
                    grants = emptyList(),
                    // Jadwal ALLOW_ONLY tidak memblokir DNS di sini; delegasi hanya
                    // untuk menjaga keputusan default konsisten dengan PolicyEngine.
                    rules = input.rules.copy(schedules = emptyList()),
                    usageTodayMs = 0L,
                ),
            )
            return WebFilterDecision.Block(normalized, result.reason, result.matchedRule)
        }

        return allowOrSafeSearch(normalized, ReasonCode.AGE_PROFILE_DEFAULT_ALLOW, input)
    }

    private fun allowOrSafeSearch(
        normalizedDomain: String,
        reason: ReasonCode,
        input: WebFilterInput,
    ): WebFilterDecision {
        if (input.safeSearchEnabled) {
            val safeTarget = SafeSearchRewriter.rewrite(
                domain = normalizedDomain,
                enforceYoutubeRestricted = input.enforceYoutubeRestricted,
            )
            if (safeTarget != null) {
                return WebFilterDecision.RewriteSafeSearch(
                    domain = normalizedDomain,
                    rewriteHost = safeTarget.rewriteHost,
                    provider = safeTarget.provider,
                    reason = reason,
                )
            }
        }
        return WebFilterDecision.Allow(normalizedDomain, reason)
    }
}

/** Aksi lapisan transportasi DNS untuk satu datagram masuk. */
sealed interface DnsFilterAction {
    data object DropMalformed : DnsFilterAction

    data class Forward(
        val query: DnsQuery,
        val reason: ReasonCode,
    ) : DnsFilterAction

    data class ForwardRewritten(
        val originalQuery: DnsQuery,
        val rewrittenDomain: String,
        val upstreamQueryPacket: ByteArray,
        val provider: SafeSearchProvider,
        val reason: ReasonCode,
    ) : DnsFilterAction {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is ForwardRewritten) return false
            return originalQuery == other.originalQuery &&
                rewrittenDomain == other.rewrittenDomain &&
                upstreamQueryPacket.contentEquals(other.upstreamQueryPacket) &&
                provider == other.provider &&
                reason == other.reason
        }

        override fun hashCode(): Int {
            var result = originalQuery.hashCode()
            result = 31 * result + rewrittenDomain.hashCode()
            result = 31 * result + upstreamQueryPacket.contentHashCode()
            result = 31 * result + provider.hashCode()
            result = 31 * result + reason.hashCode()
            return result
        }
    }

    data class RespondBlocked(
        val query: DnsQuery,
        val responsePacket: ByteArray,
        val reason: ReasonCode,
        val matchedRule: String?,
    ) : DnsFilterAction {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is RespondBlocked) return false
            return query == other.query &&
                responsePacket.contentEquals(other.responsePacket) &&
                reason == other.reason &&
                matchedRule == other.matchedRule
        }

        override fun hashCode(): Int {
            var result = query.hashCode()
            result = 31 * result + responsePacket.contentHashCode()
            result = 31 * result + reason.hashCode()
            result = 31 * result + (matchedRule?.hashCode() ?: 0)
            return result
        }
    }
}

/**
 * Mengubah datagram DNS mentah menjadi aksi filter yang siap dieksekusi oleh
 * `VpnDnsService` pada task lanjutan.
 */
class DnsRequestProcessor(
    private val filterEngine: WebFilterEngine,
) {

    fun process(
        packet: ByteArray,
        length: Int,
        rules: PolicyRules,
        grants: List<TimeGrant>,
        tamperLocked: Boolean,
        now: Instant,
        zone: ZoneId,
        mode: WebFilterMode = WebFilterMode.BLOCKLIST_FIRST,
        safeSearchEnabled: Boolean = true,
        enforceYoutubeRestricted: Boolean = true,
    ): DnsFilterAction {
        val query = DnsPacket.parseQuery(packet, length) ?: return DnsFilterAction.DropMalformed
        val decision = filterEngine.evaluate(
            WebFilterInput(
                domain = query.question.domain,
                rules = rules,
                grants = grants,
                tamperLocked = tamperLocked,
                now = now,
                zone = zone,
                mode = mode,
                safeSearchEnabled = safeSearchEnabled,
                enforceYoutubeRestricted = enforceYoutubeRestricted,
            ),
        )

        return when (decision) {
            is WebFilterDecision.Block -> DnsFilterAction.RespondBlocked(
                query = query,
                responsePacket = DnsPacket.buildNxDomainResponse(query),
                reason = decision.reason,
                matchedRule = decision.matchedRule,
            )

            is WebFilterDecision.RewriteSafeSearch -> {
                val rewrittenPacket = DnsPacket.buildQuery(
                    transactionId = query.transactionId,
                    domain = decision.rewriteHost,
                    qtype = query.question.qtype,
                    qclass = query.question.qclass,
                ) ?: return DnsFilterAction.RespondBlocked(
                    // Fail-safe: bila query SafeSearch gagal dibangun, jangan teruskan domain asli.
                    query = query,
                    responsePacket = DnsPacket.buildNxDomainResponse(query),
                    reason = decision.reason,
                    matchedRule = "safesearch_encode_error:${decision.rewriteHost}",
                )
                DnsFilterAction.ForwardRewritten(
                    originalQuery = query,
                    rewrittenDomain = decision.rewriteHost,
                    upstreamQueryPacket = rewrittenPacket,
                    provider = decision.provider,
                    reason = decision.reason,
                )
            }

            is WebFilterDecision.Allow -> DnsFilterAction.Forward(
                query = query,
                reason = decision.reason,
            )
        }
    }
}
