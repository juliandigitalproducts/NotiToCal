// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

import com.android.build.api.variant.FilterConfiguration
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.io.File
import java.util.Properties
import java.util.zip.ZipFile

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.android)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.aboutlibraries.android)
}

// In-app license list (Settings → Privacy & about → Open-source licenses), generated from the resolved dependencies
// including transitive ones, with full license texts. Overrides for proprietary Google components: config/aboutlibraries.
aboutLibraries {
  collect {
    configPath.set(rootProject.layout.projectDirectory.dir("config/aboutlibraries"))
  }
  export {
    prettyPrint.set(true)
  }
}

val versionProps = Properties().apply {
  load(rootProject.file("version.properties").inputStream())
}

// Release ABIs: one APK each (no universal APK, no x86/x86_64). versionCode scheme from 0.1.8 on: the base comes from
// version.properties, the APKs get base*10+1 (armeabi-v7a) and base*10+2 (arm64-v8a), the AAB (Play Store) and
// universal builds base*10+3. The CI raises the base by 1 per release.
val releaseAbis = listOf("armeabi-v7a", "arm64-v8a")
val versionBase = versionProps.getProperty("versionCode").toInt()
// -PnotitocalAllAbis keeps every ABI in one APK (CI emulator smoke test on x86_64).
val allAbis = project.hasProperty("notitocalAllAbis")
// Every app bundle is the Play Store build (bundles run in their own Gradle call, see the splits below); -PnotitocalPlay
// makes a Play-like APK for tests. The Play build drops ACCESS_BACKGROUND_LOCATION (src/play/AndroidManifest.xml): the
// location history there records only while the app is open, plus the Google Maps timeline import. The APKs on GitHub
// keep sampling in the background.
val buildingBundle = gradle.startParameter.taskNames.any { it.substringAfterLast(':').startsWith("bundle", ignoreCase = true) }
val playBuild = buildingBundle || project.hasProperty("notitocalPlay")

android {
  namespace = "de.juliandigitalproducts.notitocal"
  compileSdk = 37

  defaultConfig {
    applicationId = "de.juliandigitalproducts.notitocal"
    minSdk = 31
    targetSdk = 37
    // Single source for local and CI builds (C26): version.properties. Per-ABI APKs: see androidComponents below.
    versionCode = versionBase * 10 + 3
    versionName = versionProps.getProperty("versionName")
    vectorDrawables.useSupportLibrary = true
    // Instrumented E2E tests (app/src/androidTest), run on an emulator or device: ./gradlew :app:connectedDebugAndroidTest
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    buildConfigField("boolean", "PLAY_BUILD", playBuild.toString())
  }
  if (playBuild) {
    // Build-type manifests overlay the main one; there are no src/debug or src/release manifests otherwise.
    sourceSets.getByName("debug").manifest.srcFile("src/play/AndroidManifest.xml")
    sourceSets.getByName("release").manifest.srcFile("src/play/AndroidManifest.xml")
  }

  // Robolectric tests run the real pipeline, which needs the app's strings.
  testOptions.unitTests.isIncludeAndroidResources = true

  // Release signing: notitocal-release.keystore.properties or NOTITOCAL_KEYSTORE_* env vars.
  // Without a release key the release build stops (as in EV Trigger Flows). The public preview key in signing/ is only
  // used when asked for explicitly with -PnotitocalPreview (CI smoke test, forks); such builds are never published.
  val keystorePropertiesFile = rootProject.file("../notitocal-release.keystore.properties").takeIf { it.exists() }
    ?: rootProject.file("notitocal-release.keystore.properties").takeIf { it.exists() }
  val keystoreProps = Properties().apply {
    if (keystorePropertiesFile != null) {
      load(keystorePropertiesFile.inputStream())
    }
  }

  val releaseStorePath = System.getenv("NOTITOCAL_KEYSTORE_FILE")
    ?: keystoreProps.getProperty("storeFile")
    ?: rootProject.file("../notitocal-release.jks").takeIf { it.exists() }?.absolutePath
  val releaseStorePassword = System.getenv("NOTITOCAL_KEYSTORE_PASSWORD")
    ?: keystoreProps.getProperty("storePassword")
  val releaseKeyAlias = System.getenv("NOTITOCAL_KEY_ALIAS")
    ?: keystoreProps.getProperty("keyAlias")
    ?: "notitocal"
  val releaseKeyPassword = System.getenv("NOTITOCAL_KEY_PASSWORD")
    ?: keystoreProps.getProperty("keyPassword")
    ?: releaseStorePassword

  val isReleaseConfigured = !releaseStorePath.isNullOrBlank() && !releaseStorePassword.isNullOrBlank()
  val previewRequested = project.hasProperty("notitocalPreview")

  // Preview signing (only with -PnotitocalPreview when no release key is configured):
  // Env NOTITOCAL_PREVIEW_* -> Gradle property notitocalPreview* -> signing/preview.properties (gitignored).
  // If missing, preview signing is left unconfigured so tests, lint and debug builds still run;
  // only tasks that actually sign a release artifact fail with a clear error.
  val previewPropsFile = rootProject.file("signing/preview.properties").takeIf { it.exists() }
  val previewProps = Properties().apply {
    if (previewPropsFile != null) {
      previewPropsFile.inputStream().use { load(it) }
    }
  }
  val previewStoreFile = rootProject.file("signing/preview.keystore")
  val previewStorePassword = System.getenv("NOTITOCAL_PREVIEW_STORE_PASSWORD")?.takeIf { it.isNotBlank() }
    ?: (project.findProperty("notitocalPreviewStorePassword") as? String)?.takeIf { it.isNotBlank() }
    ?: previewProps.getProperty("storePassword")?.takeIf { it.isNotBlank() }
  val previewKeyPassword = System.getenv("NOTITOCAL_PREVIEW_KEY_PASSWORD")?.takeIf { it.isNotBlank() }
    ?: (project.findProperty("notitocalPreviewKeyPassword") as? String)?.takeIf { it.isNotBlank() }
    ?: previewProps.getProperty("keyPassword")?.takeIf { it.isNotBlank() }
    ?: previewStorePassword
  val isPreviewConfigured = previewStoreFile.exists() &&
    !previewStorePassword.isNullOrBlank() &&
    !previewKeyPassword.isNullOrBlank()
  val previewSigning = mapOf(
    "storePassword" to previewStorePassword,
    "keyPassword" to previewKeyPassword,
  )

  if (!isReleaseConfigured && !previewRequested) {
    gradle.taskGraph.whenReady {
      if (allTasks.any { it.project == project && it.name.contains("Release") && (it.name.startsWith("package") || it.name.startsWith("bundle")) }) {
        throw GradleException(
          "No NotiToCal release key: set NOTITOCAL_KEYSTORE_FILE/_PASSWORD/NOTITOCAL_KEY_ALIAS/_PASSWORD " +
            "or ../notitocal-release.keystore.properties. For a test build with the public preview key add -PnotitocalPreview.",
        )
      }
    }
  } else if (!isReleaseConfigured && previewRequested && !isPreviewConfigured) {
    gradle.taskGraph.whenReady {
      val needsPreviewSigning = allTasks.any {
        it.project == project && (
          (it.name.endsWith("Release") && (it.name.startsWith("package") || it.name.startsWith("bundle") || it.name.startsWith("validateSigning"))) ||
            (it.name.endsWith("ReleaseBundle") && (it.name.startsWith("package") || it.name.startsWith("sign")))
          )
      }
      if (needsPreviewSigning) {
        throw GradleException(
          "Preview signing requested (-PnotitocalPreview), but preview keystore credentials are missing: " +
            "set NOTITOCAL_PREVIEW_STORE_PASSWORD / NOTITOCAL_PREVIEW_KEY_PASSWORD, " +
            "-PnotitocalPreviewStorePassword / -PnotitocalPreviewKeyPassword, or create signing/preview.properties.",
        )
      }
    }
  }

  signingConfigs {
    if (isReleaseConfigured) {
      create("release") {
        storeFile = file(releaseStorePath)
        storePassword = releaseStorePassword
        keyAlias = releaseKeyAlias
        keyPassword = releaseKeyPassword
      }
    } else if (previewRequested && isPreviewConfigured) {
      create("release") {
        storeFile = previewStoreFile
        storePassword = previewSigning["storePassword"]
        keyAlias = "preview"
        keyPassword = previewSigning["keyPassword"]
      }
    }
  }

  buildFeatures {
    compose = true
    buildConfig = true
  }

  buildTypes {
    release {
      if (isReleaseConfigured || (previewRequested && isPreviewConfigured)) {
        signingConfig = signingConfigs.getByName("release")
      }
      buildConfigField("boolean", "PREVIEW_SIGNED", (!isReleaseConfigured).toString())
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(
        getDefaultProguardFile("proguard-android-optimize.txt"),
        "proguard-rules.pro",
      )
    }
    debug {
      buildConfigField("boolean", "PREVIEW_SIGNED", "true")
    }
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  androidResources {
    generateLocaleConfig = true
    // Only the app's own languages (libraries ship dozens more that would show up in the per-app language picker).
    localeFilters += listOf("en", "de", "fr", "es", "it", "pt", "pl", "ja", "zh-rCN", "ru", "tr")
  }
  // One APK per release ABI. App bundles ignore these splits (the Play Store splits by itself).
  // AGP fails in :app:buildReleasePreBundle ("Multiple shrunk-resources files found", issuetracker 402800800) when ABI
  // splits are enabled in a build that makes a bundle. Bundles therefore run in their own Gradle call (see
  // .forgejo/workflows/android.yml) with the splits off.
  splits {
    abi {
      isEnable = !allAbis && !buildingBundle
      reset()
      include(*releaseAbis.toTypedArray())
      isUniversalApk = false
    }
  }
  packaging {
    jniLibs {
      useLegacyPackaging = false
      // The AAB would otherwise carry the x86/x86_64 libraries of MediaPipe and ML Kit.
      if (!allAbis) excludes += listOf("lib/x86/**", "lib/x86_64/**")
    }
  }
  lint {
    abortOnError = true
    // Model / API version strings are not translatable UI text.
    disable += listOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "OldTargetApi")
    // navigation-runtime's lint check crashes (NoClassDefFoundError) on a clean build; routes are plain strings here.
    disable += listOf("WrongNavigateRouteType")
    // Only arm64-v8a and armeabi-v7a are shipped on purpose (on-device model runtime, APK size); x86 ChromeOS is not a target.
    disable += listOf("ChromeOsAbiSupport")
    // Full photo access is wanted: new screenshots in the chosen folders are analysed automatically and quick-capture
    // photos right away; "selected photos only" would miss every new screenshot (see the manifest comment).
    disable += listOf("SelectedPhotoAccess")
  }
}

kotlin {
  compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.activity.compose)
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.ui)
  implementation(libs.androidx.ui.graphics)
  implementation(libs.androidx.ui.tooling.preview)
  implementation(libs.androidx.material3)
  implementation(libs.androidx.material.icons.extended)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.splashscreen)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.androidx.work.runtime.ktx)
  implementation(libs.mediapipe.tasks.genai)
  implementation(libs.mlkit.text.recognition)
  implementation(libs.aboutlibraries.compose.m3)

  testImplementation(libs.junit)
  testImplementation(libs.robolectric)
  testImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.junit)
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.uiautomator)
  debugImplementation(libs.androidx.ui.tooling)
}

// Pipeline harness: the sample messages through the whole local pipeline with fake CalDAV/server/webhook sinks and a
// fixed clock (PipelineHarnessTest), plus the rules-only sample table (PrefilterSamplesTest).
// ./gradlew :app:pipelineHarness  →  app/build/reports/pipeline-harness.md, app/build/reports/prefilter-30-samples.md
val harnessRequested = gradle.startParameter.taskNames.any { it.substringAfterLast(':') == "pipelineHarness" }
tasks.withType<Test>().configureEach {
  if (harnessRequested && name == "testDebugUnitTest") {
    filter {
      includeTestsMatching("*.PipelineHarnessTest")
      includeTestsMatching("*.PrefilterSamplesTest")
    }
    outputs.upToDateWhen { false }
  }
}
tasks.register("pipelineHarness") {
  group = "verification"
  description = "Runs the sample messages through the whole local pipeline (fake targets, fixed clock)."
  dependsOn("testDebugUnitTest")
}

// Google's AARs (ML Kit, Play services, ODML) ship the licenses of the components bundled inside them (Abseil,
// TensorFlow Lite, …) as third_party_licenses.json/.txt; AGP drops these files. This task merges them (identical texts
// grouped) into the asset google_third_party_notices.json, shown in the app next to the AboutLibraries list.
abstract class GoogleThirdPartyNotices : DefaultTask() {
  @get:InputFiles
  @get:PathSensitive(PathSensitivity.NONE)
  abstract val aars: ConfigurableFileCollection

  @get:OutputDirectory
  abstract val outputDir: DirectoryProperty

  @TaskAction
  fun merge() {
    val byName = sortedMapOf<String, String>(String.CASE_INSENSITIVE_ORDER)
    aars.files.filter { it.name.endsWith(".aar") }.sortedBy { it.name }.forEach { aar ->
      ZipFile(aar).use { zip ->
        val index = zip.getEntry("third_party_licenses.json") ?: return@use
        val text = zip.getEntry("third_party_licenses.txt") ?: return@use
        val bytes = zip.getInputStream(text).use { it.readBytes() }
        @Suppress("UNCHECKED_CAST")
        val entries = groovy.json.JsonSlurper().parse(zip.getInputStream(index)) as Map<String, Map<String, Number>>
        entries.forEach { (name, pos) ->
          val start = pos.getValue("start").toInt()
          val length = pos.getValue("length").toInt()
          byName.putIfAbsent(name, String(bytes, start, length, Charsets.UTF_8).trim())
        }
      }
    }
    val grouped = byName.entries.groupBy({ it.value }, { it.key })
      .map { (text, names) -> mapOf("names" to names, "text" to text) }
      .sortedBy { (it["names"] as List<*>).first().toString().lowercase() }
    val dir = outputDir.get().asFile
    dir.mkdirs()
    File(dir, "google_third_party_notices.json").writeText(groovy.json.JsonOutput.toJson(grouped))
  }
}

androidComponents {
  onVariants { variant ->
    // versionCode per ABI APK: base*10+1 (armeabi-v7a), base*10+2 (arm64-v8a); other outputs keep base*10+3.
    variant.outputs.forEach { output ->
      val abi = output.filters.firstOrNull { it.filterType == FilterConfiguration.FilterType.ABI }?.identifier
      val offset = releaseAbis.indexOf(abi) + 1
      if (offset > 0) output.versionCode.set(versionBase * 10 + offset)
    }
    val notices = tasks.register<GoogleThirdPartyNotices>("${variant.name}GoogleThirdPartyNotices") {
      aars.from(
        variant.runtimeConfiguration.incoming.artifactView {
          attributes { attribute(Attribute.of("artifactType", String::class.java), "aar") }
          lenient(true)
        }.files,
      )
    }
    variant.sources.assets?.addGeneratedSourceDirectory(notices, GoogleThirdPartyNotices::outputDir)
  }
}
