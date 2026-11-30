plugins {
  id("handheld.kmp-library")
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.compose.multiplatform)
  alias(libs.plugins.kotlin.serialization)
}

kotlin {
  // Packages the Compose resources, the typeface, into the Android app.
  android { androidResources { enable = true } }
  sourceSets {
    commonMain.dependencies {
      api(project(":domain"))
      api(project(":data"))
      api(libs.compose.runtime)
      api(libs.compose.foundation)
      api(libs.compose.ui)
      api(libs.kotlinx.coroutines.core)
      api(libs.kotlinx.serialization.core)
      implementation(libs.compose.unstyled)
      implementation(libs.compose.components.resources)
      implementation(libs.navigation3.ui)
      implementation(libs.navigationevent.compose)
      implementation(libs.lifecycle.viewmodel.compose)
      implementation(libs.lifecycle.runtime.compose)
      implementation(libs.coil.compose)
      implementation(libs.coil.network.ktor3)
      implementation(libs.aboutlibraries.core)
      implementation(libs.qrcode.kotlin)
      implementation(libs.kermit)
    }
    // The desktop draws manuals with PDFBox; Android has its own PDF renderer.
    jvmMain.dependencies { implementation(libs.pdfbox) }
    commonTest.dependencies {
      implementation(libs.kotlin.test)
      implementation(libs.kotlinx.coroutines.test)
    }
    jvmTest.dependencies {
      implementation(libs.compose.ui.test)
      implementation(libs.ktor.client.mock)
      implementation(compose.desktop.currentOs)
    }
  }
}

// The design system's typeface.
compose.resources {
  packageOfResClass = "dev.sargunv.handheld.ui.design.resources"
  publicResClass = false
}

// Renders the design system's catalog to PNGs, in the directory the `catalogDir` property names.
tasks.register<JavaExec>("catalog") {
  description = "Renders the design system's components and sample screens to PNGs."
  val test = kotlin.jvm().compilations["test"]
  classpath = files(test.output.allOutputs, test.runtimeDependencyFiles)
  mainClass = "dev.sargunv.handheld.ui.design.catalog.CatalogKt"
  val dir = providers.gradleProperty("catalogDir")
  argumentProviders.add(CommandLineArgumentProvider { listOf(dir.get()) })
  jvmArgs("-Djava.awt.headless=true")
}

// Renders every screen of the app to PNGs, in the directory the `screensDir` property names. The
// `screensArgs` property passes it options, such as `--frame`.
tasks.register<JavaExec>("screens") {
  description = "Renders every screen of the app, in its main states, to PNGs."
  val test = kotlin.jvm().compilations["test"]
  classpath = files(test.output.allOutputs, test.runtimeDependencyFiles)
  mainClass = "dev.sargunv.handheld.ui.screens.ScreensKt"
  val dir = providers.gradleProperty("screensDir")
  val options = providers.gradleProperty("screensArgs").orElse("")
  argumentProviders.add(
    CommandLineArgumentProvider {
      listOf(dir.get()) + options.get().split(' ').filter { it.isNotEmpty() }
    },
  )
  jvmArgs("-Djava.awt.headless=true")
  systemProperty("handheld.licences", rootProject.file("licences/licenses").path)
}

// Renders the app's motion frame by frame, in the directory the `reelsDir` property names.
tasks.register<JavaExec>("reels") {
  description = "Renders the app's motion frame by frame to PNGs."
  val test = kotlin.jvm().compilations["test"]
  classpath = files(test.output.allOutputs, test.runtimeDependencyFiles)
  mainClass = "dev.sargunv.handheld.ui.screens.ReelsKt"
  val dir = providers.gradleProperty("reelsDir")
  val options = providers.gradleProperty("reelsArgs").orElse("")
  argumentProviders.add(
    CommandLineArgumentProvider {
      listOf(dir.get()) + options.get().split(' ').filter { it.isNotEmpty() }
    },
  )
  jvmArgs("-Djava.awt.headless=true")
  systemProperty("handheld.licences", rootProject.file("licences/licenses").path)
}
