plugins {
    id("pyrosim.java-conventions")
}

dependencies {
    api(project(":pyrosim-core"))
    testImplementation(testFixtures(project(":pyrosim-core")))
}
