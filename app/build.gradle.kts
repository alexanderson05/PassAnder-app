import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.google.devtools.ksp)
}

apply(plugin = "com.google.gms.google-services")

android {
  namespace = "com.example"
  compileSdk = 36

  defaultConfig {
    applicationId = "ir.alexproject.passander"
    minSdk = 29
    targetSdk = 36
    versionCode = 1
    versionName = "1.0.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    val workerUrl = providers.environmentVariable("PASSANDER_API_BASE_URL")
      .orElse("https://passander.example.invalid").get().trimEnd('/')
    require(workerUrl.matches(Regex("https://[a-zA-Z0-9.-]+(:[0-9]+)?"))) {
      "PASSANDER_API_BASE_URL must be an HTTPS origin"
    }
    buildConfigField("String", "PASSANDER_API_BASE_URL", "\"$workerUrl\"")
    buildConfigField("String", "PASSANDER_TURNSTILE_SITE_KEY", "\"\"")
  }

  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = System.getenv("KEY_ALIAS")
      keyPassword = System.getenv("KEY_PASSWORD")
    }
  }

  buildTypes {
    release {
      isCrunchPngs = true
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig = signingConfigs.getByName("release")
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
  packaging {
    resources {
      excludes += listOf(
        "META-INF/versions/9/OSGI-INF/MANIFEST.MF",
        "org/bouncycastle/pqc/crypto/picnic/*.properties",
        "org/bouncycastle/x509/CertPathReviewerMessages*"
      )
    }
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  implementation(libs.firebase.messaging)
  // implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.biometric)
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.core)
  implementation(libs.androidx.camera.lifecycle)
  implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  // implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.fragment.ktx)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.androidx.work.runtime.ktx)
  implementation(libs.bouncycastle.prov)
  // implementation(libs.coil.compose)
  implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  // Uncomment to use Firestore:
  // implementation(libs.firebase.firestore)

  // Uncomment ALL FOUR of the following dependencies together to use Firebase Auth and Google
  // Sign-In via Credential Manager:
  // implementation(libs.firebase.auth)
  // implementation(libs.androidx.credentials)
  // implementation(libs.androidx.credentials.play.services)
  // implementation(libs.googleid)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.kotlinx.serialization.json)
  // implementation(libs.logging.interceptor)
  // implementation(libs.mlkit.barcode.scanning)
  // implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  implementation(libs.retrofit)
  implementation(libs.zxing.core)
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
  debugImplementation(libs.androidx.compose.ui.tooling)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  "ksp"(libs.androidx.room.compiler)
  "ksp"(libs.moshi.kotlin.codegen)
}

val archiveRoot = layout.buildDirectory.dir("archives")
val artifactTimestamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS")

fun artifactSha256(file: File): String {
  val digest = MessageDigest.getInstance("SHA-256")
  if (file.isDirectory) {
    file.walkTopDown().filter { it.isFile }.sortedBy { it.relativeTo(file).invariantSeparatorsPath }.forEach { child ->
      digest.update(child.relativeTo(file).invariantSeparatorsPath.toByteArray())
      child.inputStream().use { input ->
        val buffer = ByteArray(8192)
        while (true) {
          val read = input.read(buffer)
          if (read < 0) break
          digest.update(buffer, 0, read)
        }
      }
    }
  } else {
    file.inputStream().use { input ->
      val buffer = ByteArray(8192)
      while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        digest.update(buffer, 0, read)
      }
    }
  }
  return digest.digest().joinToString("") { "%02X".format(it) }
}

fun archiveFileWithoutOverwrite(source: File, artifactType: String, extension: String): File? {
  if (!source.exists()) return null
  val digest = artifactSha256(source)
  val directory = archiveRoot.get().asFile
  directory.mkdirs()
  val version = android.defaultConfig.versionName!!.replace(Regex("[^A-Za-z0-9._-]"), "_")
  val build = android.defaultConfig.versionCode
  val prefix = "PassAnder-$artifactType-v$version-build-$build"
  val existing = directory.listFiles()?.firstOrNull {
    it.name.startsWith("$prefix-") && it.name.endsWith("-$digest.$extension")
  }
  if (existing != null) {
    logger.lifecycle("Artifact with identical SHA-256 already archived: ${existing.name}")
    return existing
  }

  val timestamp = LocalDateTime.now().format(artifactTimestamp)
  while (true) {
    val target = directory.resolve("$prefix-$timestamp-${UUID.randomUUID().toString().take(8)}-$digest.$extension")
    try {
      if (source.isDirectory) {
        ZipOutputStream(Files.newOutputStream(target.toPath(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)).use { zip ->
          source.walkTopDown().filter { it.isFile }.forEach { child ->
            val name = child.relativeTo(source).invariantSeparatorsPath
            zip.putNextEntry(ZipEntry(name))
            child.inputStream().use { it.copyTo(zip) }
            zip.closeEntry()
          }
        }
      } else {
        Files.copy(source.toPath(), target.toPath(), StandardCopyOption.COPY_ATTRIBUTES)
      }
      logger.lifecycle("Archived $artifactType: ${target.absolutePath} (SHA-256 $digest)")
      return target
    } catch (e: java.nio.file.FileAlreadyExistsException) {
      logger.warn("Archive name collision; generating another unique filename.")
    }
  }
}

val archivePriorDebugApk = tasks.register("archivePriorDebugApk") {
  notCompatibleWithConfigurationCache("Archives build artifacts using a script-level helper.")
  doLast {
    archiveFileWithoutOverwrite(
      layout.buildDirectory.file("outputs/apk/debug/app-debug.apk").get().asFile,
      "debug",
      "apk"
    )
  }
}

tasks.configureEach {
  if (name == "assembleDebug") {
    dependsOn(archivePriorDebugApk)
  }
}

tasks.register("archiveDebugApk") {
  group = "distribution"
  description = "Archives the current debug APK under a unique, content-addressed filename."
  notCompatibleWithConfigurationCache("Archives build artifacts using a script-level helper.")
  dependsOn("assembleDebug")
  doLast {
    val apk = layout.buildDirectory.file("outputs/apk/debug/app-debug.apk").get().asFile
    if (!apk.isFile || apk.length() == 0L) {
      throw GradleException("Debug APK is missing or empty: ${apk.absolutePath}")
    }
    archiveFileWithoutOverwrite(apk, "debug", "apk")
      ?: throw GradleException("Debug APK could not be archived.")
  }
}

val archivePriorDebugUnitTestReport = tasks.register("archivePriorDebugUnitTestReport") {
  notCompatibleWithConfigurationCache("Archives test reports using a script-level helper.")
  doLast {
    val report = layout.buildDirectory.dir("reports/tests/testDebugUnitTest").get().asFile
    if (report.isDirectory) {
      archiveFileWithoutOverwrite(report, "android-unit-tests", "zip")
    }
  }
}

val archiveDebugUnitTestReport = tasks.register("archiveDebugUnitTestReport") {
  group = "verification"
  description = "Archives the Android unit-test report without overwriting prior reports."
  notCompatibleWithConfigurationCache("Archives test reports using a script-level helper.")
  doLast {
    val report = layout.buildDirectory.dir("reports/tests/testDebugUnitTest").get().asFile
    if (report.isDirectory) {
      archiveFileWithoutOverwrite(report, "android-unit-tests", "zip")
    } else {
      logger.lifecycle("No Android unit-test HTML report was generated.")
    }
  }
}

tasks.configureEach {
  if (name == "testDebugUnitTest") {
    dependsOn(archivePriorDebugUnitTestReport)
    finalizedBy(archiveDebugUnitTestReport)
  }
}
