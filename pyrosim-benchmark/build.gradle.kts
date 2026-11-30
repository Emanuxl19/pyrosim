plugins {
    id("pyrosim.java-conventions")
    id("me.champeau.jmh") version "0.7.4"
}

dependencies {
    jmhImplementation(project(":pyrosim-core"))
    jmhImplementation(project(":pyrosim-cpu"))
    jmhImplementation(project(":pyrosim-gpu"))
    jmhImplementation(testFixtures(project(":pyrosim-core")))
}

jmh {
    jmhVersion = "1.37"
    fork = 1
    warmupIterations = 3
    warmup = "1s"
    iterations = 5
    timeOnIteration = "2s"
    resultFormat = "CSV"
    jvmArgs.addAll("--enable-native-access=ALL-UNNAMED", "-Dtornado.enabled.backends=opencl", "-Dtornado.recover.bailout=False")
}

// ./gradlew :pyrosim-benchmark:smokeGrid — uma grade da fumaça em blocos contra a de puff em puff (fase 33)
tasks.register<JavaExec>("smokeGrid") {
    group = "benchmark"
    classpath = sourceSets["jmh"].runtimeClasspath
    mainClass = "io.github.emanuxl19.pyrosim.benchmark.SmokeGridTiming"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    jvmArgs("-Xmx1g")
}

// ./gradlew :pyrosim-benchmark:gpuBreakdown — divide o tempo de um passo da GPU em kernel e transferências
tasks.register<JavaExec>("gpuBreakdown") {
    group = "benchmark"
    classpath = sourceSets["jmh"].runtimeClasspath
    mainClass = "io.github.emanuxl19.pyrosim.benchmark.GpuStepBreakdown"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    jvmArgs("--enable-native-access=ALL-UNNAMED", "-Dtornado.enabled.backends=opencl", "-Dtornado.recover.bailout=False")
}
