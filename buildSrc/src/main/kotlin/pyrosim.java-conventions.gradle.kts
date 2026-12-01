import com.github.spotbugs.snom.Confidence
import com.github.spotbugs.snom.Effort
import com.github.spotbugs.snom.SpotBugsTask

plugins {
    `java-library`
    jacoco
    id("com.github.spotbugs")
}

group = "io.github.emanuxl19.pyrosim"
version = "0.1.0-SNAPSHOT"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation("org.assertj:assertj-core:3.27.7")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    // -classfile: a JOML vem compilada para Java 1.2 com anotações de tipo, e o javac avisa a cada uso
    options.compilerArgs.add("-Xlint:all,-classfile")
}

tasks.test {
    useJUnitPlatform()
    finalizedBy(tasks.jacocoTestReport)
    // nos testes, o cache binário da fase 33 fica desligado: nada é gravado no ~/.pyrosim/cache, e os testes do cache
    // passam a própria pasta
    systemProperty("pyrosim.cache.binario", "off")
}

// ---------------------------------------------------------------- esteira (docs/ESTEIRA.md)

// Os limites de cada módulo ficam no gradle.properties dele. São uma catraca: ficam logo abaixo do valor medido e só
// podem subir. Sem a propriedade, o gate do módulo não barra nada.
fun limit(name: String): String? = findProperty(name) as String?

jacoco {
    // a 0.8.14 foi a primeira a ler classes do Java 25
    toolVersion = "0.8.16"
}

tasks.jacocoTestReport {
    dependsOn(tasks.test)
    reports {
        xml.required = true
        html.required = true
    }
}

tasks.jacocoTestCoverageVerification {
    dependsOn(tasks.test)
    violationRules {
        limit("coverage.line.minimum")?.let { minimum ->
            rule {
                limit {
                    counter = "LINE"
                    this.minimum = minimum.toBigDecimal()
                }
            }
        }
        limit("coverage.branch.minimum")?.let { minimum ->
            rule {
                limit {
                    counter = "BRANCH"
                    this.minimum = minimum.toBigDecimal()
                }
            }
        }
    }
}

spotbugs {
    toolVersion = "4.10.5"
    effort = Effort.MAX
    reportLevel = Confidence.MEDIUM
    // o gate é a contagem do spotbugsRatchet, não a primeira falha
    ignoreFailures = true
}

tasks.withType<SpotBugsTask>().configureEach {
    reports.create("xml") { required = true }
    reports.create("html") { required = true }
}

// os testes têm arrays expostos e literais de propósito: só o código de produção passa pelo SpotBugs
tasks.named("spotbugsTest") { enabled = false }

val spotbugsRatchet = tasks.register("spotbugsRatchet") {
    group = "verification"
    description = "Falha se o SpotBugs achar mais problemas que o limite do módulo (spotbugs.max.findings)."
    dependsOn("spotbugsMain")
    val report = layout.buildDirectory.file("reports/spotbugs/main.xml")
    val max = limit("spotbugs.max.findings")
    val hasMainCode = !sourceSets["main"].allJava.isEmpty
    doLast {
        val file = report.get().asFile
        if (!file.exists()) {
            // só o módulo sem código de produção (o de benchmark) pode passar sem relatório
            if (hasMainCode) {
                throw GradleException("SpotBugs: ${project.name} tem código, mas não há relatório em $file")
            }
            return@doLast
        }
        val found = Regex("<BugInstance ").findAll(file.readText()).count()
        logger.lifecycle("SpotBugs em ${project.name}: $found achados" + (max?.let { " (limite $it)" } ?: ""))
        if (max != null && found > max.toInt()) {
            throw GradleException("SpotBugs: $found achados em ${project.name}, acima do limite de $max; ver $file")
        }
    }
}

tasks.check {
    dependsOn(tasks.jacocoTestCoverageVerification, spotbugsRatchet)
}
