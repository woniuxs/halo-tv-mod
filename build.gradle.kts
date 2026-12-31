plugins {
    id("com.android.application") version "8.12.0" apply false
    id("org.jetbrains.kotlin.android") version "2.2.10" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10" apply false
}

// All three host suites exercise the same real phone-server port and its fallback.
// Serialize only Test tasks within this build. Compilation and APK tasks can still overlap.
abstract class PhoneServerTestSlot : org.gradle.api.services.BuildService<org.gradle.api.services.BuildServiceParameters.None>

val phoneServerTestSlot = gradle.sharedServices.registerIfAbsent("haloPhoneServerTests", PhoneServerTestSlot::class.java) {
    maxParallelUsages.set(1)
}
subprojects {
    tasks.withType<Test>().configureEach { usesService(phoneServerTestSlot) }
}
