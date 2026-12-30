package id.penjagaanak.child.filter

import id.penjagaanak.core.policy.AgeProfile
import id.penjagaanak.core.policy.PolicyRules
import id.penjagaanak.core.policy.ReasonCode
import id.penjagaanak.core.policy.RuleStatus
import id.penjagaanak.core.policy.Schedule
import id.penjagaanak.core.policy.ScheduleMode
import id.penjagaanak.core.policy.TimeGrant
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Uji integrasi keputusan filter web DNS lokal dan pemroses paket DNS.
 *
 * **Risiko bila salah:** domain terlarang atau paket rusak dapat lolos
 * (fail-open, melanggar Larangan L6), grant yang disetujui orang tua tidak
 * membuka situs, atau jadwal belajar malah mematikan DNS aplikasi belajar.
 */
class WebFilterEngineTest {

    private val zone = ZoneId.of("Asia/Jakarta")
    // Selasa, 2026-12-01 10:00 WIB = 03:00 UTC.
    private val now = Instant.parse("2026-12-01T03:00:00Z")

    private val defaultBlocklist = DomainBlocklist.Builder()
        .add("badsite.example", category = "adult")
        .add("tracker.example", category = "ads")
        .build()

    private val engine = WebFilterEngine(blocklist = defaultBlocklist)

    private fun input(
        domain: String,
        rules: PolicyRules = PolicyRules(ageProfile = AgeProfile.SD_AWAL),
        grants: List<TimeGrant> = emptyList(),
        tamperLocked: Boolean = false,
        isEmergencyTarget: Boolean = false,
        mode: WebFilterMode = WebFilterMode.BLOCKLIST_FIRST,
        safeSearchEnabled: Boolean = true,
        enforceYoutubeRestricted: Boolean = true,
    ) = WebFilterInput(
        domain = domain,
        rules = rules,
        grants = grants,
        tamperLocked = tamperLocked,
        isEmergencyTarget = isEmergencyTarget,
        now = now,
        zone = zone,
        mode = mode,
        safeSearchEnabled = safeSearchEnabled,
        enforceYoutubeRestricted = enforceYoutubeRestricted,
    )

    @Test
    fun `domain rusak atau kosong diblokir secara fail safe`() {
        val decision = engine.evaluate(input("bad..domain"))
        assertEquals(WebFilterDecision.Block("bad..domain", ReasonCode.UNKNOWN_TARGET), decision)
    }

    @Test
    fun `tamper lock memblokir domain biasa namun mengizinkan emergency allowlist`() {
        val rules = PolicyRules(emergencyAllowlist = setOf("supabase.co"))

        val blocked = engine.evaluate(input("wikipedia.org", rules = rules, tamperLocked = true))
        assertEquals(WebFilterDecision.Block("wikipedia.org", ReasonCode.TAMPER_LOCKED), blocked)

        val emergency = engine.evaluate(input("api.supabase.co", rules = rules, tamperLocked = true))
        assertEquals(WebFilterDecision.Allow("api.supabase.co", ReasonCode.EMERGENCY_ALLOWLIST), emergency)
    }

    @Test
    fun `jadwal lock_all aktif memblokir domain sedangkan nonaktif dan allow_only tidak memblokir DNS`() {
        val lockAll = Schedule(
            id = "s-lock",
            name = "Tidur",
            days = setOf(DayOfWeek.TUESDAY),
            startTime = LocalTime.of(9, 0),
            endTime = LocalTime.of(11, 0),
            mode = ScheduleMode.LOCK_ALL,
        )
        val allowOnly = lockAll.copy(
            id = "s-study",
            name = "Jam Belajar",
            mode = ScheduleMode.ALLOW_ONLY,
            allowedPackages = setOf("com.duolingo"),
        )

        val locked = engine.evaluate(input("wikipedia.org", rules = PolicyRules(schedules = listOf(lockAll))))
        assertEquals(WebFilterDecision.Block("wikipedia.org", ReasonCode.SCHEDULE_BLOCK, "s-lock"), locked)

        val disabled = engine.evaluate(
            input("wikipedia.org", rules = PolicyRules(schedules = listOf(lockAll.copy(enabled = false)))),
        )
        assertTrue(disabled is WebFilterDecision.Allow)

        // Aplikasi belajar yang diizinkan di jadwal ALLOW_ONLY tetap butuh DNS.
        val duringStudy = engine.evaluate(input("duolingo.com", rules = PolicyRules(schedules = listOf(allowOnly))))
        assertTrue(duringStudy is WebFilterDecision.Allow)
    }

    @Test
    fun `webAllow dan webBlock memilih aturan paling spesifik dan seri dimenangkan webAllow`() {
        val rules = PolicyRules(
            webAllow = setOf("edu.example.com", "same.example"),
            webBlock = setOf("example.com", "same.example"),
        )

        val edu = engine.evaluate(input("portal.edu.example.com", rules = rules))
        assertEquals(WebFilterDecision.Allow("portal.edu.example.com", ReasonCode.WEB_ALLOWLIST), edu)

        val other = engine.evaluate(input("news.example.com", rules = rules))
        assertEquals(
            WebFilterDecision.Block("news.example.com", ReasonCode.WEB_BLOCKLIST, "web_block:example.com"),
            other,
        )

        val tie = engine.evaluate(input("same.example", rules = rules))
        assertEquals(WebFilterDecision.Allow("same.example", ReasonCode.WEB_ALLOWLIST), tie)
    }

    @Test
    fun `time grant aktif menang atas webBlock dan blocklist tetapi grant kedaluwarsa tetap diblokir`() {
        val rules = PolicyRules(webBlock = setOf("manual.example"))
        val activeGrant = listOf(
            TimeGrant("manual.example", now.plusSeconds(300)),
            TimeGrant("badsite.example", now.plusSeconds(300)),
        )
        val expiredGrant = listOf(
            TimeGrant("manual.example", now.minusSeconds(1)),
            TimeGrant("badsite.example", now.minusSeconds(1)),
        )

        assertEquals(
            WebFilterDecision.Allow("www.manual.example", ReasonCode.TIME_GRANT),
            engine.evaluate(input("www.manual.example", rules = rules, grants = activeGrant)),
        )
        assertEquals(
            WebFilterDecision.Allow("m.badsite.example", ReasonCode.TIME_GRANT),
            engine.evaluate(input("m.badsite.example", rules = rules, grants = activeGrant)),
        )

        assertTrue(engine.evaluate(input("manual.example", rules = rules, grants = expiredGrant)) is WebFilterDecision.Block)
        assertTrue(engine.evaluate(input("badsite.example", rules = rules, grants = expiredGrant)) is WebFilterDecision.Block)
    }

    @Test
    fun `blocklist memblokir subdomain kecuali kategori web secara eksplisit allowed`() {
        val blocked = engine.evaluate(input("cdn.badsite.example"))
        assertEquals(
            WebFilterDecision.Block("cdn.badsite.example", ReasonCode.WEB_BLOCKLIST, "blocklist:adult:badsite.example"),
            blocked,
        )

        val allowCategoryRules = PolicyRules(webCategoryRules = mapOf("ads" to RuleStatus.ALLOWED))
        val allowed = engine.evaluate(input("pixel.tracker.example", rules = allowCategoryRules))
        assertEquals(WebFilterDecision.Allow("pixel.tracker.example", ReasonCode.CATEGORY_ALLOW), allowed)
    }

    @Test
    fun `safeSearch menulis ulang google dan youtube namun webBlock tetap menang`() {
        val google = engine.evaluate(input("www.google.co.id"))
        assertEquals(
            WebFilterDecision.RewriteSafeSearch(
                domain = "www.google.co.id",
                rewriteHost = SafeSearchRewriter.GOOGLE_SAFE_HOST,
                provider = SafeSearchProvider.GOOGLE,
                reason = ReasonCode.AGE_PROFILE_DEFAULT_ALLOW,
            ),
            google,
        )

        val yt = engine.evaluate(input("www.youtube.com"))
        assertTrue(yt is WebFilterDecision.RewriteSafeSearch)

        val safeOff = engine.evaluate(input("www.google.co.id", safeSearchEnabled = false))
        assertEquals(WebFilterDecision.Allow("www.google.co.id", ReasonCode.AGE_PROFILE_DEFAULT_ALLOW), safeOff)

        val blockedGoogle = engine.evaluate(input("www.google.co.id", rules = PolicyRules(webBlock = setOf("google.co.id"))))
        assertTrue(blockedGoogle is WebFilterDecision.Block)
    }

    @Test
    fun `mode allowlist only memblokir domain tak dikenal dan mengizinkan webAllow`() {
        val rules = PolicyRules(webAllow = setOf("kemdikbud.go.id"))

        val unknown = engine.evaluate(input("random.example", rules = rules, mode = WebFilterMode.ALLOWLIST_ONLY))
        assertEquals(WebFilterDecision.Block("random.example", ReasonCode.AGE_PROFILE_DEFAULT_BLOCK), unknown)

        val allowed = engine.evaluate(input("belajar.kemdikbud.go.id", rules = rules, mode = WebFilterMode.ALLOWLIST_ONLY))
        assertEquals(WebFilterDecision.Allow("belajar.kemdikbud.go.id", ReasonCode.WEB_ALLOWLIST), allowed)
    }

    @Test
    fun `DnsRequestProcessor menangani paket rusak blokir safeSearch dan forward normal`() {
        val processor = DnsRequestProcessor(engine)
        val rules = PolicyRules()

        // 1. Paket rusak -> DropMalformed.
        val drop = processor.process(byteArrayOf(1, 2, 3), 3, rules, emptyList(), false, now, zone)
        assertEquals(DnsFilterAction.DropMalformed, drop)

        // 2. Domain terblokir -> RespondBlocked dengan paket NXDOMAIN valid.
        val blockedQuery = DnsPacket.buildQuery(0x3344, "badsite.example", DnsPacket.TYPE_A)!!
        val blockedAction = processor.process(blockedQuery, blockedQuery.size, rules, emptyList(), false, now, zone)
        assertTrue(blockedAction is DnsFilterAction.RespondBlocked)
        val resp = (blockedAction as DnsFilterAction.RespondBlocked).responsePacket
        assertEquals(0x3344, ((resp[0].toInt() and 0xFF) shl 8) or (resp[1].toInt() and 0xFF))
        assertEquals(DnsPacket.RCODE_NXDOMAIN, resp[3].toInt() and 0x0F)

        // 3. Domain pencarian -> ForwardRewritten dengan query upstream valid.
        val searchQuery = DnsPacket.buildQuery(0x5566, "www.google.co.id", DnsPacket.TYPE_A)!!
        val rewrittenAction = processor.process(searchQuery, searchQuery.size, rules, emptyList(), false, now, zone)
        assertTrue(rewrittenAction is DnsFilterAction.ForwardRewritten)
        val rw = rewrittenAction as DnsFilterAction.ForwardRewritten
        assertEquals(SafeSearchRewriter.GOOGLE_SAFE_HOST, rw.rewrittenDomain)
        val parsedUpstream = DnsPacket.parseQuery(rw.upstreamQueryPacket)
        assertNotNull(parsedUpstream)
        assertEquals(0x5566, parsedUpstream!!.transactionId)
        assertEquals(SafeSearchRewriter.GOOGLE_SAFE_HOST, parsedUpstream.question.domain)

        // 4. Domain normal -> Forward.
        val normalQuery = DnsPacket.buildQuery(0x7788, "wikipedia.org", DnsPacket.TYPE_A)!!
        val forwardAction = processor.process(normalQuery, normalQuery.size, rules, emptyList(), false, now, zone)
        assertTrue(forwardAction is DnsFilterAction.Forward)
    }
}
