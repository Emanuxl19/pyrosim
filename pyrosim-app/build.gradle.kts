plugins {
    id("pyrosim.java-conventions")
    application
}

dependencies {
    implementation(project(":pyrosim-cpu"))
    implementation(project(":pyrosim-export"))
}

application {
    mainClass = "io.github.emanuxl19.pyrosim.app.FireDemo"
}
