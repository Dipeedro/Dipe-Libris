plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.secrets)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.dipelibris.mrxvkq"
    minSdk = 24
    targetSdk = 36
    // CI builds inject a monotonic versionCode (1000 + github.run_number) via -PversionCode or
    // DIPE_VERSION_CODE; local/AI Studio builds fall back to 3. Note: once a CI build (> 1000) is
    // installed, an AI Studio APK with versionCode 3 cannot overwrite it due to Android downgrade
    // protection—subsequent updates must continue coming from GitHub Actions.
    val rawVersionCode =
      providers.gradleProperty("versionCode").orNull
        ?: providers.environmentVariable("DIPE_VERSION_CODE").orNull
    val resolvedVersionCode =
      if (rawVersionCode.isNullOrBlank()) {
        3
      } else {
        rawVersionCode.trim().toIntOrNull()?.takeIf { it > 0 }
          ?: error("Invalid versionCode override: '$rawVersionCode'. Expected a positive integer.")
      }
    versionCode = resolvedVersionCode
    // Single source of truth for the public version: /version.properties.
    // The same value must be the newest entry in tools/history/releases.json;
    // tools/history/generate.py and CI fail when they diverge. The APK file
    // name is derived from this versionName by the workflow.
    val resolvedVersionName =
      rootProject.file("version.properties").readLines()
        .firstOrNull { it.trimStart().startsWith("versionName=") }
        ?.substringAfter('=')?.trim().orEmpty()
    require(Regex("""^\d+\.\d+\.\d+$""").matches(resolvedVersionName)) {
      "Invalid versionName in version.properties: '$resolvedVersionName'. Expected X.Y.Z."
    }
    versionName = resolvedVersionName

    // Build identity (Dev Mode): injected by CI so every compilation is
    // uniquely identifiable, including re-runs of the same commit
    // (run_attempt + timestamp differ when sha/run_number do not).
    // Local/AI Studio builds fall back to honest "unknown"/"local"
    // defaults instead of inventing provenance. These fields exist in
    // every build type, including release/production.
    fun identityField(property: String, environment: String, fallback: String): String {
      val raw =
        providers.gradleProperty(property).orNull
          ?: providers.environmentVariable(environment).orNull
      val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: fallback
      require(value.none { it == '"' || it == '\\' || it == '\n' }) {
        "Invalid build identity value for $property"
      }
      return "\"$value\""
    }
    buildConfigField("String", "GIT_SHA", identityField("gitSha", "DIPE_GIT_SHA", "unknown"))
    buildConfigField(
      "String",
      "GIT_BRANCH",
      identityField("gitBranch", "DIPE_GIT_BRANCH", "unknown"),
    )
    buildConfigField(
      "String",
      "CI_RUN_NUMBER",
      identityField("ciRunNumber", "DIPE_CI_RUN_NUMBER", ""),
    )
    buildConfigField(
      "String",
      "CI_RUN_ATTEMPT",
      identityField("ciRunAttempt", "DIPE_CI_RUN_ATTEMPT", ""),
    )
    buildConfigField("String", "CI_EVENT", identityField("ciEvent", "DIPE_CI_EVENT", "local"))
    buildConfigField(
      "String",
      "BUILD_ORIGIN",
      identityField("buildOrigin", "DIPE_BUILD_ORIGIN", "local"),
    )
    buildConfigField(
      "String",
      "BUILD_TIME_UTC",
      identityField("buildTimeUtc", "DIPE_BUILD_TIME_UTC", ""),
    )
    buildConfigField(
      "String",
      "PR_HEAD_SHA",
      identityField("prHeadSha", "DIPE_PR_HEAD_SHA", ""),
    )
    val gitDirty =
      providers.gradleProperty("gitDirty").orNull
        ?: providers.environmentVariable("DIPE_GIT_DIRTY").orNull
    buildConfigField("boolean", "GIT_DIRTY", if (gitDirty?.trim() == "true") "true" else "false")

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
      isShrinkResources = true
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

ksp {
  arg("room.schemaLocation", "$projectDir/schemas")
}

secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
}

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  // implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.core)
  implementation(libs.androidx.camera.lifecycle)
  implementation(libs.androidx.camera.view)
  implementation(libs.androidx.camera.mlkit.vision)
  implementation(libs.mlkit.barcode.scanning)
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
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  implementation(libs.converter.kotlinx.serialization)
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
  implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  implementation(libs.retrofit)
  testImplementation(libs.androidx.room.testing)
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
