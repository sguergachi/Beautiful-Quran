import java.security.MessageDigest

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(21)
    // Android consumes this target too: the code is plain Kotlin, so an
    // Android-flavoured target would add a plugin and change nothing.
    jvm()
    js {
        browser()
        nodejs()
        useEsModules()
        binaries.library()
        generateTypeScriptDefinitions()
        compilerOptions {
            sourceMap.set(false)
        }
    }

    sourceSets {
        commonMain.dependencies {
            // HighlightTrace writes the log export's replay block.
            implementation(libs.kotlinx.serialization.json)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

// Kotlin/JS's IR library linker still appends `//# sourceMappingURL=...` to
// emitted .mjs files (including kotlin-kotlin-stdlib.mjs) referencing compiler
// sources that aren't shipped. Strip them so Vitest/Vite stay warning-free.
tasks.named("jsBrowserProductionLibraryDistribution") {
    doLast {
        val dir = layout.buildDirectory.dir("dist/js/productionLibrary").get().asFile
        dir.listFiles()?.forEach { file ->
            when {
                file.name.endsWith(".mjs.map") -> file.delete()
                file.name.endsWith(".mjs") -> {
                    val cleaned = file.readText().replace(Regex("(?m)^//# sourceMappingURL=.*\\R?"), "")
                    file.writeText(cleaned)
                }
            }
        }
    }
}

// What the web's library was built from, for web/scripts/check-shared.mjs: a
// library older than its Kotlin runs the old logic and passes the old tests.
// A task of its own: an edit that compiles to the same JavaScript (a comment)
// leaves the distribution up to date, and still has to be stamped.
val stampWebSources by tasks.registering {
    val sources = files(fileTree("src/commonMain"), fileTree("src/jsMain"))
    val root = projectDir
    val stamp = layout.buildDirectory.file("dist/js/sources.sha256")
    inputs.files(sources).withPathSensitivity(PathSensitivity.RELATIVE)
    outputs.file(stamp)
    dependsOn("jsBrowserProductionLibraryDistribution")
    doLast {
        val digest = MessageDigest.getInstance("SHA-256")
        sources.files.associateBy { it.relativeTo(root).invariantSeparatorsPath }.toSortedMap().forEach { (path, file) ->
            digest.update("$path\n".toByteArray())
            digest.update(file.readBytes())
        }
        stamp.get().asFile.writeText(digest.digest().joinToString("") { "%02x".format(it) })
    }
}
tasks.named("jsBrowserProductionLibraryDistribution") { finalizedBy(stampWebSources) }
