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

// superfície fixa (TerrainSurface): combustível 0-100, 101 água, 102 cidade; bit 7: queimado observado
layout(std430, set = 0, binding = 2) readonly buffer Surface {
    uint words[];
} surface;

layout(location = 0) in vec3 vNormal;
layout(location = 1) in vec2 vCell;

layout(location = 0) out vec4 outColor;

// mesma paleta do StatePng
const vec3 WATER = vec3(0.118, 0.533, 0.898);
const vec3 FIRE = vec3(1.0, 0.435, 0.0);
const vec3 BURNED = vec3(0.227);
const vec3 FULL_FUEL = vec3(0.180, 0.490, 0.196);
const vec3 NO_FUEL = vec3(0.784, 0.722, 0.541);
const vec3 URBAN = vec3(0.70, 0.66, 0.62);
// o contorno da área queimada observada nas imagens das fases 5 a 15
const vec3 OBSERVED = vec3(0.0, 0.85, 0.95);
const uint URBAN_CODE = 102u;
const uint OBSERVED_BIT = 128u;

uint cellByte(ivec2 cell, bool fromSurface) {
    uint index = uint(cell.y * int(frame.params.y) + cell.x);
    uint word = fromSurface ? surface.words[index >> 2] : state.words[index >> 2];
    return (word >> ((index & 3u) * 8u)) & 0xFFu;
}

void main() {
    ivec2 gridMax = ivec2(int(frame.params.y) - 1, int(frame.params.z) - 1);
    ivec2 cell = clamp(ivec2(floor(vCell + 0.5)), ivec2(0), gridMax);
    uint s = cellByte(cell, false);
    uint code = cellByte(cell, true);
    bool showObserved = (uint(frame.params.w) & 1u) != 0u && (code & OBSERVED_BIT) != 0u;
    uint kind = code & 127u;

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
        if (kind != URBAN_CODE) {
            outColor = vec4(WATER, 1.0);
            return;
        }
        base = URBAN;
    } else if (s == 2u) {
        base = BURNED;
    } else {
        base = mix(NO_FUEL, FULL_FUEL, min(float(kind), 100.0) / 100.0);
    }
    vec3 color = clamp(base * shade, 0.0, 1.0);
    if (showObserved) {
        color = mix(color, OBSERVED, 0.45);
    }

    // só visual: o calor da frente avermelha as células vizinhas, senão a frente (uma célula) some de longe
    bool nearFire = false;
    for (int dy = -1; dy <= 1; dy++) {
        for (int dx = -1; dx <= 1; dx++) {
            if (cellByte(clamp(cell + ivec2(dx, dy), ivec2(0), gridMax), false) == 1u) {
                nearFire = true;
            }
        }
    }
    if (nearFire) {
        color = mix(color, FIRE, 0.55);
    }
    outColor = vec4(color, 1.0);
}
