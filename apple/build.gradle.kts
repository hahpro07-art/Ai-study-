plugins {
    kotlin("multiplatform") version "2.3.10"
    kotlin("plugin.serialization") version "2.3.10"
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.10"
    id("org.jetbrains.compose") version "1.10.1"
}

kotlin {
    compilerOptions { optIn.add("kotlin.uuid.ExperimentalUuidApi") }
    jvm()
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "KnowraKit"
            isStatic = true
        }
    }
    sourceSets {
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation("org.jetbrains.compose.material3:material3:1.9.0")
            implementation(compose.ui)
        }
        commonTest.dependencies { implementation(kotlin("test")) }
    }
}

// This runs in the Apple build only. The Android module remains unchanged.
val adaptAndroid by tasks.registering(Exec::class) {
    inputs.file("port.py")
    inputs.dir("../app/src/main/java/com/example")
    outputs.dir(layout.buildDirectory.dir("androidSource"))
    commandLine("python3", "port.py")
}

kotlin.sourceSets.commonMain {
    kotlin.srcDir(adaptAndroid)
    dependencies {
        implementation("org.jetbrains.compose.material:material-icons-extended:1.7.3")
        implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
        implementation("org.jetbrains.kotlinx:kotlinx-datetime:0.7.1")
        implementation("org.jetbrains.compose.components:components-resources:1.10.1")
    }
}

val androidFonts by tasks.registering(Sync::class) {
    from("../app/src/main/res/font") { into("font") }
    into(layout.buildDirectory.dir("androidFonts"))
}
compose.resources {
    packageOfResClass = "knowra.assets"
    customDirectory("commonMain", layout.dir(androidFonts.map { it.destinationDir }))
}
