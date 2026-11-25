#version 450

// mesmo layout do FrameUniforms em Java (std140, 96 bytes)
layout(set = 0, binding = 0) uniform Frame {
    mat4 viewProjection;
    vec4 lightDirection;   // xyz: direção para a luz
    vec4 params;           // x: tempo (s), y: largura da grade, z: altura da grade
} frame;

layout(location = 0) in vec3 inPosition;
layout(location = 1) in vec3 inNormal;
layout(location = 2) in vec3 inCellAndFuel;  // x, y da célula e combustível

layout(location = 0) out vec3 vNormal;
layout(location = 1) out vec2 vCell;
layout(location = 2) out float vFuel;

void main() {
    gl_Position = frame.viewProjection * vec4(inPosition, 1.0);
    vNormal = inNormal;
    vCell = inCellAndFuel.xy;
    vFuel = inCellAndFuel.z;
}
