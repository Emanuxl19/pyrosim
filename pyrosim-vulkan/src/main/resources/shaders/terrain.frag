#version 450

layout(set = 0, binding = 0) uniform Frame {
    mat4 viewProjection;
    vec4 lightDirection;
    vec4 params;
    vec4 eye;
} frame;

// camada desenhada: x, y = largura e altura da grade; z = opções (bit 0: pode mostrar o observado; bit 1: sem fogo)
layout(push_constant) uniform Layer {
    vec4 grid;
} layer;

// estado da simulação: um byte por célula, quatro células por uint (little-endian)
layout(std430, set = 0, binding = 1) readonly buffer State {
    uint words[];
} state;

// superfície fixa (TerrainSurface): 1-11 cobertura do WorldCover, 16-116 combustível; bit 7: queimado observado
layout(std430, set = 0, binding = 2) readonly buffer Surface {
    uint words[];
} surface;

layout(location = 0) in vec3 vNormal;
layout(location = 1) in vec2 vCell;
layout(location = 2) in vec3 vWorld;

layout(location = 0) out vec4 outColor;

const vec3 SKY = vec3(0.62, 0.74, 0.86);
const vec3 FIRE = vec3(1.0, 0.435, 0.0);
const vec3 BURNED = vec3(0.17, 0.15, 0.14);
const vec3 FULL_FUEL = vec3(0.180, 0.490, 0.196);
const vec3 NO_FUEL = vec3(0.784, 0.722, 0.541);
// o contorno da área queimada observada nas imagens das fases 5 a 15
const vec3 OBSERVED = vec3(0.0, 0.85, 0.95);
const uint URBAN = 5u;
const uint WATER = 8u;
const uint FUEL_BASE = 16u;
const uint OBSERVED_BIT = 128u;

// cores próximas das naturais para as classes do WorldCover (índice = classe / 10; 10 = mangue, 11 = musgo)
const vec3 COVER[12] = vec3[12](
    vec3(0.50, 0.50, 0.50),   // sem classe
    vec3(0.11, 0.30, 0.13),   // floresta
    vec3(0.36, 0.44, 0.22),   // arbusto
    vec3(0.58, 0.66, 0.34),   // campo e pasto
    vec3(0.72, 0.70, 0.40),   // agricultura
    vec3(0.66, 0.63, 0.60),   // área urbana
    vec3(0.74, 0.64, 0.50),   // solo exposto
    vec3(0.95, 0.95, 0.97),   // neve
    vec3(0.10, 0.26, 0.34),   // água
    vec3(0.40, 0.55, 0.38),   // área alagável herbácea
    vec3(0.16, 0.36, 0.24),   // mangue
    vec3(0.55, 0.58, 0.45));  // musgo e líquen

uint cellByte(ivec2 cell, bool fromSurface) {
    uint index = uint(cell.y * int(layer.grid.x) + cell.x);
    uint word = fromSurface ? surface.words[index >> 2] : state.words[index >> 2];
    return (word >> ((index & 3u) * 8u)) & 0xFFu;
}

// ruído fixo por célula, de 0 a 1, para a cor não ficar chapada
float cellNoise(ivec2 cell) {
    uint h = uint(cell.x) * 374761393u + uint(cell.y) * 668265263u;
    h = (h ^ (h >> 13u)) * 1274126177u;
    return float(h & 0xFFFFu) / 65535.0;
}

vec3 withHaze(vec3 color) {
    if (frame.eye.w <= 0.0) {
        return color;
    }
    float d = length(vWorld - frame.eye.xyz) / frame.eye.w;
    return mix(color, SKY, 1.0 - exp(-d * d));
}

void main() {
    ivec2 gridMax = ivec2(int(layer.grid.x) - 1, int(layer.grid.y) - 1);
    uint options = uint(layer.grid.z);
    ivec2 cell = clamp(ivec2(floor(vCell + 0.5)), ivec2(0), gridMax);
    uint s = cellByte(cell, false);
    uint code = cellByte(cell, true);
    bool showObserved = (uint(frame.params.w) & 1u) != 0u && (options & 1u) != 0u && (code & OBSERVED_BIT) != 0u;
    uint kind = code & 127u;
    float noise = cellNoise(cell);

    if (s == 1u) {
        // fogo: cor própria, sem sombra, tremulando
        float flicker = 0.8 + 0.2 * sin(frame.params.x * 9.0 + float(cell.x) * 1.7 + float(cell.y) * 2.9);
        outColor = vec4(FIRE * flicker, 1.0);
        return;
    }

    vec3 light = normalize(frame.lightDirection.xyz);
    if (s == 3u && kind != URBAN && (kind == WATER || kind >= FUEL_BASE || kind == 0u)) {
        // água: superfície plana com o brilho do sol refletido
        vec3 toEye = normalize(frame.eye.xyz - vWorld);
        float sparkle = pow(max(dot(reflect(-light, vec3(0.0, 1.0, 0.0)), toEye), 0.0), 40.0);
        vec3 water = COVER[WATER] * (0.95 + 0.1 * noise) + vec3(0.55, 0.60, 0.62) * sparkle * 0.6;
        outColor = vec4(withHaze(water), 1.0);
        return;
    }

    float lambert = max(dot(normalize(vNormal), light), 0.0);
    // terreno plano fica com brilho 1; encostas viradas para a luz, mais claras
    float shade = 0.45 + 0.55 * lambert / max(light.y, 1e-3);

    vec3 base;
    if (s == 2u) {
        base = BURNED * (0.85 + 0.3 * noise);
    } else if (kind >= FUEL_BASE) {
        base = mix(NO_FUEL, FULL_FUEL, min(float(kind - FUEL_BASE), 100.0) / 100.0);
    } else {
        base = COVER[min(kind, 11u)] * (0.92 + 0.16 * noise);
        if (kind == URBAN && (cell.x % 4 == 0 || cell.y % 4 == 0)) {
            // ruas a cada 4 células (120 m): a cidade lê como cidade de longe
            base *= 0.82;
        }
    }
    vec3 color = clamp(base * shade, 0.0, 1.0);
    if (showObserved) {
        color = mix(color, OBSERVED, 0.45);
    }

    // só visual: o calor da frente avermelha as células vizinhas, senão a frente (uma célula) some de longe
    bool nearFire = false;
    for (int dy = (options & 2u) != 0u ? 2 : -1; dy <= 1; dy++) {
        for (int dx = -1; dx <= 1; dx++) {
            if (cellByte(clamp(cell + ivec2(dx, dy), ivec2(0), gridMax), false) == 1u) {
                nearFire = true;
            }
        }
    }
    if (nearFire) {
        color = mix(color, FIRE, 0.55);
    }
    outColor = vec4(withHaze(color), 1.0);
}
