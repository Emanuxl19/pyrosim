plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "pyrosim"

include("pyrosim-core", "pyrosim-cpu", "pyrosim-gpu", "pyrosim-vulkan", "pyrosim-geo", "pyrosim-export", "pyrosim-app", "pyrosim-benchmark")
