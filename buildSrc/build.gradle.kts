plugins {
    `kotlin-dsl`
}

repositories {
    gradlePluginPortal()
}

dependencies {
    // o plugin do SpotBugs para a convenção pyrosim.java-conventions (a 6.5.13 é de 12/10/2026)
    implementation("com.github.spotbugs.snom:spotbugs-gradle-plugin:6.5.13")
}
