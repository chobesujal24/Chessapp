import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.io.File
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import org.gradle.api.DefaultTask
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  ndkVersion = "29.0.13113456"
  externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.22.1" } }

  defaultConfig {
    applicationId = "com.aistudio.acasmobile.pkcamw"
    minSdk = 24
    targetSdk = 36
    // CI supplies a monotonically increasing code for published releases.
    versionCode = providers.gradleProperty("releaseVersionCode").orNull?.toInt() ?: 1
    versionName = providers.gradleProperty("releaseVersionName").orNull ?: "1.0"

    buildConfigField(
      "String",
      "UPDATE_MANIFEST_URL",
      "\"https://github.com/chobesujal24/Chessapp/releases/latest/download/manifest.json\""
    )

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
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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
  // Publish a universal APK for older updaters and one APK per CPU architecture.
  // The per-ABI APKs keep the same features and version code, but avoid shipping
  // native runtimes for processors that the device cannot use.
  splits {
    abi {
      // Keep local/debug builds unchanged; release CI opts in explicitly.
      isEnable = providers.gradleProperty("splitReleaseApks").map { it.toBoolean() }.getOrElse(false)
      reset()
      include("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
      isUniversalApk = true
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
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// A typed task keeps the action independent of the build script, so it can be
// serialized by Gradle's configuration cache. The URL and digest are inputs:
// changing either invalidates the task's up-to-date state.
abstract class PrepareSherpaRuntime : DefaultTask() {
  @get:Input
  abstract val sourceUrl: Property<String>

  @get:Input
  abstract val expectedSha256: Property<String>

  @get:OutputFile
  abstract val outputFile: RegularFileProperty

  @TaskAction
  fun prepare() {
    val out = outputFile.get().asFile
    val expected = expectedSha256.get()
    if (!out.isFile || sha256(out) != expected) {
      out.parentFile.mkdirs()
      val part = File(out.parentFile, out.name + ".part")
      try {
        URI(sourceUrl.get()).toURL().openStream().use { input ->
          part.outputStream().use { input.copyTo(it) }
        }
        check(sha256(part) == expected) { "Sherpa runtime checksum mismatch" }
        Files.move(part.toPath(), out.toPath(), StandardCopyOption.REPLACE_EXISTING)
      } finally {
        part.delete()
      }
    }
  }

  private fun sha256(file: File): String {
    val md = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
      val buf = ByteArray(64 * 1024)
      while (true) {
        val n = input.read(buf)
        if (n < 0) break
        md.update(buf, 0, n)
      }
    }
    return md.digest().joinToString("") { "%02x".format(it) }
  }
}

// Official Sherpa-ONNX Android runtime. Download at build time, never commit the
// large prebuilt; verify the release asset before Gradle packages it.
val sherpaRuntime = layout.buildDirectory.file("third-party/sherpa-onnx-1.12.18.aar")
val prepareSherpaRuntime = tasks.register<PrepareSherpaRuntime>("prepareSherpaRuntime") {
  sourceUrl.set("https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.12.18/sherpa-onnx-static-link-onnxruntime-1.12.18.aar")
  expectedSha256.set("9998dced35218ed333d75872a003ae5b9c8e5e6139c28b1aafb627b18bbb6361")
  outputFile.set(sherpaRuntime)
}

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.process)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  // implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  implementation(libs.firebase.ai)
  // Uncomment to use Firestore:
  // implementation(libs.firebase.firestore)

  // Uncomment ALL FOUR of the following dependencies together to use Firebase Auth and Google
  // Sign-In via Credential Manager:
  // implementation(libs.firebase.auth)
  // implementation(libs.androidx.credentials)
  // implementation(libs.androidx.credentials.play.services)
  // implementation(libs.googleid)
  implementation(libs.firebase.appcheck.recaptcha)
  implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  implementation(files(sherpaRuntime).builtBy(prepareSherpaRuntime))
  implementation("org.apache.commons:commons-compress:1.27.1")
  // Stockfish 18 (full NNUE), GPL-3.0. See THIRD_PARTY_NOTICES.md.
  implementation("fr.axl-lvy:stockfish-multiplatform:0.1.0")
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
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
  "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}
