import java.io.File
import java.util.Calendar
import java.util.Properties
import java.util.TimeZone
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    // En AGP 9.x el soporte de Kotlin viene integrado; ya no se aplica org.jetbrains.kotlin.android
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.androidx.baselineprofile)
}

val keystorePropsFile: File? = rootProject.file("keystore.properties").takeIf { it.isFile }
val keystoreProps = Properties().apply {
    keystorePropsFile?.inputStream()?.use { load(it) }
}
val rawKeystorePath: String? = keystoreProps.getProperty("storeFile")?.trim()?.takeIf { it.isNotEmpty() }
val releaseKeystoreFile: File? = rawKeystorePath?.let { path ->
    val f = File(path)
    if (f.isAbsolute) f else (keystorePropsFile?.parentFile ?: rootProject.projectDir).resolve(f)
}?.takeIf { it.isFile }
val releaseStorePassword: String? = keystoreProps.getProperty("storePassword")?.takeIf { it.isNotEmpty() }
val releaseKeyAlias: String? = keystoreProps.getProperty("keyAlias")?.takeIf { it.isNotEmpty() }
val releaseKeyPassword: String? = keystoreProps.getProperty("keyPassword")?.takeIf { it.isNotEmpty() }
val overrideVersionCode: Int? =
    (project.findProperty("ANDROID_VERSION_CODE")?.toString()?.trim()
        ?: System.getenv("ANDROID_VERSION_CODE")?.trim())
        ?.takeIf { it.isNotEmpty() }
        ?.toInt()
val overrideVersionName: String? =
    (project.findProperty("ANDROID_VERSION_NAME")?.toString()?.trim()
        ?: System.getenv("ANDROID_VERSION_NAME")?.trim())
        ?.takeIf { it.isNotEmpty() }

android {
    namespace = "ar.carpincho.launcher"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "ar.carpincho.launcher"
        minSdk = 33
        targetSdk = 37
        // Mantenemos defaults deterministas para no invalidar la caché de Gradle en builds debug
        versionCode = overrideVersionCode ?: 1
        versionName = overrideVersionName ?: "dev"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }

    signingConfigs {
        if (releaseKeystoreFile != null &&
            !releaseStorePassword.isNullOrEmpty() &&
            !releaseKeyAlias.isNullOrEmpty() &&
            !releaseKeyPassword.isNullOrEmpty()
        ) {
            create("release") {
                storeFile = releaseKeystoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfigs.findByName("release")?.let { signingConfig = it }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
    }
}

androidComponents {
    beforeVariants(selector().all()) { variantBuilder ->
        variantBuilder.hostTests[com.android.build.api.variant.HostTestBuilder.UNIT_TEST_TYPE]?.enable = true
    }
    onVariants(selector().withBuildType("release")) { variant ->
        val buildUtcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        val computedVersionCode =
            (buildUtcCal.get(Calendar.YEAR) - 2020) * 1000000 +
                buildUtcCal.get(Calendar.DAY_OF_YEAR) * 1440 +
                buildUtcCal.get(Calendar.HOUR_OF_DAY) * 60 +
                buildUtcCal.get(Calendar.MINUTE)
        val computedVersionName =
            String.format(
                "%02d.%02d.%02d-%02d%02d",
                buildUtcCal.get(Calendar.YEAR) % 100,
                buildUtcCal.get(Calendar.MONTH) + 1,
                buildUtcCal.get(Calendar.DAY_OF_MONTH),
                buildUtcCal.get(Calendar.HOUR_OF_DAY),
                buildUtcCal.get(Calendar.MINUTE),
            )
        variant.outputs.forEach { output ->
            if (overrideVersionCode == null) output.versionCode.set(computedVersionCode)
            if (overrideVersionName == null) output.versionName.set(computedVersionName)
        }
    }
}

// Evita compilar release sin firma válida configurada en keystore.properties
private class VerifyReleaseSigningAction(
    private val hasSigning: Boolean,
    private val taskName: String
) : org.gradle.api.Action<org.gradle.api.Task> {
    override fun execute(task: org.gradle.api.Task) {
        if (!hasSigning) {
            throw GradleException("Ojo al piojo: configurá keystore.properties con una firma release válida antes de ejecutar $taskName.")
        }
    }
}

val hasReleaseSigningConfig = android.signingConfigs.findByName("release") != null
tasks.configureEach {
    if (name == "assembleRelease" || name == "bundleRelease") {
        doFirst(VerifyReleaseSigningAction(hasReleaseSigningConfig, name))
    }
}

dependencies {
    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)

    implementation(libs.androidx.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.biometric.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.window)

    // Carga de imágenes (Wallhaven + miniaturas)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.kotlinx.collections.immutable)
    implementation(libs.androidx.profileinstaller)
    baselineProfile(project(":benchmark"))

    testImplementation(libs.junit)
    testImplementation(libs.org.json)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(composeBom)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
