import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "2.1.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.21"
    id("org.jetbrains.compose") version "1.8.2"
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
}

compose.desktop {
    application {
        mainClass = "net.amplextro.andromaius.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            packageName = "andromaius"
            packageVersion = "0.9.0"
        }
    }
}
