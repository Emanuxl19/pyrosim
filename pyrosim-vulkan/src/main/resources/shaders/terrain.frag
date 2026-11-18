#version 450

layout(set = 0, binding = 0) uniform Frame {
    mat4 viewProjection;
    vec4 lightDirection;
    vec4 params;
} frame;

// estado da simulação: um byte por célula, quatro células por uint (little-endian)
layout(std430, set = 0, binding = 1) readonly buffer State {
    uint words[];
} state;

layout(location = 0) in vec3 vNormal;
layout(location = 1) in vec2 vCell;
layout(location = 2) in float vFuel;

layout(location = 0) out vec4 outColor;

// mesma paleta do StatePng
const vec3 WATER = vec3(0.118, 0.533, 0.898);
const vec3 FIRE = vec3(1.0, 0.435, 0.0);
const vec3 BURNED = vec3(0.227);
const vec3 FULL_FUEL = vec3(0.180, 0.490, 0.196);
const vec3 NO_FUEL = vec3(0.784, 0.722, 0.541);

uint cellState(ivec2 cell) {
    uint index = uint(cell.y * int(frame.params.y) + cell.x);
    return (state.words[index >> 2] >> ((index & 3u) * 8u)) & 0xFFu;
}

void main() {
    ivec2 gridMax = ivec2(int(frame.params.y) - 1, int(frame.params.z) - 1);
    ivec2 cell = clamp(ivec2(floor(vCell + 0.5)), ivec2(0), gridMax);
    uint s = cellState(cell);

    if (s == 1u) {
        // fogo: cor própria, sem sombra, tremulando
        float flicker = 0.8 + 0.2 * sin(frame.params.x * 9.0 + float(cell.x) * 1.7 + float(cell.y) * 2.9);
        outColor = vec4(FIRE * flicker, 1.0);
        return;
    }

    vec3 light = normalize(frame.lightDirection.xyz);
    float lambert = max(dot(normalize(vNormal), light), 0.0);
    // terreno plano fica com brilho 1; encostas viradas para a luz, mais claras
    float shade = 0.45 + 0.55 * lambert / max(light.y, 1e-3);

    vec3 base;
    if (s == 3u) {
        outColor = vec4(WATER, 1.0);
        return;
    } else if (s == 2u) {
        base = BURNED;
    } else {
        base = mix(NO_FUEL, FULL_FUEL, vFuel);
    }
    vec3 color = clamp(base * shade, 0.0, 1.0);

    // só visual: o calor da frente avermelha as células vizinhas, senão a frente (uma célula) some de longe
    bool nearFire = false;
    for (int dy = -1; dy <= 1; dy++) {
        for (int dx = -1; dx <= 1; dx++) {
            if (cellState(clamp(cell + ivec2(dx, dy), ivec2(0), gridMax)) == 1u) {
                nearFire = true;
            }
        }
    }
    if (nearFire) {
        color = mix(color, FIRE, 0.55);
    }
    outColor = vec4(color, 1.0);
}
