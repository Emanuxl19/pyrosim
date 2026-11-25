plugins {
    id("pyrosim.java-conventions")
}

val tornadoVersion = "8.1.0-jdk22plus"

dependencies {
    api(project(":pyrosim-core"))
    testImplementation(testFixtures(project(":pyrosim-core")))
    testImplementation(project(":pyrosim-cpu"))
    implementation("io.github.beehive-lab:tornado-api:$tornadoVersion")
    runtimeOnly("io.github.beehive-lab:tornado-runtime:$tornadoVersion")
    runtimeOnly("io.github.beehive-lab:tornado-drivers-opencl:$tornadoVersion")
}

tasks.test {
    // os drivers chamam a biblioteca nativa do OpenCL por java.lang.foreign
    // bailout desligado: se a compilação para a GPU falhar, o teste falha em vez de rodar o Java na CPU em silêncio
    jvmArgs("--enable-native-access=ALL-UNNAMED", "-Dtornado.enabled.backends=opencl", "-Dtornado.recover.bailout=False")
}
