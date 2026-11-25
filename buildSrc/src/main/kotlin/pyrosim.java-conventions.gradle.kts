plugins {
    `java-library`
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
}
