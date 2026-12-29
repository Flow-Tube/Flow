import com.android.build.api.variant.BuildConfigField
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
    id("com.google.dagger.hilt.android")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("androidx.baselineprofile")
    alias(libs.plugins.room)
}

val localProperties =
    Properties().apply {
        rootDir
            .resolve("local.properties")
            .takeIf { it.exists() }
            ?.inputStream()
            ?.use { load(it) }
    }

fun secretValue(
    property: String,
    localKey: String,
    environment: String,
): String =
    (project.findProperty(property) as String?)
        ?: localProperties.getProperty(localKey)
        ?: System.getenv(environment)
        ?: ""

// Every values folder that carries a strings.xml, as its resource qualifier (pt-rBR, b+yue+Hant).
// The in-app picker, the generated locale config and the APK's resources all follow this list, so a
// new Weblate language shows up in all three at once.
fun translatedLocaleQualifiers(): List<String> =
    file("src/main/res")
        .listFiles()
        .orEmpty()
        .filter { it.isDirectory && it.resolve("strings.xml").exists() && it.name.startsWith("values-") }
        .map { it.name.removePrefix("values-") }
        .filter { it.startsWith("b+") || Regex("[a-z]{2,3}(-r[A-Z]{2})?").matches(it) }
        .sorted()

fun translatedLocaleTags(): List<String> =
    translatedLocaleQualifiers()
        .map { qualifier ->
            if (qualifier.startsWith("b+")) qualifier.removePrefix("b+").replace('+', '-') else qualifier.replace("-r", "-")
        }.map { if (it == "in" || it.startsWith("in-")) "id" + it.removePrefix("in") else it }
        .sorted()

android {
    namespace = "io.github.aedev.flow"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "io.github.aedev.flow"
        minSdk = 26
        targetSdk = 36
        versionCode = 20
        versionName = "3.0.5"

        buildConfigField("int", "NIGHTLY_RUN", "0")
        buildConfigField("String", "APP_LANGUAGE_TAGS", "\"${(listOf("en") + translatedLocaleTags()).joinToString(",")}\"")
        // Last.fm keys come from the CI secrets; builds without them ask the viewer for their own key.
        buildConfigField("String", "LASTFM_API_KEY", "\"${secretValue("lastfmApiKey", "lastfm.apiKey", "LASTFM_API_KEY")}\"")
        buildConfigField("String", "LASTFM_API_SECRET", "\"${secretValue("lastfmApiSecret", "lastfm.apiSecret", "LASTFM_API_SECRET")}\"")

        testInstrumentationRunner = "io.github.aedev.flow.HiltTestRunner"
        vectorDrawables {
            useSupportLibrary = true
        }

        // Support all architectures for maximum device compatibility
        ndk {
            abiFilters.addAll(listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64"))
        }
    }

    dependenciesInfo {
        // Disables dependency metadata when building APKs (for IzzyOnDroid/F-Droid)
        includeInApk = false
        // Disables dependency metadata when building Android App Bundles (for Google Play)
        includeInBundle = false
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
            isUniversalApk = true
        }
    }

    flavorDimensions += "version"
    productFlavors {
        create("github") {
            dimension = "version"
            isDefault = true
            buildConfigField("Boolean", "UPDATER_ENABLED", "true")
            buildConfigField("String", "UPDATE_APK_PREFIX", "\"flow\"")
            buildConfigField("String", "DISCORD_APPLICATION_ID", "\"1526515771021328514\"")
        }
        create("foss") {
            dimension = "version"
            buildConfigField("Boolean", "UPDATER_ENABLED", "false")
            buildConfigField("String", "UPDATE_APK_PREFIX", "\"flow-foss\"")
        }
        // Signed-in YouTube. Installs beside github and foss, and is the only flavor that links the auth modules.
        create("auth") {
            dimension = "version"
            applicationIdSuffix = ".auth"
            buildConfigField("Boolean", "UPDATER_ENABLED", "true")
            buildConfigField("String", "UPDATE_APK_PREFIX", "\"flow-auth\"")
            buildConfigField("String", "DISCORD_APPLICATION_ID", "\"1526515771021328514\"")
        }
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    androidResources {
        generateLocaleConfig = true
        // Libraries bring their own strings in about 90 languages; the app ships only the ones it is translated into.
        localeFilters += listOf("en") + translatedLocaleQualifiers()
    }

    signingConfigs {
        create("release") {
            storeFile = rootDir.resolve("release.keystore")
            storePassword = (project.findProperty("storePassword") as? String)
                ?: localProperties.getProperty("storePassword")
                ?: System.getenv("STORE_PASSWORD")
                ?: ""
            keyAlias = (project.findProperty("keyAlias") as? String)
                ?: localProperties.getProperty("keyAlias")
                ?: System.getenv("KEY_ALIAS")
                ?: ""
            keyPassword = (project.findProperty("keyPassword") as? String)
                ?: localProperties.getProperty("keyPassword")
                ?: System.getenv("KEY_PASSWORD")
                ?: ""
        }
        // One long-lived key for every nightly, so each build installs over the last one.
        create("nightly") {
            storeFile = rootDir.resolve("nightly.keystore")
            storePassword = System.getenv("NIGHTLY_STORE_PASSWORD") ?: localProperties.getProperty("nightlyStorePassword") ?: ""
            keyAlias = System.getenv("NIGHTLY_KEY_ALIAS") ?: localProperties.getProperty("nightlyKeyAlias") ?: ""
            keyPassword = System.getenv("NIGHTLY_KEY_PASSWORD") ?: localProperties.getProperty("nightlyKeyPassword") ?: ""
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            buildConfigField("String", "UPDATE_CHANNEL", "\"stable\"")
            isDebuggable = true
            isMinifyEnabled = false
            isShrinkResources = false
            // `-Pflow.unitTestCoverage` turns on JaCoCo for the unit tests (createGithubDebugUnitTestCoverageReport).
            enableUnitTestCoverage = providers.gradleProperty("flow.unitTestCoverage").isPresent
        }
        release {
            buildConfigField("String", "UPDATE_CHANNEL", "\"stable\"")
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // Use release signing if configured, otherwise fallback to debug
            val releaseKeystore =
                try {
                    signingConfigs.getByName("release").storeFile
                } catch (e: Exception) {
                    null
                }
            if (releaseKeystore?.exists() == true) {
                signingConfig = signingConfigs.getByName("release")
                println("Using RELEASE signing config with keystore: ${releaseKeystore.absolutePath}")
            } else {
                signingConfig = null // Let Gradle build an unsigned APK for IzzyOnDroid/F-Droid
                println("WARNING: Release keystore not found. Building UNSIGNED release APK.")
            }
        }
        // Nightly: release-level performance under its own app id. It must come after release,
        // because initWith copies release as it stands at this point.
        create("nightly") {
            initWith(getByName("release"))
            // PR runs carry the nightly key too, so their own id keeps a test build from installing over a
            // tester's nightly, which the next nightly would then open with an older schema (#1854).
            applicationIdSuffix = if (providers.gradleProperty("flow.prBuild").isPresent) ".nightly.pr" else ".nightly"
            versionNameSuffix = "-nightly"
            matchingFallbacks += "release"
            buildConfigField("String", "UPDATE_CHANNEL", "\"nightly\"")
            val nightlyKey = signingConfigs.getByName("nightly")
            signingConfig = if (nightlyKey.storeFile?.exists() == true) nightlyKey else signingConfigs.getByName("debug")
        }
    }

    sourceSets {
        getByName("androidTest").assets.directories.add("$projectDir/schemas")
        // auth ships github's updater and Discord as they are, rather than a copy of them. Its manifest repeats
        // github's entries for them; AuthManifestTest keeps the two in step.
        getByName("auth") {
            kotlin.directories.add("$projectDir/src/github/java")
        }
        getByName("testAuth").kotlin.directories.add("$projectDir/src/testGithub/java")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true // Enable desugaring
    }

    packaging {
        resources {
            excludes +=
                listOf(
                    "/META-INF/{AL2.0,LGPL2.1}",
                    "/META-INF/INDEX.LIST",
                    "/META-INF/DEPENDENCIES",
                    "/META-INF/*.version",
                    "org/bouncycastle/**/*.properties",
                    "DebugProbesKt.bin",
                )
        }
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    testOptions {
        unitTests {
            isReturnDefaultValues = true
            isIncludeAndroidResources = true
        }
    }
}

// Robolectric fetches its Android image from Maven Central inside each test JVM, and CI runs kept
// failing on HTTP 429 there. Gradle resolves it instead (from the mirror in settings.gradle.kts, cached
// on the runners), and the tests read it offline; a test on any other SDK fails at once.
val robolectricAndroidAll by configurations.creating { isTransitive = false }
dependencies { robolectricAndroidAll(libs.robolectric.android.all) }
val robolectricJarsDir = layout.buildDirectory.dir("robolectric-jars")
val robolectricJars =
    tasks.register<Sync>("robolectricJars") {
        from(robolectricAndroidAll)
        into(robolectricJarsDir)
    }

tasks.withType<Test>().configureEach {
    inputs.files(robolectricJars)
    val jarsDir = robolectricJarsDir.map { it.asFile.absolutePath }
    jvmArgumentProviders.add(
        CommandLineArgumentProvider {
            listOf("-Drobolectric.offline=true", "-Drobolectric.dependency.dir=${jarsDir.get()}")
        },
    )
    maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceAtLeast(1)
    // MockK keeps every mock and the arguments it recorded until the process ends, so hundreds of test
    // classes outgrow Gradle's default of 512 MB.
    maxHeapSize = "1g"
    // `-Dflow.fuzz.cases=N` and `-Dflow.fuzz.seed=S` reach the property tests.
    for (name in listOf("flow.fuzz.cases", "flow.fuzz.seed")) providers.systemProperty(name).orNull?.let { systemProperty(name, it) }
    // A failure's cause, e.g. what an earlier test leaked into runTest, otherwise only reaches the HTML report.
    testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}

// kotlin-reflect comes in through ktor-server-core, which only reaches it in development mode, and
// stdlib routes every ::class through it once it is on the classpath. MockK needs it, so tests keep it.
configurations.matching { it.name.endsWith("ReleaseRuntimeClasspath") || it.name.endsWith("NightlyRuntimeClasspath") }.configureEach {
    exclude(group = "org.jetbrains.kotlin", module = "kotlin-reflect")
}

// One profile for every shipped variant: foss, nightly and github run the same startup code, and
// a per-variant profile left foss and nightly with library profiles only (#1301).
baselineProfile {
    mergeIntoMain = true
}

// CI nightlies are numbered by workflow run: versionCode = run, versionName = <next>-nightly.<run>+<sha>.
// Local nightly builds keep defaultConfig's version, so they never replace a CI nightly.
androidComponents {
    onVariants(selector().withBuildType("nightly")) { variant ->
        val run = providers.environmentVariable("GITHUB_RUN_NUMBER").map(String::toInt)
        val sha = providers.environmentVariable("GITHUB_SHA").map { it.take(7) }
        val base = providers.gradleProperty("flow.nightlyBaseVersion")
        variant.outputs.forEach { output ->
            val localCode = output.versionCode.get()
            val localName = output.versionName.get()
            output.versionCode.set(run.orElse(localCode))
            output.versionName.set(
                base
                    .zip(run) { name, number -> "$name-nightly.$number" }
                    .zip(sha) { name, commit -> "$name+$commit" }
                    .orElse(localName),
            )
        }
        variant.buildConfigFields?.put(
            "NIGHTLY_RUN",
            run
                .map { BuildConfigField("int", it.toString(), null) }
                .orElse(BuildConfigField("int", "0", null)),
        )
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
    }
}

composeCompiler {
    if (project.findProperty("composeCompilerReports") == "true") {
        val reportsDir = layout.buildDirectory.dir("compose_compiler")
        reportsDestination = reportsDir
        metricsDestination = reportsDir
    }
}

dependencies {
    // --- Core Android ---
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigationevent)

    // --- Compose (Using BOM is best practice) ---
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)

    // --- Navigation ---
    implementation(libs.androidx.navigation.compose)

    // --- Lifecycle & Architecture ---
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.window)
    implementation(libs.androidx.window.core)
    implementation(libs.androidx.material3.adaptive.layout)
    implementation(libs.androidx.material3.adaptive.navigation)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.biometric.compose)

    // --- Image Loading ---
    implementation(libs.coil.compose)
    implementation(libs.compose.reorderable)
    implementation(libs.coil.video)
    implementation(libs.coil.gif)
    implementation(libs.coil.network.okhttp)
    implementation("androidx.palette:palette-ktx:1.0.0")

    "authImplementation"(project(":auth:android"))

    // --- Dependency Injection ---
    implementation(libs.hilt.android)
    ksp(libs.hilt.android.compiler)
    implementation(libs.hilt.navigation.compose)

    // --- Data & Network ---

    // Networking
    implementation(libs.okhttp)

    // The player script's signature and n functions, run without a WebView or JS engine
    implementation(libs.quackjs)

    // Ktor (Managed in libs.versions.toml)
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.ktor.client.encoding)

    // --- Device Sync (FLOW-SYNC/1) ---
    implementation(libs.ktor.server.core) {
        exclude(group = "org.fusesource.jansi", module = "jansi")
    }
    implementation(libs.ktor.server.cio)
    implementation(libs.ktor.server.websockets)
    implementation(libs.zxing.core)
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)

    // Serialization & JSON
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.gson)

    // Linked devices: Ed25519, X25519 and HPKE, recovery words
    implementation(libs.bouncycastle.bcprov)
    implementation(libs.kotlin.bip39)

    // --- Media Playback ---
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)
    implementation(libs.androidx.media3.common)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(libs.androidx.media3.exoplayer.dash)
    implementation(libs.androidx.media3.datasource)
    implementation(libs.androidx.media3.datasource.okhttp)
    implementation(libs.androidx.media3.muxer)
    implementation(libs.androidx.media3.inspector)
    implementation(libs.androidx.media)

    // --- Database & Storage ---
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)
    // implementation(libs.androidx.datastore) // In TOML if needed

    // --- Home-screen widgets (Jetpack Glance) ---
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)
    implementation(libs.androidx.graphics.shapes)

    // --- Async & Utils ---
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.paging.runtime.ktx)
    implementation(libs.androidx.paging.compose)

    implementation(libs.androidx.work.runtime.ktx)

    implementation(libs.brotli)

    // --- Baseline profiles ---
    // Runtime installer for the merged baseline profile. AGP merges profiles shipped inside
    // library AARs (Compose, RecyclerView, ...) at build time; this applies them at runtime,
    // which matters for sideloaded/F-Droid installs that bypass Play's cloud profiles.
    implementation(libs.androidx.profileinstaller)
    // Trace sections the startup and Home benchmarks measure (#1301); already on the classpath through Compose.
    implementation(libs.androidx.tracing)
    baselineProfile(project(":benchmark"))

    // Desugaring for older Android versions
    coreLibraryDesugaring(libs.desugar.jdk.libs.nio)

    // --- Testing ---
    testImplementation(libs.junit)
    // A second HPKE implementation the epoch-key wrap is checked against
    testImplementation(libs.conscrypt.openjdk.uber)
    testImplementation(libs.kxml2)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.mockk)
    testImplementation(libs.truth)
    // Han word breaker for tests; the JDK breaker does not split Han runs.
    testImplementation(libs.icu4j)
    testImplementation(libs.turbine)
    testImplementation(libs.androidx.glance.appwidget.testing)
    testImplementation(libs.hilt.android.testing)
    kspTest(libs.hilt.android.compiler)

    // Compose UI tests in the JVM (Robolectric) so CI's unit-test task covers them
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.ui.test.junit4)

    // Room migration tests (device-sync schema 20→23)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    androidTestImplementation(libs.hilt.android.testing)
    kspAndroidTest(libs.hilt.android.compiler)

    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}

// Allow references to generated code
ksp {
    arg("dagger.fastInit", "enabled")
}

hilt {
    enableAggregatingTask = true
}
