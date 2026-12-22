package com.stormsignal.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import com.stormsignal.app.domain.model.BacktestFoldSummary
import com.stormsignal.app.domain.model.FullBacktestReport
import com.stormsignal.app.domain.model.SegmentPerformance
import com.stormsignal.app.domain.model.ValidationGateStatus
import com.stormsignal.app.ui.components.BacktestValidationCard
import com.stormsignal.app.ui.theme.StormSignalTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TransparencyUiAndContrastTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleReport(
        status: ValidationGateStatus = ValidationGateStatus.INSUFFICIENT_VALIDATION,
        sha256: String = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
        purgeOk: Boolean = true,
        longTrades: Int = 145,
        shortTrades: Int = 92
    ) = FullBacktestReport(
        totalTrades = longTrades + shortTrades,
        wins = 130,
        losses = 107,
        winRatePct = 54.8,
        profitFactor = 1.42,
        expectancyPct = 0.31,
        netReturnPct = 18.4,
        grossReturnPct = 24.1,
        feeSlippageCostPct = 5.7,
        maxDrawdownPct = 9.2,
        sharpeRatio = 1.12,
        sortinoRatio = 1.45,
        avgRMultiple = 0.28,
        avgMaePct = 1.1,
        avgMfePct = 2.4,
        longStats = SegmentPerformance("LONG", longTrades, (longTrades * 0.55).toInt(), 55.0, 1.45, 0.33),
        shortStats = SegmentPerformance("SHORT", shortTrades, (shortTrades * 0.54).toInt(), 54.3, 1.38, 0.28),
        regimeStats = emptyMap(),
        timeframe = "4h",
        trainBars = 400,
        purgeBars = 5,
        testBars = 200,
        walkForwardFolds = 1,
        oosProfitFactor = 1.42,
        oosTrades = longTrades + shortTrades,
        validationStatus = status,
        insufficientReasonFa = "حداقل ۲۰۰ معامله مستقل برای هر جهت لازم است.",
        trades = emptyList(),
        folds = listOf(
            BacktestFoldSummary(
                foldNumber = 1,
                trainStartIndex = 0,
                trainEndIndex = 399,
                purgeBars = 5,
                oosStartIndex = 405,
                oosEndIndex = 604,
                oosTrades = longTrades + shortTrades,
                oosWinRatePct = 54.8,
                oosProfitFactor = 1.42,
                oosNetReturnPct = 18.4,
                trainStartTimeSec = 1_700_000_000L,
                trainEndTimeSec = 1_705_000_000L,
                oosStartTimeSec = 1_705_100_000L,
                oosEndTimeSec = 1_708_000_000L,
                purgeVerified = purgeOk
            )
        ),
        datasetVersion = "TEST_V2",
        datasetSha256 = sha256,
        feeSlippagePctPerTrade = 0.16,
        longResolvedTrades = longTrades,
        shortResolvedTrades = shortTrades,
        purgedSplitVerified = purgeOk
    )

    @Test
    fun backtestCard_simpleMode_hidesProDetailsUntilExpanded() {
        composeRule.setContent {
            StormSignalTheme(darkTheme = true) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    BacktestValidationCard(report = sampleReport(), isProMode = false)
                }
            }
        }
        composeRule.onNodeWithTag("backtest_status_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("backtest_pro_details").assertDoesNotExist()
        composeRule.onNodeWithTag("backtest_toggle_details_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("backtest_pro_details").assertIsDisplayed()
        composeRule.onNodeWithTag("backtest_sha256_text").assertIsDisplayed()
        composeRule.onNodeWithTag("backtest_copy_sha256_button").assertIsDisplayed()
        composeRule.onNodeWithText("LONG OOS (≥200)").assertIsDisplayed()
        composeRule.onNodeWithText("SHORT OOS (≥200)").assertIsDisplayed()
    }

    @Test
    fun backtestCard_proMode_showsLeakageAndMissingHashGracefully() {
        composeRule.setContent {
            StormSignalTheme(darkTheme = false) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    BacktestValidationCard(
                        report = sampleReport(
                            status = ValidationGateStatus.DATA_LEAKAGE_DETECTED,
                            sha256 = "",
                            purgeOk = false
                        ),
                        isProMode = true
                    )
                }
            }
        }
        composeRule.onNodeWithText("DATA_LEAKAGE_DETECTED").assertIsDisplayed()
        composeRule.onNodeWithTag("backtest_pro_details").assertIsDisplayed()
        composeRule.onNodeWithText("Purge تأییدنشده").assertIsDisplayed()
        composeRule.onNodeWithText("ناموجود").assertIsDisplayed()
        composeRule.onNodeWithTag("backtest_copy_sha256_button").assertDoesNotExist()
    }

    @Test
    fun themePalettes_haveStrongCardToBackgroundSeparation() {
        var darkGap = 0f
        var lightGap = 0f
        composeRule.setContent {
            StormSignalTheme(darkTheme = true) {
                val cs = MaterialTheme.colorScheme
                darkGap = kotlin.math.abs(cs.surface.luminance() - cs.background.luminance())
                assertTrue("Dark outline must differ from surface", cs.outline != cs.surface)
                assertTrue("Dark surfaceContainer must differ from surface", cs.surfaceContainer != cs.surface)
            }
            StormSignalTheme(darkTheme = false) {
                val cs = MaterialTheme.colorScheme
                lightGap = kotlin.math.abs(cs.surface.luminance() - cs.background.luminance())
                assertTrue("Light outline must differ from surface", cs.outline != cs.surface)
                assertTrue("Light surfaceContainer must differ from surface", cs.surfaceContainer != cs.surface)
            }
        }
        composeRule.waitForIdle()
        assertTrue("Dark bg-to-surface luminance gap should be noticeable ($darkGap)", darkGap > 0.008f)
        assertTrue("Light bg-to-surface luminance gap should be noticeable ($lightGap)", lightGap > 0.10f)
    }
}
