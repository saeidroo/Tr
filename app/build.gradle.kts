import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.io.File

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.google.devtools.ksp)
    alias(libs.plugins.secrets)
    alias(libs.plugins.google.services)
}

android {
    namespace = "com.stormsignal.app"

    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.aistudio.stormsignal.kxtrqm"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Do not remove or modify these signingConfigs. They are necessary for building, installing,
    // and updating Android apps in AI Studio.
    signingConfigs {
        create("release") {
            val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
            storeFile = file(keystorePath)
            storePassword = System.getenv("STORE_PASSWORD")
            keyAlias = "upload"
            keyPassword = System.getenv("KEY_PASSWORD")
        }
        create("debugConfig") {
            storeFile = file("${rootDir}/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isCrunchPngs = false
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
            // AI Studio.
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
            // AI Studio.
            signingConfig = signingConfigs.getByName("debugConfig")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                listOf("runLiveBenchmarks", "datasetManifest").forEach { key ->
                    providers.systemProperty(key).orNull?.let { value ->
                        it.systemProperty(key, value)
                    }
                }
            }
        }
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = true
    }

    sourceSets {
        getByName("debug").assets.directories.add("$projectDir/schemas")
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

secrets {
    propertiesFileName = ".env"
    defaultPropertiesFileName = ".env.example"
    ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices {
    missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN
}

abstract class ValidateReleaseSigningTask : DefaultTask() {
    @get:Input
    @get:Optional
    abstract val keystorePath: Property<String>

    @get:Input
    abstract val storePasswordPresent: Property<Boolean>

    @get:Input
    abstract val keyPasswordPresent: Property<Boolean>

    @get:Input
    abstract val appProjectDirPath: Property<String>

    @TaskAction
    fun validate() {
        val ksPath = keystorePath.orNull?.trim()
        val missing = buildList {
            if (ksPath.isNullOrEmpty()) add("KEYSTORE_PATH")
            if (!storePasswordPresent.get()) add("STORE_PASSWORD")
            if (!keyPasswordPresent.get()) add("KEY_PASSWORD")
        }
        if (missing.isNotEmpty()) {
            throw GradleException(
                "Missing required release signing environment variable(s): ${missing.joinToString(", ")}. " +
                    "Configure these variables to build a signed Release APK/AAB (Debug builds are unaffected)."
            )
        }
        val rawFile = File(ksPath!!)
        val ksFile = if (rawFile.isAbsolute) rawFile else File(appProjectDirPath.get(), ksPath)
        if (!ksFile.exists() || !ksFile.isFile) {
            throw GradleException(
                "Release keystore file not found at KEYSTORE_PATH='$ksPath'."
            )
        }
    }
}

val validateReleaseSigningEnv = tasks.register<ValidateReleaseSigningTask>("validateReleaseSigningEnv") {
    group = "verification"
    description = "Fails fast with a clear error when Release signing environment variables are missing."
    keystorePath.set(providers.environmentVariable("KEYSTORE_PATH"))
    storePasswordPresent.set(providers.environmentVariable("STORE_PASSWORD").map { it.isNotEmpty() }.orElse(false))
    keyPasswordPresent.set(providers.environmentVariable("KEY_PASSWORD").map { it.isNotEmpty() }.orElse(false))
    appProjectDirPath.set(layout.projectDirectory.asFile.absolutePath)
}

tasks.matching { it.name == "preReleaseBuild" }.configureEach {
    dependsOn(validateReleaseSigningEnv)
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(platform(libs.firebase.bom))

    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.firebase.ai)
    implementation(libs.firebase.appcheck.playintegrity)
    implementation(libs.firebase.config)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.okhttp)

    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.core)
    testImplementation(libs.androidx.junit)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.runner)

    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.firebase.appcheck.debug)

    "ksp"(libs.androidx.room.compiler)
}
