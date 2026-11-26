#version 450

// atlas de um canal: letras, quadrado branco e disco (FontAtlas)
layout(set = 0, binding = 0) uniform sampler2D atlas;

layout(location = 0) in vec2 vUv;
layout(location = 1) in vec4 vColor;

layout(location = 0) out vec4 outColor;

void main() {
    outColor = vec4(vColor.rgb, vColor.a * texture(atlas, vUv).r);
}
