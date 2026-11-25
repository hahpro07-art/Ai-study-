pluginManagement {
resolutionStrategy {
  eachPlugin {
    if (requested.id.id == "com.google.devtools.ksp") {
      useModule("com.google.devtools.ksp:symbol-processing-gradle-plugin:${requested.version}")
    }
  }
}
  repositories {
    google {
      content {
        includeGroupByRegex("com\\.android.*")
        includeGroupByRegex("com\\.google.*")
        includeGroupByRegex("androidx.*")
      }
    }
    mavenCentral()
    gradlePluginPortal()
  }
}

plugins { id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0" }

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    google()
    mavenCentral()
    ivy {
      url = uri("https://github.com/k2-fsa/sherpa-onnx/releases/download")
      patternLayout {
        artifact("v[revision]/[artifact]-[revision].[ext]")
      }
      metadataSources {
        artifact()
      }
      content {
        includeGroup("com.k2fsa.sherpa.onnx")
      }
    }
  }
}

rootProject.name = "AI Study Companion"

include(":app")
