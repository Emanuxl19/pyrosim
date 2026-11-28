#version 450

layout(set = 0, binding = 0) uniform Frame {
    mat4 viewProjection;
    vec4 lightDirection;
    vec4 params;
    vec4 eye;
} frame;

// camada desenhada (LayerConstants): grid.x, y = largura e altura da grade; grid.z = opções (bit 0: pode mostrar o
// observado; bit 1: sem fogo; bit 2: superfície com as ruas do OpenStreetMap; bit 3: estado com os focos como calor,
// 128 + 64 hoje + contagem; bit 4: véu de fumaça); smokeMap = onde a célula cai na grade da fumaça (x = ax·x + bx,
// y = ay·y + by); smokeGrid.x, y = largura e altura da grade da fumaça
layout(push_constant) uniform Layer {
    vec4 grid;
    vec4 smokeMap;
    vec4 smokeGrid;
} layer;

// estado da simulação: um byte por célula, quatro células por uint (little-endian)
layout(std430, set = 0, binding = 1) readonly buffer State {
    uint words[];
} state;

// superfície fixa (TerrainSurface): 1-11 cobertura do WorldCover, 12-15 feições do OSM, 16-116 combustível; bit 7:
// queimado observado
layout(std430, set = 0, binding = 2) readonly buffer Surface {
    uint words[];
} surface;

// véu de fumaça do modelo da fase 23 (SmokeVeil): opacidade de 0 a 255 por célula da grade da fumaça, a mesma para
// todas as camadas, quatro células por uint
layout(std430, set = 0, binding = 3) readonly buffer Smoke {
    uint words[];
} smoke;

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
// feições do OpenStreetMap (TerrainSurface.overlayOsm)
const uint ROAD = 12u;
const uint MAJOR_ROAD = 13u;
const uint ZONE = 14u;
const uint AIRPORT = 15u;
const uint FUEL_BASE = 16u;
const vec3 ASPHALT = vec3(0.30, 0.30, 0.32);
const vec3 AVENUE = vec3(0.47, 0.45, 0.42);
const vec3 SHED = vec3(0.56, 0.59, 0.64);
const vec3 APRON = vec3(0.60, 0.65, 0.50);
// telhados de Manaus: metal, fibrocimento, telha cerâmica e concreto claro
const vec3 ROOFS[4] = vec3[4](
    vec3(0.72, 0.72, 0.70),
    vec3(0.56, 0.55, 0.53),
    vec3(0.62, 0.38, 0.30),
    vec3(0.80, 0.78, 0.74));
const uint OBSERVED_BIT = 128u;
// cinza acastanhado da fumaça de queimada
const vec3 SMOKE = vec3(0.66, 0.63, 0.58);
const uint SMOKE_OPTION = 16u;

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

float smokeByte(ivec2 cell) {
    uint index = uint(cell.y * int(layer.smokeGrid.x) + cell.x);
    return float((smoke.words[index >> 2] >> ((index & 3u) * 8u)) & 0xFFu) / 255.0;
}

// opacidade do véu no fragmento: bilinear entre os centros das células da grade da fumaça; fora dela, nada
float smokeOpacity() {
    if ((uint(layer.grid.z) & SMOKE_OPTION) == 0u) {
        return 0.0;
    }
    vec2 p = vec2(vCell.x * layer.smokeMap.x + layer.smokeMap.y, vCell.y * layer.smokeMap.z + layer.smokeMap.w);
    vec2 last = layer.smokeGrid.xy - 1.0;
    if (any(lessThan(p, vec2(-0.5))) || any(greaterThan(p, last + 0.5))) {
        return 0.0;
    }
    p = clamp(p, vec2(0.0), last);
    ivec2 c0 = ivec2(floor(p));
    ivec2 c1 = min(c0 + 1, ivec2(last));
    vec2 f = p - vec2(c0);
    float south = mix(smokeByte(c0), smokeByte(ivec2(c1.x, c0.y)), f.x);
    float north = mix(smokeByte(ivec2(c0.x, c1.y)), smokeByte(c1), f.x);
    return mix(south, north, f.y);
}

vec3 withSmoke(vec3 color) {
    return mix(color, SMOKE, smokeOpacity());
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
    bool road = kind == ROAD || kind == MAJOR_ROAD;
    if (s == 3u && !road && kind != URBAN && (kind == WATER || kind >= FUEL_BASE || kind == 0u)) {
        // água: superfície plana com o brilho do sol refletido
        vec3 toEye = normalize(frame.eye.xyz - vWorld);
        float sparkle = pow(max(dot(reflect(-light, vec3(0.0, 1.0, 0.0)), toEye), 0.0), 40.0);
        vec3 water = COVER[WATER] * (0.95 + 0.1 * noise) + vec3(0.55, 0.60, 0.62) * sparkle * 0.6;
        outColor = vec4(withHaze(withSmoke(water)), 1.0);
        return;
    }

    float lambert = max(dot(normalize(vNormal), light), 0.0);
    // terreno plano fica com brilho 1; encostas viradas para a luz, mais claras
    float shade = 0.45 + 0.55 * lambert / max(light.y, 1e-3);

    bool osmCity = (options & 4u) != 0u;
    vec3 base;
    if (s == 2u) {
        base = BURNED * (0.85 + 0.3 * noise);
    } else if (kind == ROAD) {
        base = ASPHALT * (0.95 + 0.1 * noise);
    } else if (kind == MAJOR_ROAD) {
        base = AVENUE * (0.95 + 0.1 * noise);
    } else if (kind == ZONE) {
        // galpões: telhados grandes, com uma emenda a cada 3 células
        base = SHED * (0.92 + 0.12 * noise);
        if (cell.x % 3 == 0 || cell.y % 3 == 0) {
            base *= 0.86;
        }
    } else if (kind == AIRPORT) {
        base = APRON * (0.94 + 0.1 * noise);
    } else if (kind >= FUEL_BASE) {
        base = mix(NO_FUEL, FULL_FUEL, min(float(kind - FUEL_BASE), 100.0) / 100.0);
    } else if (kind == URBAN && osmCity) {
        // telhados de cores variadas (metal, fibrocimento, telha, concreto) e a sombra do vizinho mais alto a
        // noroeste, de onde vem a luz: com as ruas reais do OSM em volta, as quadras leem como quadras
        uint pick = uint(cellNoise(cell + ivec2(7919, 104729)) * 4.0);
        // metade da cor vem de um cinza comum: sem isso, a 30 m, os telhados viravam confete
        base = mix(ROOFS[min(pick, 3u)], vec3(0.62, 0.61, 0.59), 0.4) * (0.88 + 0.22 * noise);
        ivec2 northwest = clamp(cell + ivec2(-1, 1), ivec2(0), gridMax);
        if ((cellByte(northwest, true) & 127u) == URBAN && cellNoise(northwest) > noise + 0.25) {
            base *= 0.72;
        }
    } else {
        base = COVER[min(kind, 11u)] * (0.92 + 0.16 * noise);
        if (kind == URBAN && (cell.x % 4 == 0 || cell.y % 4 == 0)) {
            // sem as ruas do OSM: um padrão a cada 4 células (120 m), para a cidade ler como cidade de longe
            base *= 0.82;
        }
    }
    vec3 color = clamp(base * shade, 0.0, 1.0);
    if (showObserved) {
        color = mix(color, OBSERVED, 0.45);
    }

    if ((options & 8u) != 0u && s >= 128u) {
        // focos do filtro numa célula do anel de 2.000 km (FociHeat): do vermelho escuro (1 foco) ao amarelo (63 ou
        // mais), por cima do terreno e do véu de fumaça; os de hoje puxam para a cor do fogo e tremulam
        float t = log(1.0 + float(s & 63u)) / log(64.0);
        vec3 heat = mix(vec3(0.55, 0.08, 0.04), vec3(1.0, 0.86, 0.25), t);
        if ((s & 64u) != 0u) {
            float flicker = 0.85 + 0.15 * sin(frame.params.x * 7.0 + float(cell.x) * 1.3 + float(cell.y) * 2.1);
            heat = mix(heat, FIRE, 0.4) * flicker * 1.15;
        }
        outColor = vec4(withHaze(mix(withSmoke(color), clamp(heat, 0.0, 1.0), 0.6 + 0.35 * t)), 1.0);
        return;
    }
    color = withSmoke(color);

    // só visual: o calor da frente avermelha as células vizinhas, senão a frente (uma célula) some de longe; vai por
    // cima do véu, como o fogo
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
