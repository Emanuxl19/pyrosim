plugins {
    id("pyrosim.java-conventions")
    `java-test-fixtures`
}

dependencies {
    // contrato FireSimulation em testes reutilizáveis: cada motor (CPU, paralelo, GPU) roda o mesmo conjunto
    testFixturesImplementation(platform("org.junit:junit-bom:6.1.3"))
    testFixturesImplementation("org.junit.jupiter:junit-jupiter-api")
    testFixturesImplementation("org.assertj:assertj-core:3.27.7")
}
