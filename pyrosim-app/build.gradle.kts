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
    // heap de até 768 MB, devolvido ao sistema depois do GC da carga (fase 18: memória medida com --memory)
    jvmArgs(tornadoJvmArgs + "--sun-misc-unsafe-memory-access=allow" + "-Xmx768m" + "-XX:MaxHeapFreeRatio=30" +
            "-XX:MinHeapFreeRatio=10")
    // -PviewerJvmArgs="-XX:+UseSerialGC -Xlog:gc:file=gc.log": opções a mais só na JVM da janela, para medir (fase 34);
    // pelo JAVA_TOOL_OPTIONS elas iriam também às JVMs que o Gradle usa para sondar o JDK. Separadas por espaço, sem
    // aspas: um caminho com espaço não cabe numa opção
    providers.gradleProperty("viewerJvmArgs").orNull?.let { extra ->
        jvmArgs(extra.trim().split(Regex("\\s+")).filter { it.isNotEmpty() })
    }
}

// ./gradlew :pyrosim-app:scenario --args="--mode=forecast --engine=gpu" — cenário real de Careiro, outubro de 2023
tasks.register<JavaExec>("scenario") {
    group = "application"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "io.github.emanuxl19.pyrosim.app.ScenarioRun"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    jvmArgs(tornadoJvmArgs)
}

// ./gradlew :pyrosim-app:calibrate — calibra em Careiro out/2023 contra o AQ1km e valida em set/2026
tasks.register<JavaExec>("calibrate") {
    group = "application"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "io.github.emanuxl19.pyrosim.app.CalibrationRun"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    jvmArgs(tornadoJvmArgs + "-Xmx3g")
}

// ./gradlew :pyrosim-app:calibrationDiagnostics — a mesma grade de parâmetros em 2023 e 2026, lado a lado
tasks.register<JavaExec>("calibrationDiagnostics") {
    group = "application"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "io.github.emanuxl19.pyrosim.app.CalibrationDiagnostics"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    jvmArgs(tornadoJvmArgs + "-Xmx3g")
}

tasks.register<JavaExec>("ignition") {
    group = "application"
    description = "Avalia o modelo espacial de focos VIIRS em Careiro."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "io.github.emanuxl19.pyrosim.app.IgnitionRun"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
}

tasks.register<JavaExec>("persistence") {
    group = "application"
    description = "Testa a persistência espacial dos focos VIIRS em Careiro (densidade de anos e meses anteriores)."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "io.github.emanuxl19.pyrosim.app.PersistenceRun"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
}

tasks.register<JavaExec>("forecast") {
    group = "application"
    description = "Prevê a área queimada em Careiro com ignições sorteadas de um mapa, sem os focos do mês."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "io.github.emanuxl19.pyrosim.app.ForecastRun"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    jvmArgs(tornadoJvmArgs + "-Xmx3g")
}

tasks.register<JavaExec>("count") {
    group = "application"
    description = "Prevê a quantidade de focos por bloco a leste de Manaus com persistência e perda de floresta."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "io.github.emanuxl19.pyrosim.app.CountRun"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    jvmArgs(tornadoJvmArgs + "-Xmx3g")
}

tasks.register<JavaExec>("interannual") {
    group = "application"
    description = "Explica e prevê o total anual de focos a leste de Manaus com El Niño, Atlântico e chuva (2004-2026)."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "io.github.emanuxl19.pyrosim.app.InterannualRun"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
}

tasks.register<JavaExec>("drought") {
    group = "application"
    description = "Testa a seca acumulada (déficit hídrico) nos focos diários e no replay de Careiro."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "io.github.emanuxl19.pyrosim.app.DroughtRun"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    jvmArgs(tornadoJvmArgs + "-Xmx3g")
}

tasks.register<JavaExec>("transfer") {
    group = "application"
    description = "Diagnostica por que a propagação calibrada em 2023 queima pouco em 2026 (tempo de ponto x área)."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "io.github.emanuxl19.pyrosim.app.TransferRun"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    jvmArgs(tornadoJvmArgs + "-Xmx3g")
}

tasks.register<JavaExec>("region") {
    group = "application"
    description = "Testa a propagação calibrada em Careiro no quadro de 61 km com Manaus, dentro e fora de Careiro."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "io.github.emanuxl19.pyrosim.app.RegionRun"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    // pico vivo de uns 450 MB depois da fase 18; o heap volta ao sistema depois de cada GC grande
    jvmArgs(tornadoJvmArgs + "-Xmx1g" + "-XX:MaxHeapFreeRatio=30" + "-XX:MinHeapFreeRatio=10")
}

tasks.register<JavaExec>("farmap") {
    group = "application"
    description = "Conta os focos do mês a até 1.000 km de Manaus e grava o mapa de 2.000 km."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "io.github.emanuxl19.pyrosim.app.FarMapRun"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    jvmArgs(tornadoJvmArgs + "-Xmx1g")
}

tasks.register<JavaExec>("smoke") {
    group = "application"
    description = "Leva a fumaça dos focos do quadrado de 2.000 km até Manaus e compara com o PM2.5 (CAMS e PurpleAir)."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "io.github.emanuxl19.pyrosim.app.SmokeRun"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    jvmArgs(tornadoJvmArgs + "-Xmx1500m" + "-XX:MaxHeapFreeRatio=30" + "-XX:MinHeapFreeRatio=10")
}

tasks.register<JavaExec>("rothermel") {
    group = "application"
    description = "Propaga o fogo de Careiro pelo Rothermel e compara com o AQ1km e com o autômato calibrado."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "io.github.emanuxl19.pyrosim.app.RothermelRun"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    jvmArgs(tornadoJvmArgs + "-Xmx1500m" + "-XX:MaxHeapFreeRatio=30" + "-XX:MinHeapFreeRatio=10")
}

tasks.register<JavaExec>("embers") {
    group = "application"
    description = "Acrescenta as brasas do fogo de superfície ao Rothermel de Careiro e conta os saltos de vias e rios."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "io.github.emanuxl19.pyrosim.app.EmberRun"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    jvmArgs(tornadoJvmArgs + "-Xmx1500m" + "-XX:MaxHeapFreeRatio=30" + "-XX:MinHeapFreeRatio=10")
}

tasks.register<JavaExec>("smokehindcast") {
    group = "application"
    description = "Testa no passado (2024-2026) a previsao de fumaca em Manaus para 1 a 3 dias, contra os sensores."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "io.github.emanuxl19.pyrosim.app.SmokeHindcastRun"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    jvmArgs(tornadoJvmArgs + "-Xmx1500m" + "-XX:MaxHeapFreeRatio=30" + "-XX:MinHeapFreeRatio=10")
}

tasks.register<JavaExec>("smokeforecast") {
    group = "application"
    description = "A previsao de fumaca em Manaus para hoje, amanha e depois, com os focos de ontem e o vento previsto."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "io.github.emanuxl19.pyrosim.app.SmokeTodayRun"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    jvmArgs(tornadoJvmArgs + "-Xmx1500m" + "-XX:MaxHeapFreeRatio=30" + "-XX:MinHeapFreeRatio=10")
}

tasks.register<JavaExec>("smokeview") {
    group = "application"
    description = "Calcula a fumaça da janela 3D (novembro e setembro de 2026) e confere com a da fase 23."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "io.github.emanuxl19.pyrosim.app.SmokeViewRun"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    jvmArgs(tornadoJvmArgs + "-Xmx1500m" + "-XX:MaxHeapFreeRatio=30" + "-XX:MinHeapFreeRatio=10")
}

tasks.register<JavaExec>("afternoon") {
    group = "application"
    description = "Troca o vento médio do dia pelo vento da tarde no Rothermel e nas brasas de Careiro."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "io.github.emanuxl19.pyrosim.app.AfternoonWindRun"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    jvmArgs(tornadoJvmArgs + "-Xmx1500m" + "-XX:MaxHeapFreeRatio=30" + "-XX:MinHeapFreeRatio=10")
}

tasks.register<JavaExec>("firebreak") {
    group = "application"
    description = "Mede o efeito das estradas do OpenStreetMap como aceiro na área queimada de Careiro."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "io.github.emanuxl19.pyrosim.app.FirebreakRun"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    jvmArgs(tornadoJvmArgs + "-Xmx1g" + "-XX:MaxHeapFreeRatio=30" + "-XX:MinHeapFreeRatio=10")
}

tasks.register<JavaExec>("localcount") {
    group = "application"
    description = "Testa quais variáveis de tempo preveem os focos de Careiro na série do AQUA (2004-2026)."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "io.github.emanuxl19.pyrosim.app.LocalCountRun"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    jvmArgs(tornadoJvmArgs + "-Xmx3g")
}

tasks.register<JavaExec>("bulletin") {
    group = "application"
    description = "O boletim diario de fumaca em Manaus: a previsao de 3 dias, os erros, os focos e os mapas em HTML."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "io.github.emanuxl19.pyrosim.app.BulletinRun"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    jvmArgs(tornadoJvmArgs + "-Xmx1500m" + "-XX:MaxHeapFreeRatio=30" + "-XX:MinHeapFreeRatio=10")
}

tasks.register<JavaExec>("episodes") {
    group = "application"
    description = "Episodios fortes: tres causas para o modelo ficar abaixo dos sensores nos dias de fumaca, testadas."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "io.github.emanuxl19.pyrosim.app.EpisodeRun"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    jvmArgs(tornadoJvmArgs + "-Xmx1500m" + "-XX:MaxHeapFreeRatio=30" + "-XX:MinHeapFreeRatio=10")
}

tasks.register<JavaExec>("scars") {
    group = "application"
    description = "As brasas da fase 25 contra a area queimada do MapBiomas Fogo em 30 m (Earth Engine) em Careiro."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "io.github.emanuxl19.pyrosim.app.ScarRun"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    jvmArgs(tornadoJvmArgs + "-Xmx1500m" + "-XX:MaxHeapFreeRatio=30" + "-XX:MinHeapFreeRatio=10")
}
