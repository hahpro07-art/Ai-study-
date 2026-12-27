plugins { kotlin("multiplatform") version "2.4.21" }

// Read the Android implementations without changing the Android project or its Gradle configuration.
val domain = file("../../app/src/main/java/com/example/domain")
val generated = layout.buildDirectory.dir("sharedSources")
val prepareShared by tasks.registering {
    inputs.files(listOf("pdf/ShapeRecognitionEngine.kt", "pdf/PdfAnnotationModels.kt", "study/Sm2Scheduler.kt").map { domain.resolve(it) })
    outputs.dir(generated)
    doLast {
        val out = generated.get().asFile.apply { mkdirs() }
        domain.resolve("pdf/ShapeRecognitionEngine.kt").copyTo(out.resolve("ShapeRecognitionEngine.kt"), overwrite = true)
        val model = domain.resolve("pdf/PdfAnnotationModels.kt").readText()
        val point = model.substring(model.indexOf("data class NormalizedStrokePoint(")).substringBefore("\n}")
        out.resolve("Point.kt").writeText("package com.example.domain.pdf\n\n$point\n}\n")
        // Clock comes from the Swift caller. JVM System is unavailable in Kotlin/Native.
        val sm2 = domain.resolve("study/Sm2Scheduler.kt").readText()
        out.resolve("Sm2Scheduler.kt").writeText(sm2.replace(" = System.currentTimeMillis()", ""))
    }
}

kotlin {
    iosArm64 {
        binaries.framework {
            baseName = "KnowraCore"
            isStatic = true
        }
    }
    sourceSets.commonMain { kotlin.srcDir(prepareShared) }
}
