// Fix environment conflicts for build compatibility
try {
  val peClass = Class.forName("java.lang.ProcessEnvironment")
  for (field in peClass.declaredFields) {
    field.isAccessible = true
    val value = field.get(null)
    if (value is MutableMap<*, *>) {
      value.remove("ANDROID_PREFS_ROOT")
      value.remove("android_prefs_root")
      value.remove("ANDROID_PREFS_ROOT".lowercase())
      value.remove("ANDROID_PREFS_ROOT".uppercase())
    }
  }
} catch (e: Throwable) {
  // ignore
}

val currentGradleHome = System.getenv("GRADLE_USER_HOME")
if (currentGradleHome != null && (currentGradleHome.startsWith("D:") || !java.io.File(currentGradleHome).exists())) {
  val userHome = System.getProperty("user.home")
  if (userHome != null) {
    System.setProperty("gradle.user.home", java.io.File(userHome, ".gradle").absolutePath)
  }
}

pluginManagement {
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
  }
}

rootProject.name = "Apex3D"

include(":app")
