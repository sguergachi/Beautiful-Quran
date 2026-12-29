plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

kotlin {
    jvmToolchain(21)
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
