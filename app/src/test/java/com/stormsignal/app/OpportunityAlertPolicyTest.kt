package com.stormsignal.app

import com.stormsignal.app.domain.alerts.OpportunityAlertPolicy
import com.stormsignal.app.domain.alerts.OpportunityAlertPolicy.AlertHistoryState
import com.stormsignal.app.domain.alerts.OpportunityAlertPolicy.OpportunityAlertInput
import com.stormsignal.app.domain.model.GenesisApprovalStatus
import com.stormsignal.app.domain.model.GenesisCandidateAudit
import com.stormsignal.app.domain.model.OpportunityLifecycle
import com.stormsignal.app.domain.model.RadarBucket
import com.stormsignal.app.domain.model.RadarCandidate
import com.stormsignal.app.domain.model.SignalDirection
import com.stormsignal.app.domain.model.SignalVerdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpportunityAlertPolicyTest {

    private fun sampleInput(
        symbol: String = "BTCUSDT",
        direction: SignalDirection = SignalDirection.LONG,
        lifecycle: OpportunityLifecycle = OpportunityLifecycle.EARLY,
        confidence: Double = 72.0,
        verdict: SignalVerdict = SignalVerdict.BUY,
        rejectionCodes: List<String> = emptyList(),
        reasonFa: String = "هم‌راستایی ساختار صعودی و حجم نسبی"
    ) = OpportunityAlertInput(
        symbol = symbol,
        direction = direction,
        lifecycle = lifecycle,
        confidence0To100 = confidence,
        verdict = verdict,
        rejectionCodes = rejectionCodes,
        reasonFa = reasonFa
    )

    private fun sampleCandidate(symbol: String, score: Double, approval: GenesisApprovalStatus = GenesisApprovalStatus.APPROVED) =
        RadarCandidate(
            symbol = symbol,
            baseAsset = symbol.removeSuffix("USDT"),
            price = 100.0,
            change24hPct = 2.0,
            quoteVolume24h = 50_000_000.0,
            direction = SignalDirection.LONG,
            bucket = RadarBucket.PRE_PUMP,
            pumpScore = score,
            dumpScore = 20.0,
            unifiedScore = score,
            rvol = 1.5,
            squeezeOn = false,
            atrPct = 2.1,
            rsi14 = 58.0,
            reasonFa = "دلیل تحلیلی",
            source = "BINANCE",
            lifecycle = OpportunityLifecycle.CONFIRMED,
            genesisAudit = GenesisCandidateAudit(
                evidenceScore0To100 = 70.0,
                approvalStatus = approval,
                positiveEvidenceFa = emptyList(),
                negativeEvidenceFa = emptyList(),
                missingEvidenceFa = emptyList(),
                qualityScore0To10 = 7.0,
                evaluatedAtMs = 1_700_000_000_000L,
                reasonCodes = if (approval == GenesisApprovalStatus.REJECTED) listOf("LOW_QUALITY") else emptyList()
            )
        )

    @Test
    fun onlyEarlyAndConfirmedWithoutRejectionsOrWaitAreEligible() {
        assertTrue(OpportunityAlertPolicy.isEligible(sampleInput(lifecycle = OpportunityLifecycle.EARLY)))
        assertTrue(OpportunityAlertPolicy.isEligible(sampleInput(lifecycle = OpportunityLifecycle.CONFIRMED)))

        assertFalse(OpportunityAlertPolicy.isEligible(sampleInput(lifecycle = OpportunityLifecycle.LATE)))
        assertFalse(OpportunityAlertPolicy.isEligible(sampleInput(lifecycle = OpportunityLifecycle.FAILED)))
        assertFalse(OpportunityAlertPolicy.isEligible(sampleInput(lifecycle = OpportunityLifecycle.INSUFFICIENT_EVIDENCE)))

        assertFalse(OpportunityAlertPolicy.isEligible(sampleInput(verdict = SignalVerdict.WAIT)))
        assertFalse(OpportunityAlertPolicy.isEligible(sampleInput(direction = SignalDirection.NEUTRAL)))
        assertFalse(OpportunityAlertPolicy.isEligible(sampleInput(rejectionCodes = listOf("SPREAD_HIGH"))))
    }

    @Test
    fun fromRadarCandidateCapturesGenesisRejectedCodes() {
        val rejected = sampleCandidate("SOLUSDT", score = 80.0, approval = GenesisApprovalStatus.REJECTED)
        val input = OpportunityAlertPolicy.fromRadarCandidate(rejected)
        assertTrue(input.rejectionCodes.contains("LOW_QUALITY"))
        assertFalse(OpportunityAlertPolicy.isEligible(input))
    }

    @Test
    fun disabledToggleSuppressesAllAlerts() {
        val now = 1_700_000_000_000L
        val res = OpportunityAlertPolicy.evaluate(
            candidates = listOf(sampleInput("ETHUSDT")),
            history = AlertHistoryState(),
            alertsEnabled = false,
            nowMs = now
        )
        assertFalse(res.shouldNotify)
        assertTrue(res.alertable.isEmpty())
        assertEquals("DISABLED", res.suppressedReason)
        assertEquals(1, res.suppressedCount)
    }

    @Test
    fun deduplicationCooldownBlocksSameKeyForFourHoursAndAllowsAfter() {
        val t0 = 1_700_000_000_000L
        val first = OpportunityAlertPolicy.evaluate(
            candidates = listOf(sampleInput("BTCUSDT", SignalDirection.LONG, OpportunityLifecycle.EARLY)),
            history = AlertHistoryState(),
            alertsEnabled = true,
            nowMs = t0
        )
        assertTrue(first.shouldNotify)
        assertEquals(1, first.alertable.size)

        // 3h59m later — same symbol/direction/lifecycle must be suppressed
        val beforeCooldown = OpportunityAlertPolicy.evaluate(
            candidates = listOf(sampleInput("BTCUSDT", SignalDirection.LONG, OpportunityLifecycle.EARLY)),
            history = first.updatedHistory,
            alertsEnabled = true,
            nowMs = t0 + OpportunityAlertPolicy.DEDUP_COOLDOWN_MS - 60_000L
        )
        assertFalse(beforeCooldown.shouldNotify)
        assertEquals(0, beforeCooldown.alertable.size)

        // Different lifecycle stage (CONFIRMED) is NOT blocked by EARLY cooldown
        val stageUp = OpportunityAlertPolicy.evaluate(
            candidates = listOf(sampleInput("BTCUSDT", SignalDirection.LONG, OpportunityLifecycle.CONFIRMED)),
            history = first.updatedHistory,
            alertsEnabled = true,
            nowMs = t0 + 10 * 60_000L
        )
        assertTrue(stageUp.shouldNotify)
        assertEquals(1, stageUp.alertable.size)

        // 4h01m later — EARLY cooldown expired
        val afterCooldown = OpportunityAlertPolicy.evaluate(
            candidates = listOf(sampleInput("BTCUSDT", SignalDirection.LONG, OpportunityLifecycle.EARLY)),
            history = stageUp.updatedHistory,
            alertsEnabled = true,
            nowMs = t0 + OpportunityAlertPolicy.DEDUP_COOLDOWN_MS + 60_000L
        )
        assertTrue(afterCooldown.shouldNotify)
        assertEquals(1, afterCooldown.alertable.size)
    }

    @Test
    fun dailyHardCapLimitsToTenPerUtcDayAndResetsNextDay() {
        val day1Start = 1_700_006_400_000L // aligned UTC day
        val twelveCandidates = (1..12).map { idx ->
            sampleInput(symbol = "COIN${idx}USDT", confidence = 60.0 + idx)
        }
        val day1Res = OpportunityAlertPolicy.evaluate(
            candidates = twelveCandidates,
            history = AlertHistoryState(),
            alertsEnabled = true,
            nowMs = day1Start
        )
        assertTrue(day1Res.shouldNotify)
        assertEquals(10, day1Res.alertable.size)
        assertEquals(10, day1Res.updatedHistory.sentTodayCount)
        assertEquals(2, day1Res.suppressedCount)

        // Another batch same UTC day is fully blocked
        val blocked = OpportunityAlertPolicy.evaluate(
            candidates = listOf(sampleInput("EXTRAUSDT")),
            history = day1Res.updatedHistory,
            alertsEnabled = true,
            nowMs = day1Start + 60 * 60_000L
        )
        assertFalse(blocked.shouldNotify)
        assertEquals("DAILY_CAP_REACHED", blocked.suppressedReason)

        // Next UTC day resets daily cap
        val nextDay = day1Start + 24L * 60L * 60L * 1000L
        val day2Res = OpportunityAlertPolicy.evaluate(
            candidates = listOf(sampleInput("EXTRAUSDT")),
            history = day1Res.updatedHistory,
            alertsEnabled = true,
            nowMs = nextDay
        )
        assertTrue(day2Res.shouldNotify)
        assertEquals(1, day2Res.updatedHistory.sentTodayCount)
    }

    @Test
    fun selectCheckSymbolsTakesTopTenAndDeduplicatesTracked() {
        val candidates = (1..15).map { i -> sampleCandidate("TOP${i}USDT", score = i.toDouble()) }
        val tracked = listOf("TOP15USDT", "mycoinusdt", "  SOLUSDT ")
        val selected = OpportunityAlertPolicy.selectCheckSymbols(candidates, tracked, maxTop = 10)
        // Top 10 = TOP15..TOP6 (10 items) + MYCOINUSDT + SOLUSDT = 12 unique symbols
        assertEquals(12, selected.size)
        assertEquals("TOP15USDT", selected.first())
        assertTrue(selected.contains("MYCOINUSDT"))
        assertTrue(selected.contains("SOLUSDT"))
        assertFalse(selected.contains("TOP1USDT"))
    }

    @Test
    fun formattingIsNeutralAndGroupedCleanly() {
        val a1 = sampleInput("BTCUSDT", SignalDirection.LONG, OpportunityLifecycle.EARLY, 74.0)
        val a2 = sampleInput("ETHUSDT", SignalDirection.SHORT, OpportunityLifecycle.CONFIRMED, 68.0)
        val a3 = sampleInput("SOLUSDT", SignalDirection.LONG, OpportunityLifecycle.CONFIRMED, 71.0)
        val a4 = sampleInput("XRPUSDT", SignalDirection.LONG, OpportunityLifecycle.EARLY, 65.0)

        val singleTitle = OpportunityAlertPolicy.formatSingleTitle(a1)
        val singleBody = OpportunityAlertPolicy.formatSingleBody(a1)
        val (groupTitle, groupBody) = OpportunityAlertPolicy.formatGroupSummary(listOf(a1, a2, a3, a4))

        val combined = "$singleTitle $singleBody $groupTitle $groupBody"
        val bannedHype = listOf("بخرید", "همین الان", "فوری", "تضمینی", "از دست ندهید", "سیگنال طلایی")
        bannedHype.forEach { hype ->
            assertFalse("Unexpected hype word found: $hype", combined.contains(hype))
        }
        assertTrue(groupTitle.contains("4"))
        assertTrue(groupBody.contains("1 مورد دیگر"))
    }
}
