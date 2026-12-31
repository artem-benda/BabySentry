import javax.xml.parsers.DocumentBuilderFactory
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

// Widgets, validation and notifications need synchronous access outside a composition.
val generateStrings by tasks.registering {
    val resources = layout.projectDirectory.dir("src/commonMain/composeResources")
    val output = layout.buildDirectory.dir("generated/locale/kotlin")
    inputs.files(fileTree(resources) { include("values*/strings.xml") })
    outputs.dir(output)
    doLast {
        val parser = DocumentBuilderFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }.newDocumentBuilder()
        val translations = listOf("en", "zh", "hi", "es", "ar", "ru").associateWith { language ->
            val dir = if (language == "en") "values" else "values-$language"
            val nodes = parser.parse(resources.file("$dir/strings.xml").asFile).getElementsByTagName("string")
            buildMap {
                repeat(nodes.length) { index ->
                    val node = nodes.item(index)
                    val key = node.attributes.getNamedItem("name").nodeValue
                    check(put(key, node.textContent) == null) { "Duplicate $dir/$key" }
                }
            }
        }
        val english = translations.getValue("en")
        val slot = Regex("""%([1-9])[$]s""")
        fun arguments(text: String) = slot.findAll(text).map { it.groupValues[1] }.sorted().toList()
        translations.forEach { (language, strings) ->
            check(strings.keys == english.keys) { "Inconsistent string keys in $language" }
        }
        val source = buildString {
            appendLine("package com.bendaai.babysentry")
            appendLine("object Strings {")
            english.forEach { (key, text) ->
                val args = arguments(text)
                val params = args.distinct().joinToString { "p$it: Any?" }
                val parts = key.split('_')
                val name = parts.first() + parts.drop(1).joinToString("") { it.replaceFirstChar(Char::uppercase) }
                val declaration = if (args.isEmpty()) "val $name: String get()" else "fun $name($params): String"
                appendLine("    $declaration = when (Languages.current) {")
                translations.forEach { (language, strings) ->
                    val translation = strings.getValue(key)
                    check(arguments(translation) == args) { "Wrong placeholders in $language/$key" }
                    val escaped = translation.replace("\"", "\\\"").replace("\n", "\\n")
                    val value = slot.replace(escaped) { "\${p" + it.groupValues[1] + "}" }
                    appendLine("        AppLanguage.${language.uppercase()} -> \"$value\"")
                }
                appendLine("    }")
            }
            appendLine("}")
        }
        output.get().file("com/bendaai/babysentry/Strings.kt").asFile.apply {
            parentFile.mkdirs()
            writeText(source)
        }
    }
}

kotlin {
    listOf(
        iosArm64(),
        iosSimulatorArm64()
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }
    jvm()
    android {
        namespace = "com.bendaai.babysentry.shared"
        compileSdk {
            version = release(libs.versions.android.compileSdk.get().toInt()) {
                minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
            }
        }
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions {
            jvmTarget = JvmTarget.JVM_11
        }
        androidResources {
            enable = true
        }
        withHostTest {
            isIncludeAndroidResources = true
        }
        withDeviceTestBuilder {
            sourceSetTreeName = "test"
        }.configure {
            instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        }
    }
    sourceSets {
        commonMain { kotlin.srcDir(generateStrings) }
        androidMain.dependencies {
            implementation(libs.compose.uiToolingPreview)
            implementation(libs.compose.uiTooling)
        }
        commonMain.dependencies {
            implementation("org.jetbrains.androidx.navigation3:navigation3-ui:1.2.0")
            implementation("org.jetbrains.kotlinx:kotlinx-datetime:0.8.0")
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json-io:1.8.1")
            implementation("org.jetbrains.kotlinx:kotlinx-io-core:0.6.0")
            implementation("androidx.sqlite:sqlite-bundled:2.7.1")
            implementation(libs.compose.runtime)
            implementation(libs.compose.animation)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.components.resources)
            implementation(libs.compose.uiToolingPreview)
            implementation(libs.androidx.lifecycle.viewmodelCompose)
            implementation(libs.androidx.lifecycle.runtimeCompose)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
        getByName("androidDeviceTest").dependencies {
            implementation(libs.androidx.testRunner)
        }
    }
}

dependencies {
    androidRuntimeClasspath(libs.compose.uiTooling)
}
