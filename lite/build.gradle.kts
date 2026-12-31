import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties
import java.io.File

// Aerial Lite: Home for Android 4.0-4.4 TVs, which the Compose app cannot run on (Compose needs
// Android 5.0). Plain Views, no AndroidX, so the APK stays small and Dalvik has little to load.
// Performance comes before looks here: see docs/LITE.md.
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

check(!project.hasProperty("haloLegacyBridge")) { "Legacy bridge builds are no longer supported." }

android {
    namespace = "app.orchard.tv.lite"
    compileSdk = 36

    defaultConfig {
        // Its own package: the 4.x TVs never get the full app, and the two update separately.
        applicationId = "app.halotv.launcher.lite"
        if (project.hasProperty("nohome")) {
            applicationIdSuffix = ".nohome"
            versionNameSuffix = "-nohome"
        }
        // Android 4.0.
        minSdk = 14
        // Pre-Lollipop devices use the path reader, not the platform drawable inflater.
        vectorDrawables.useSupportLibrary = true
        targetSdk = 34
        versionCode = 329
        versionName = "6.0"
        buildConfigField("String", "HALO_CERT", "\"ed28a19770dac5f926e7adf27224f05dd07d1a6dd54af89fc663bbcf102c41dd\"")
        buildConfigField("String", "HALO_EDITION", "\"lite\"")
        manifestPlaceholders["haloUpdateVariant"] = "lite"

    }

    // Signed with Halo TV’s selected distribution key (see app/build.gradle.kts and docs/HANDOFF.md).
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

    sourceSets.getByName("main").java.srcDir(rootProject.file("third_party/adblib-codec/java"))
    sourceSets.getByName("main").assets.srcDir(rootProject.file("third_party/adblib-codec/assets"))
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("aerial")
        }
    }

    buildFeatures { buildConfig = true }
    testOptions { unitTests.isIncludeAndroidResources = true }

    // Generated shared resources live outside the hand-authored assets.
    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("generated/lite-assets"))

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint {
        // Old firmwares are the whole point; NewApi still guards every call above Android 4.0.
        disable += setOf("OldTargetApi", "ExpiredTargetSdkVersion")
    }
    packaging {
        resources.excludes += setOf("/META-INF/**", "kotlin/**", "DebugProbesKt.bin", "kotlin-tooling-metadata.json")
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

// Shared with the full app and copied at build time: the Inter font and city list (assets),
// the glyphs' path data, the hand-made
// tile recipes and the city lookup (sources, moved into Lite's package).
val copyLiteAssets by tasks.registering(Sync::class) {
    from(rootProject.file("app/src/main/res/font/inter.ttf"))
    from(rootProject.file("app/src/main/assets/voice")) { into("voice") }
    from(rootProject.file("app/src/main/assets/cities-cn.tsv"))
    from(rootProject.file("app/src/main/assets/flip-clock-digits.png"))
    from(rootProject.file("app/src/main/assets/support")) { into("support") }
    // Per-model corrections, read by DeviceProfile (MitvPanel and Brightness ask it).
    from(rootProject.file("app/src/main/assets/devices.json"))
    // The phone page, the full app's own.
    from(rootProject.file("app/src/main/assets/licenses/Phosphor-MIT.txt")) { into("licenses") }
    from(rootProject.file("app/src/main/assets/licenses/Apache-2.0.txt")) { into("licenses") }
    from(rootProject.file("app/src/main/assets/licenses/NanoHTTPD.txt")) { into("licenses") }
    from(rootProject.file("app/src/main/assets/web")) { into("web") }
    into(layout.buildDirectory.dir("generated/lite-assets"))
}
val sharedSources = layout.buildDirectory.dir("generated/shared")
val copySources by tasks.registering(Sync::class) {
    from(rootProject.file("app/src/main/java/app/orchard/tv/ui/theme/ChineseText.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/ui/theme/HanCanvas.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/settings/ControlLayout.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/settings/ControlSymbols.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/settings/ControlEditor.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/settings/PortDialogs.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/settings/TilePrompt.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/settings/TvMotion.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/wallpaper")) { include("Family*.kt") }
    from(rootProject.file("app/src/main/java/app/orchard/tv/settings/DockSize.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/settings/FirstInstallDefaults.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/settings/ParentPin.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/settings/FamilyClocks.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/wallpaper/PhoneAccess.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/wallpaper/DailyImage.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/update/UpdateWindow.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/update/LegacyInstallerFile.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/update/ReleaseIdentity.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/feedback/GithubFeedback.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/feedback/SupportView.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/feedback/WeChatAppreciation.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/announcements/AnnouncementPolicy.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/announcements/AnnouncementFeed.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/announcements/Announcements.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/announcements/HolidayGreetings.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/announcements/HolidayPlayer.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/guard/KidsDelivery.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/settings/QuizRenewals.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/settings/UiSounds.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/ui/home/QuizRenewalPicker.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/ui/home/QuizVoice.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/ui/home/QuizSpeechPcm.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/ui/home/VoicePacks.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/ui/home/QuizBank.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/ui/home/KidsScene.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/ui/home/QuizOptions.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/ui/home/QuizTopics.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/ui/home/QuizPractice.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/ui/home/QuizLanguages.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/ui/home/ParentQuizStore.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/ui/home/LegacyFlipClockDigits.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/ui/home/FlipClockDigitFit.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/ui/home/FlipClockDigitLayout.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/ui/home/DockFocusWave.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/wallpaper/PhoneOnlineLibrary.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/wallpaper/OnlineWallpaperRequests.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/ui/components/HaloSettingsMaterial.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/ui/components/GlassEdge.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/ui/components/TaskPanel.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/BackgroundCleaner.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/ui/components/TvSheet.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/ui/components/GreetingEditor.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/ui/theme/Glyph.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/apps/TileRecipes.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/apps/LauncherActivity.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/apps/WideIconPlate.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/weather/Cities.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/weather/ForecastRequest.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/weather/WeatherCache.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/weather/WeatherDisplay.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/DeviceCapacityDisplay.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/apps/LayoutStore.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/apps/IconCache.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/BoundedTransfer.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/settings/RestAudio.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/apps/AppNames.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/apps/CustomIcons.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/DiskCacheBudget.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/ResourceBudget.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/ScreensaverTiming.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/apps/TileBitmap.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/wallpaper/ScreensaverVideos.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/wallpaper/LocalSaverSelection.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/wallpaper/OnlineSaverIntervals.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/wallpaper/PhoneSaverSettings.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/wallpaper/BoxBlur.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/wallpaper/ControlCenterFrost.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/wallpaper/ImageSampling.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/wallpaper/AtomicFileWrite.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/wallpaper/DesktopAvatar.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/wallpaper/WallpaperBitmapSize.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/wallpaper/PhoneDestination.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/settings/FamilyDesktop.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/wallpaper/DesktopText.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/wallpaper/SaverAudio.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/wallpaper/DesktopEdits.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/MitvPanel.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/NetworkSpeedSampler.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/GuardPanel.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/GuardSetupHelp.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/HomeSelection.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/LocalPermissionLink.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/WirelessLink.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/WirelessProtocol.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/LocalAdbEndpoints.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/RemoteAppKeys.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/TvInputSafety.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/TvUtilities.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/LauncherTools.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/guard/GamepadDevices.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/BootOpen.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/apps/TileSampling.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/Landscapes.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/LandscapeCanvas.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/MagicAppView.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/VinylScene.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/SceneCards.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/SceneFrost.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/StoryView.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/DuoScene.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/BlockScene.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/MagicFlow.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/ui/home/MagicWeatherLayer.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/FocusOptics.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/MagicGlow.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/LocalGuardRegistration.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/LocalPermissionActivity.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/LocalSetupPage.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/DeviceProfile.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/DirectionalKeyFilter.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/TclPanelRoute.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/XgimiPanel.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/TileNameHint.kt"))
    from(rootProject.file("app/src/main/java/app/orchard/tv/system/OutputDevice.kt"))
    into(sharedSources.map { it.dir("app/orchard/tv/lite") })
    // Into Lite's package; Compose's state and AndroidX's prefs.edit {} come from Lite's Shims.kt.
    filter { line ->
        when {
            line == "import androidx.annotation.RequiresApi" -> "import android.annotation.TargetApi as RequiresApi"
            line.startsWith("import androidx.compose.runtime.") || line == "import androidx.core.content.edit" -> ""
            line.startsWith("import app.orchard.tv.") || line == "import androidx.core.graphics.PathParser" -> ""
            else -> line.replace(Regex("^package app\\.orchard\\.tv(\\.[a-z.]+)?$"), "package app.orchard.tv.lite")
                .replace("app.orchard.tv.ui.theme.Glyph", "app.orchard.tv.lite.Glyph")
                .replace("PathParser.createPathFromPathData(data(res, id))", "SvgPath.parse(data(res, id))")
                .replace("TileArtFactory.W", "TileFactory.W")
                .replace("URL(address).openConnection() as HttpURLConnection", "Net.open(address)")
                .replace("c.contentLengthLong", "c.contentLength.toLong()")
                .replace("app.orchard.tv.system.CompatibleHttp.open(address)", "Net.open(address)")
                .replace("app.orchard.tv.system.CompatibleHttp.open(url)", "Net.open(url)")
                .replace("app.orchard.tv.system.CompatibleHttp.init(context)", "Net.init(context)")
        }
    }
}
android.sourceSets["main"].java.srcDir(sharedSources)
// The full app's wording in all five languages, so menus and Control Center say the same thing.
val sharedRes = layout.buildDirectory.dir("generated/sharedRes")
val copyStrings by tasks.registering(Sync::class) {
    from(rootProject.file("app/src/main/res")) {
        include("values*/voice.xml", "values*/landscapes.xml", "values*/desktop_media.xml", "values*/controls_50.xml", "values*/strings.xml", "values*/quiz_options.xml", "values*/kids_scene.xml", "values*/halo_update_media.xml",
            "values*/halo_announcements.xml", "values*/halo_support.xml", "values*/settings_profile.xml",
            "values*/guard_settings.xml", "values*/local_permissions.xml", "values*/kids_delivery.xml")
        rename("strings.xml", "app_strings.xml")
    }
    into(sharedRes)
    // Lite has its own name and local video screensavers, but no video wallpaper playlist.
    val excludedNames = listOf("app_name\"", "aerial_library", "video_play_order", "video_order_")
    inputs.property("excludedStringNames", excludedNames)
    filter { line ->
        if (excludedNames.any { line.contains("name=\"$it") }) "" else line
    }
}
val sharedMedia = layout.buildDirectory.dir("generated/sharedMedia")
val copySharedMedia by tasks.registering(Sync::class) {
    from(rootProject.file("app/src/main/res")) {
        include("raw/ui_*.wav", "raw/ui_*.ogg",
            "mipmap-xhdpi/halo_phone.png", "values-xhdpi/launcher_alias.xml",
            "mipmap-mdpi/ic_launcher.png", "mipmap-hdpi/ic_launcher.png",
            "mipmap-xxhdpi/ic_launcher.png", "mipmap-xxxhdpi/ic_launcher.png",
            "drawable-nodpi/donate_alipay.png",
            "drawable-nodpi/halo_guard_guide_qr.png", "drawable/ph_*.xml")
        exclude("drawable/ph_play.xml", "drawable/ph_pause.xml", "drawable/ph_skip_*.xml",
            "drawable/ph_desktop.xml",
            "drawable/ph_hard_drive.xml", "drawable/ph_speaker_hifi.xml")
    }
    from(rootProject.file("app/src/main/res/drawable-nodpi/donate_wechat.jpg")) { into("raw") }
    into(sharedMedia)
}
android.sourceSets["main"].res.srcDirs(sharedRes, sharedMedia)
tasks.named("preBuild") { dependsOn(copyLiteAssets, copySources, copyStrings, copySharedMedia) }

dependencies {
    // The phone page's server and its QR code. ZXing 3.3.0, the last before it used
    // StandardCharsets, which Android only has from 4.4.
    implementation("org.nanohttpd:nanohttpd:2.3.1")
    implementation("com.google.zxing:core:3.3.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.17")
}

// `./gradlew :lite:assembleRelease -Pnohome`: a build for trying Lite on a TV that runs the full
// app, as a plain app from Aerial's grid. Without the HOME declaration it leaves the TV's choice
// of Home alone (a new Home candidate can reset it).
if (project.hasProperty("nohome")) {
    val noHomeManifest = layout.buildDirectory.file("generated/nohome/AndroidManifest.xml")
    val stripHome by tasks.registering {
        val src = file("src/main/AndroidManifest.xml")
        inputs.file(src)
        outputs.file(noHomeManifest)
        doLast {
            val text = src.readLines().filterNot { line ->
                listOf("HOME", "COMMON_HOME", "DEFAULT").any {
                    line.trim() == """<category android:name="android.intent.category.$it" />"""
                }
            }.joinToString("\n")
            check(!text.contains("category.HOME") && !text.contains("category.COMMON_HOME"))
            check(text.contains("category.LAUNCHER"))
            noHomeManifest.get().asFile.apply { parentFile.mkdirs() }.writeText(text)
        }
    }
    android.sourceSets["main"].manifest.srcFile(noHomeManifest)
    tasks.named("preBuild") { dependsOn(stripHome) }
}

// Android normally skips values-zh for the Hant script, then falls back to English.
// Keep a single Chinese source until independently translated Hant resources are available.
val chineseFallbackRes = layout.buildDirectory.dir("generated/chineseFallback")
val copyChineseFallback by tasks.registering(Sync::class) {
    from("src/main/res/values-zh")
    from(sharedRes.map { it.dir("values-zh") })
    dependsOn(copyStrings)
    into(chineseFallbackRes.map { it.dir("values-b+zh+Hant") })
}
val copyChineseBrand by tasks.registering(Sync::class) {
    from("src/independent/res")
    from(rootProject.file("app/src/independent/res")) {
        include("drawable-*/banner.png", "drawable-nodpi/halo_tv_icon.png")
    }
    from("src/independent/res/values-zh") { into("values-b+zh+Hant") }
    into(layout.buildDirectory.dir("generated/chineseBrand"))
}
android.sourceSets["main"].res.srcDir(chineseFallbackRes)
for (type in listOf("debug", "release")) {
    android.sourceSets[type].res.srcDir(layout.buildDirectory.dir("generated/chineseBrand"))
}
tasks.named("preBuild") { dependsOn(copyChineseFallback, copyChineseBrand) }

// CI can exercise R8 and resources without a distribution key. Never silently sign a release with debug.
val verifyReleaseKey by tasks.registering {
    val signingFile = rootProject.file("local/independent-signing.properties")
    val unsignedCheck = providers.gradleProperty("unsignedCheck").orNull == "true"
    doLast {
        check(signingFile.isFile || unsignedCheck) {
            "Release signing missing. Configure local/independent-signing.properties or use -PunsignedCheck=true for unsigned verification only."
        }
    }
}
tasks.matching { it.name.matches(Regex("(package|bundle).*Release")) }.configureEach {
    dependsOn(verifyReleaseKey)
}
