import java.util.Properties
import java.io.File

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.halotv.pairing"
    compileSdk = 36
    defaultConfig {
        applicationId = "app.halotv.pairing"
        minSdk = 30
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }
    val signingProps = rootProject.file("local/independent-signing.properties")
    signingConfigs {
        if (signingProps.exists()) {
            val p = Properties().apply { signingProps.inputStream().use { load(it) } }
            create("aerial") {
                enableV1Signing = true
                enableV2Signing = true
                storeFile = p.getProperty("storeFile").let { if (File(it).isAbsolute) File(it) else rootProject.file("local/" + it) }
                storePassword = p.getProperty("storePassword")
                keyAlias = p.getProperty("keyAlias")
                keyPassword = p.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("aerial")
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    sourceSets.getByName("main").java.srcDir("third_party/libadb-3.1.1/java")
    packaging { jniLibs.useLegacyPackaging = true; resources.excludes += setOf("org/bouncycastle/pqc/crypto/picnic/**","META-INF/versions/**","META-INF/*.SF","META-INF/*.RSA","META-INF/*.DSA") }
}
kotlin { jvmToolchain(17) }
val protocol by tasks.registering(Sync::class) {
    from(rootProject.file("app/src/main/java/app/orchard/tv/system")) {
        include("WirelessProtocol.kt", "LocalGuardRegistration.kt")
    }
    into(layout.buildDirectory.dir("generated/protocol"))
}
android.sourceSets.getByName("main").java.srcDir(layout.buildDirectory.dir("generated/protocol"))
tasks.named("preBuild") { dependsOn(protocol) }
dependencies {
    implementation(fileTree("libs") { include("*.aar", "*.jar") })
    implementation("androidx.annotation:annotation:1.2.0")
    implementation("androidx.core:core:1.16.0")
}
