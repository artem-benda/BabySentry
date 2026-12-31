import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

dependencies {
    implementation(project(":shared"))

    implementation(libs.compose.ui)
    implementation(libs.kotlinx.coroutinesSwing)

    implementation(libs.compose.uiToolingPreview)
}

compose.desktop {
    application {
        mainClass = "com.bendaai.babysentry.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "com.bendaai.babysentry"
            packageVersion = "1.0.0"
            fileAssociation(
                mimeType = "application/vnd.bendaai.babysentry+json",
                extension = "babysentry", description = "BabySentry backup"
            )
            linux { iconFile.set(project.file("src/main/resources/babysentry.png")) }
            windows { iconFile.set(project.file("src/main/resources/babysentry.ico")) }
            macOS { iconFile.set(project.file("src/main/resources/babysentry.icns")) }
        }
    }
}
