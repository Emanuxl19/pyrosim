plugins {
    id("pyrosim.java-conventions")
    application
}

dependencies {
    implementation(project(":pyrosim-cpu"))
    implementation(project(":pyrosim-gpu"))
    implementation(project(":pyrosim-export"))
}

// o motor de GPU chama o OpenCL por java.lang.foreign
val tornadoJvmArgs = listOf("--enable-native-access=ALL-UNNAMED", "-Dtornado.enabled.backends=opencl")

application {
    mainClass = "io.github.emanuxl19.pyrosim.app.FireDemo"
    applicationDefaultJvmArgs = tornadoJvmArgs
}

tasks.test {
    jvmArgs(tornadoJvmArgs + "-Dtornado.recover.bailout=False")
}
