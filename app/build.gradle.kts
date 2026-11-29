plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "app.shamelaepub"
    compileSdk = 37

    defaultConfig {
        applicationId = "app.shamelaepub"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Sideloaded: sign release builds with the debug key unless a real one is configured.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

// Copy the web app's conversion core (unchanged) into the app's assets, so a fix
// made in new-shamela-epub reaches the app on the next build. The copied files are
// committed, so the app still builds when the web app isn't checked out next to it.
val webDir = rootProject.file(providers.gradleProperty("shamelaWebDir").getOrElse("../new-shamela-epub/public"))
val syncWebCore by tasks.registering(Sync::class) {
    description = "Copies the shamela-epub JS core into assets/web/js"
    from(webDir.resolve("js")) {
        include("core/**", "vendor/fflate.js", "cover.js", "cache.js")
    }
    into(layout.projectDirectory.dir("src/main/assets/web/js"))
}
if (webDir.resolve("js/core").isDirectory) {
    tasks.named("preBuild") { dependsOn(syncWebCore) }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.datastore.preferences)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.okhttp)
    implementation(libs.jsoup)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
}
