import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.gradle.maven.MavenModule
import org.gradle.maven.MavenPomArtifact
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedArtifactResult

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.detekt)
}

detekt {
    buildUponDefaultConfig = true
    allRules = false
    config.setFrom(rootProject.file("config/detekt/detekt.yml"))
}

ktlint {
    filter {
        include("**/src/**/*.kt")
        exclude("**/src/test/**")
        exclude("**/src/androidTest/**")
    }
}

android {
    namespace = "com.truesight.truesight"
    compileSdk = 36
    buildToolsVersion = "35.0.0" // Keep aligned with config/release/reproducibility.json.

    defaultConfig {
        applicationId = "org.sarkhel.truesight"
        minSdk = 23
        targetSdk = 36
        versionCode = 2
        versionName = "0.1.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val releaseStore = providers.environmentVariable("TRUESIGHT_KEYSTORE").orNull
    if (releaseStore != null) {
        signingConfigs.create("distribution") {
            storeFile = rootProject.file(releaseStore)
            storePassword = providers.environmentVariable("TRUESIGHT_STORE_PASSWORD").get()
            keyAlias = providers.environmentVariable("TRUESIGHT_KEY_ALIAS").get()
            keyPassword = providers.environmentVariable("TRUESIGHT_KEY_PASSWORD").get()
        }
    }

    buildTypes {
        release {
            if (releaseStore != null) signingConfig = signingConfigs.getByName("distribution")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_11)
    }
}

dependencies {

    implementation(project(":shared"))
    implementation(libs.okhttp)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.material3)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

// Build-time inventory only; no runtime licensing SDK or network access is added.
tasks.register("writeRuntimeDependencyInventory") {
    val destination = layout.buildDirectory.file("reports/runtime-dependencies.txt")
    outputs.file(destination)
    outputs.dir(layout.buildDirectory.dir("reports/dependency-poms"))
    inputs.files(rootProject.file("gradle/libs.versions.toml"), project.file("build.gradle.kts"), rootProject.file("shared/build.gradle.kts"))
    doLast {
        val coordinates = configurations.getByName("releaseRuntimeClasspath")
            .incoming.resolutionResult.allComponents.mapNotNull { it.moduleVersion }
            .filter { it.group != rootProject.name }
            .map { "${it.group}:${it.name}:${it.version}" }
            .sorted()
        val components = configurations.getByName("releaseRuntimeClasspath")
            .incoming.resolutionResult.allComponents.map { it.id }.filterIsInstance<ModuleComponentIdentifier>()
        val poms = dependencies.createArtifactResolutionQuery().forComponents(components)
            .withArtifacts(MavenModule::class.java, MavenPomArtifact::class.java).execute()
        val pomDirectory = layout.buildDirectory.dir("reports/dependency-poms").get().asFile
        pomDirectory.mkdirs()
        poms.resolvedComponents.forEach { component ->
            component.getArtifacts(MavenPomArtifact::class.java).filterIsInstance<ResolvedArtifactResult>().forEach {
                it.file.copyTo(pomDirectory.resolve(component.id.displayName.replace(':', '_') + ".pom"), overwrite = true)
            }
        }
        destination.get().asFile.apply {
            parentFile.mkdirs()
            writeText(coordinates.joinToString("\n", postfix = "\n"))
        }
    }
}
