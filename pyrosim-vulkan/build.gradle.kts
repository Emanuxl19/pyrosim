plugins {
    id("pyrosim.java-conventions")
}

val lwjglVersion = "3.4.3"
val lwjglNatives = System.getProperty("os.name").lowercase().let {
    when {
        it.contains("win") -> "natives-windows"
        it.contains("mac") -> "natives-macos-arm64"
        else -> "natives-linux"
    }
}

dependencies {
    api(project(":pyrosim-core"))
    api(platform("org.lwjgl:lwjgl-bom:$lwjglVersion"))
    api("org.lwjgl:lwjgl")
    api("org.lwjgl:lwjgl-glfw")
    api("org.lwjgl:lwjgl-vulkan")
    api("org.joml:joml:1.10.9")
    implementation("org.lwjgl:lwjgl-shaderc")
    // no Windows o Vulkan vem do driver (vulkan-1.dll); só GLFW e shaderc precisam de biblioteca nativa
    runtimeOnly("org.lwjgl:lwjgl::$lwjglNatives")
    runtimeOnly("org.lwjgl:lwjgl-glfw::$lwjglNatives")
    runtimeOnly("org.lwjgl:lwjgl-shaderc::$lwjglNatives")
}
