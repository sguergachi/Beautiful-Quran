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
