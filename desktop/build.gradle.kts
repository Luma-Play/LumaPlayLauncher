plugins {
    kotlin("jvm") version "2.4.21"
    id("org.jetbrains.compose") version "1.10.2"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21"
}

group = "com.lumaplay.desktop"
version = "1.0.0"

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(libs.gson)
    testImplementation(libs.junit)
}

compose.desktop {
    application {
        mainClass = "com.lumaplay.desktop.MainKt"

        nativeDistributions {
            targetFormats(org.jetbrains.compose.desktop.application.dsl.TargetFormat.Msi)
            packageName = "LumaPlay"
            packageVersion = project.version.toString()
            description = "Unofficial modified version of LumaPlay"
            vendor = "Luma-Play"
        }
    }
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
}
