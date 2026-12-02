import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    id("com.google.gms.google-services")
}

val releaseSigning = Properties().apply {
    val credentials = rootProject.file("keystore.properties")
    if (credentials.isFile) credentials.inputStream().use(::load)
}

android {
    namespace = "pe.net.ws.kpiweb"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "pe.net.ws.kpiweb"
        minSdk = 24
        targetSdk = 37
        versionCode = 19
        versionName = "1.0-20261202.12"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    if (releaseSigning.containsKey("storeFile")) {
        signingConfigs.create("sigdRelease") {
            storeFile = file(releaseSigning.getProperty("storeFile"))
            storePassword = releaseSigning.getProperty("storePassword")
            keyAlias = releaseSigning.getProperty("keyAlias")
            keyPassword = releaseSigning.getProperty("keyPassword")
        }
    }
    buildTypes {
        release {
            if (signingConfigs.findByName("sigdRelease") != null)
                signingConfig = signingConfigs.getByName("sigdRelease")
            else if (gradle.startParameter.taskNames.any { it.contains("Release", ignoreCase = true) })
                throw GradleException("Falta keystore.properties para firmar SIGD release")
            // R8 broke Firebase's Kotlin dependency on a clean Android device.
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(platform("com.google.firebase:firebase-bom:35.2.0"))
    implementation("com.google.firebase:firebase-messaging")
    implementation(libs.androidx.core)
    implementation(libs.androidx.fragment)
    implementation(libs.activity.ktx)
    implementation(libs.appcompat)
    implementation(libs.constraintlayout)
    implementation(libs.coordinatorlayout)
    implementation(libs.recyclerview)
    implementation(libs.drawerlayout)
    implementation(libs.material)
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.gson)
    implementation(libs.gson)
    implementation(libs.okhttp.logging)
    implementation(libs.biometric)
    implementation(libs.onnxruntime)
    testImplementation(libs.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
}
