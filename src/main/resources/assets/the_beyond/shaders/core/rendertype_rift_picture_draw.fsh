#version 150

#moj_import <the_beyond:rift_inside.glsl>

uniform sampler2D Sampler0;
uniform sampler2D Sampler2;
uniform vec2 Depths;
uniform vec2 Corner;
uniform float Dots;

in vec2 texel;

out vec4 fragColor;

float away(float depth) {
    return Depths.y / (depth * 2.0 - 1.0 + Depths.x);
}

void main() {
    vec4 light = texture(Sampler0, texel);
    float own = away(gl_FragCoord.z);
    vec2 at = (texel * vec2(textureSize(Sampler0, 0)) + Corner) / Dots;
    if (light.a <= 0.0 || nearEdge(ivec2(at * BLOCK)).x
            || away(texelFetch(Sampler2, ivec2(gl_FragCoord.xy), 0).r) < own * 0.99 - 0.05) {
        discard;
    }
    fragColor = light;
}
