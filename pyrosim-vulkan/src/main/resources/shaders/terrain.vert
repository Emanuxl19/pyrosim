#version 450

// mesmo layout do FrameUniforms em Java (std140, 112 bytes)
layout(set = 0, binding = 0) uniform Frame {
    mat4 viewProjection;
    vec4 lightDirection;   // xyz: direção para a luz; w: exagero vertical em relação ao da malha (0 = 1)
    vec4 params;           // x: tempo (s), y: largura da grade, z: altura da grade, w: opções (bit 0: observado)
    vec4 eye;              // xyz: posição da câmera; w: distância da névoa (0 = sem névoa)
} frame;

layout(location = 0) in vec3 inPosition;
layout(location = 1) in vec3 inNormal;
layout(location = 2) in vec2 inCell;  // x, y da célula que o vértice representa

layout(location = 0) out vec3 vNormal;
layout(location = 1) out vec2 vCell;
layout(location = 2) out vec3 vWorld;

void main() {
    // mudar o exagero sem refazer a malha: a altura escala por k, e a normal (−∂f/∂x, 1, −∂f/∂z) também
    float k = frame.lightDirection.w > 0.0 ? frame.lightDirection.w : 1.0;
    vec3 position = vec3(inPosition.x, inPosition.y * k, inPosition.z);
    gl_Position = frame.viewProjection * vec4(position, 1.0);
    vNormal = normalize(vec3(inNormal.x * k, inNormal.y, inNormal.z * k));
    vCell = inCell;
    vWorld = position;
}
