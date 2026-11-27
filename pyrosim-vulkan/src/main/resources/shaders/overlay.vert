#version 450

// tamanho da tela em pixels: o lote 2D vem em pixels, com a origem no canto superior esquerdo
layout(push_constant) uniform Screen {
    vec2 size;
} screen;

layout(location = 0) in vec2 inPosition;
layout(location = 1) in vec2 inUv;
layout(location = 2) in vec4 inColor;

layout(location = 0) out vec2 vUv;
layout(location = 1) out vec4 vColor;

void main() {
    // no Vulkan, y = -1 é o topo da tela, como o pixel 0
    gl_Position = vec4(inPosition / screen.size * 2.0 - 1.0, 0.0, 1.0);
    vUv = inUv;
    vColor = inColor;
}
