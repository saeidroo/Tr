package com.stormsignal.app

import com.stormsignal.app.data.local.ModelJsonSerializer
import com.stormsignal.app.domain.engine.HistoricalBrainEngine
import com.stormsignal.app.domain.engine.RadarLearningEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * Verifies Build/CI hygiene, cross-platform Gradle wrapper, package/release readiness,
 * MIT LICENSE, JVM systemProperty forwarding, and model persistence round-trip invariants.
 */
@RunWith(RobolectricTestRunner::class)
class BuildAndReleaseHygieneTest {

    private fun repoRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return if (File(cwd, "settings.gradle.kts").exists()) cwd else cwd.parentFile ?: cwd
    }

    @Test
    fun gradleWrapper_includesWindowsBatchScript() {
        val root = repoRoot()
        assertTrue("gradlew must exist at repo root", File(root, "gradlew").isFile)
        assertTrue("gradlew.bat must exist at repo root", File(root, "gradlew.bat").isFile)
        assertTrue("gradle-wrapper.jar must exist", File(root, "gradle/wrapper/gradle-wrapper.jar").isFile)
        assertTrue("gradle-wrapper.properties must exist", File(root, "gradle/wrapper/gradle-wrapper.properties").isFile)
    }

    @Test
    fun ciWorkflow_runsTestLintAndBuildOnEveryPushAndPr() {
        val workflow = File(repoRoot(), ".github/workflows/android-ci.yml").readText(Charsets.UTF_8)
        assertFalse("CI must not swallow failures via continue-on-error", workflow.contains("continue-on-error: true"))
        assertFalse("CI push trigger must not restrict branches", workflow.contains(Regex("""push:\s*\n\s*branches:""")))
        assertFalse("CI pull_request trigger must not restrict branches", workflow.contains(Regex("""pull_request:\s*\n\s*branches:""")))
        assertTrue("CI must run :app:testDebugUnitTest", workflow.contains(":app:testDebugUnitTest"))
        assertTrue("CI must run :app:lintDebug", workflow.contains(":app:lintDebug"))
        assertTrue("CI must run :app:assembleDebug", workflow.contains(":app:assembleDebug"))
    }

    @Test
    fun buildConfig_forwardsSystemProperties_usesCleanNamespace_enablesR8_keepsAppId() {
        val buildGradle = File(repoRoot(), "app/build.gradle.kts").readText(Charsets.UTF_8)
        assertTrue("namespace must be com.stormsignal.app", buildGradle.contains("""namespace = "com.stormsignal.app""""))
        assertTrue("applicationId must remain com.aistudio.stormsignal.kxtrqm", buildGradle.contains("""applicationId = "com.aistudio.stormsignal.kxtrqm""""))
        assertFalse("release must enable R8 minification", buildGradle.contains("isMinifyEnabled = false"))
        assertTrue("release must enable isMinifyEnabled = true", buildGradle.contains("isMinifyEnabled = true"))
        assertTrue("unitTests must forward runLiveBenchmarks systemProperty", buildGradle.contains("runLiveBenchmarks"))
        assertTrue("unitTests must forward datasetManifest systemProperty", buildGradle.contains("datasetManifest"))
    }

    @Test
    fun repository_hasMitLicense_andProguardRules() {
        val root = repoRoot()
        val license = File(root, "LICENSE")
        assertTrue("LICENSE file must exist at repo root", license.isFile)
        assertTrue("LICENSE must be MIT License", license.readText(Charsets.UTF_8).contains("MIT License"))

        val proguard = File(root, "app/proguard-rules.pro").readText(Charsets.UTF_8)
        assertTrue("ProGuard rules must preserve stack trace attributes", proguard.contains("-keepattributes SourceFile,LineNumberTable"))
        assertTrue("ProGuard rules must keep Room entities/DAOs", proguard.contains("androidx.room.RoomDatabase"))
    }

    @Test
    fun modelPersistence_roundTripsHistoricalAndRadarWithSha256Integrity() {
        val histOrig = HistoricalBrainEngine.defaultModelState("4h").copy(version = "R8-TEST-HIST-4H")
        val histJson = ModelJsonSerializer.encodeHistorical(histOrig)
        val histSha = ModelJsonSerializer.sha256Hex(histJson)
        val histDecoded = ModelJsonSerializer.decodeHistoricalChecked(histJson, histSha)
        assertTrue("Historical decode must be valid: ${histDecoded.errorReason}", histDecoded.isValid)
        assertEquals(histOrig.version, histDecoded.value.version)
        assertEquals(histOrig.timeframe, histDecoded.value.timeframe)
        assertEquals(histOrig.longWeights.weights, histDecoded.value.longWeights.weights)
        assertEquals(histOrig.shortWeights.weights, histDecoded.value.shortWeights.weights)
        assertFalse("Tampered SHA-256 must fail historical decode", ModelJsonSerializer.decodeHistoricalChecked(histJson, "0".repeat(64)).isValid)

        val radarOrig = RadarLearningEngine.defaultModelState().copy(version = "R8-TEST-RADAR")
        val radarJson = ModelJsonSerializer.encodeRadar(radarOrig)
        val radarSha = ModelJsonSerializer.sha256Hex(radarJson)
        val radarDecoded = ModelJsonSerializer.decodeRadarChecked(radarJson, radarSha)
        assertTrue("Radar decode must be valid: ${radarDecoded.errorReason}", radarDecoded.isValid)
        assertEquals(radarOrig.version, radarDecoded.value.version)
        assertEquals(radarOrig.pumpWeights.weights, radarDecoded.value.pumpWeights.weights)
        assertEquals(radarOrig.dumpWeights.weights, radarDecoded.value.dumpWeights.weights)
        assertFalse("Tampered SHA-256 must fail radar decode", ModelJsonSerializer.decodeRadarChecked(radarJson, "0".repeat(64)).isValid)
    }
}
