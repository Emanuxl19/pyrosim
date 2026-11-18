plugins {
    id("pyrosim.java-conventions")
    application
}

dependencies {
    implementation(project(":pyrosim-cpu"))
    implementation(project(":pyrosim-gpu"))
    implementation(project(":pyrosim-export"))
    implementation(project(":pyrosim-vulkan"))
    implementation(project(":pyrosim-geo"))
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

// ./gradlew :pyrosim-app:viewer --args="--engine=gpu" — janela 3D com o incêndio em tempo real
tasks.register<JavaExec>("viewer") {
    group = "application"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "io.github.emanuxl19.pyrosim.app.FireViewer"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    // o LWJGL ainda usa sun.misc.Unsafe; no Java 25 isso gera um aviso a cada execução
    jvmArgs(tornadoJvmArgs + "--sun-misc-unsafe-memory-access=allow")
}

// ./gradlew :pyrosim-app:scenario --args="--mode=forecast --engine=gpu" — cenário real de Careiro, outubro de 2023
tasks.register<JavaExec>("scenario") {
    group = "application"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "io.github.emanuxl19.pyrosim.app.ScenarioRun"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    jvmArgs(tornadoJvmArgs)
}
