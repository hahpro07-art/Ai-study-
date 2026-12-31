import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

// The publishing job restores both inputs before invoking Gradle. PR checks have no credentials.
val googleConfig = layout.projectDirectory.file("google-services.json").asFile
if (googleConfig.exists()) {
  val projectInfo = groovy.json.JsonSlurper().parse(googleConfig) as Map<*, *>
  require((projectInfo["project_info"] as? Map<*, *>)?.get("project_id") == "knowra-2007") {
    "Use google-services.json from knowra-2007 for com.knowra.app"
  }
  val applet = layout.projectDirectory.file("src/main/res/values/firebase_applet_config.xml").asFile
  val strings = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
    .parse(applet).getElementsByTagName("string")
  require((0 until strings.length).any {
    val element = strings.item(it)
    element.attributes.getNamedItem("name")?.nodeValue == "firestore_database_id" &&
      element.textContent.trim() == "(default)"
  }) { "Firebase config must use the (default) Firestore database" }
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.knowra.app"
    minSdk = 24
    targetSdk = 36
    val ciVersionCode = System.getenv("SCHOLARAI_VERSION_CODE")?.trim()?.toIntOrNull()
      ?: (project.findProperty("SCHOLARAI_VERSION_CODE") as? String)?.trim()?.toIntOrNull()
    val ciVersionName = System.getenv("SCHOLARAI_VERSION_NAME")?.trim()?.takeIf { it.isNotEmpty() }
      ?: (project.findProperty("SCHOLARAI_VERSION_NAME") as? String)?.trim()?.takeIf { it.isNotEmpty() }
    versionCode = ciVersionCode ?: 1
    versionName = ciVersionName ?: "1.0"

    val envFileValues = rootProject.file(".env").takeIf { it.exists() }?.readLines()
      ?.mapNotNull { line ->
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("#")) return@mapNotNull null
        val eqIdx = trimmed.indexOf('=')
        if (eqIdx <= 0) return@mapNotNull null
        val k = trimmed.substring(0, eqIdx).trim()
        val v = trimmed.substring(eqIdx + 1).trim().removeSurrounding("\"")
        k to v
      }?.toMap().orEmpty()

    fun resolveBuildConfigString(key: String): String {
      val raw = System.getenv(key)?.trim()?.takeIf { it.isNotEmpty() }
        ?: (project.findProperty(key) as? String)?.trim()?.takeIf { it.isNotEmpty() }
        ?: envFileValues[key]?.trim()?.takeIf { it.isNotEmpty() }
        ?: ""
      val escaped = raw.replace("\\", "\\\\").replace("\"", "\\\"")
      return "\"$escaped\""
    }

    buildConfigField("boolean", "METERED_STUDY", providers.gradleProperty("KNOWRA_METERED_STUDY").orNull.toBoolean().toString())
    buildConfigField("String", "UPDATE_MANIFEST_URL", resolveBuildConfigString("UPDATE_MANIFEST_URL"))
    buildConfigField("String", "UPDATE_MANIFEST_DRIVE_FILE_ID", resolveBuildConfigString("UPDATE_MANIFEST_DRIVE_FILE_ID"))
    buildConfigField("String", "UPDATE_SIGNING_PUBLIC_KEY_BASE64", resolveBuildConfigString("UPDATE_SIGNING_PUBLIC_KEY_BASE64"))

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
  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      all { testTask ->
        // A fresh JVM per test class prevents Robolectric/Compose global window and
        // idling state from one class leaking into the next. Do not skip UI tests:
        // both RTL/LTR file gesture cases must remain part of the release gate.
        testTask.forkEvery = 1
        // Tablet Compose and full-resolution scan tests need a bounded heap.
        testTask.maxHeapSize = "1536m"
        val offlineProp = providers.gradleProperty("robolectric.offline").orNull
        if (offlineProp != null) {
          testTask.systemProperty("robolectric.offline", offlineProp)
        }
        val depDirProp = providers.gradleProperty("robolectric.dependency.dir").orNull
        if (depDirProp != null) {
          testTask.systemProperty("robolectric.dependency.dir", depDirProp)
        }
        testTask.systemProperty(
          "robolectric.dependency.repo.url",
          providers.gradleProperty("robolectric.dependency.repo.url")
            .getOrElse("https://maven-central.storage-download.googleapis.com/maven2")
        )
        testTask.systemProperty(
          "robolectric.dependency.repo.id",
          providers.gradleProperty("robolectric.dependency.repo.id")
            .getOrElse("google-maven-central-mirror")
        )
      }
    }
  }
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
  ignoreList.add("UPDATE_MANIFEST_URL")
  ignoreList.add("UPDATE_MANIFEST_DRIVE_FILE_ID")
  ignoreList.add("UPDATE_SIGNING_PUBLIC_KEY_BASE64")
}

ksp {
  arg("room.schemaLocation", "$projectDir/schemas")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation("com.android.billingclient:billing:8.3.0")
  implementation("com.google.firebase:firebase-functions")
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
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  // implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  // implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  implementation(libs.firebase.ai)
  implementation(libs.firebase.firestore)
  implementation(libs.firebase.auth)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  implementation(libs.play.services.auth)
  implementation(libs.androidx.work.runtime.ktx)
  implementation(libs.firebase.appcheck.recaptcha)
  implementation("com.google.mlkit:text-recognition:16.0.1")
  debugImplementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.pdfbox.android)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  // implementation(libs.okhttp)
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

dependencies {
    implementation("com.k2fsa:sherpa-onnx:1.13.3@aar")
    implementation("org.apache.commons:commons-compress:1.27.1")
}
