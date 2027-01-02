#version 150

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform vec2 Corner;
uniform vec2 Texels;

out vec4 fragColor;

void main() {
    ivec2 texel = ivec2(gl_FragCoord.xy);
    ivec2 across = ivec2(Texels);
    vec4 frame = texelFetch(Sampler0, (texel + ivec2(Corner) * across.y) / across.x, 0);
    fragColor = vec4(frame.rgb + texelFetch(Sampler1, texel / across.y, 0).rgb * (1.0 - frame.a), 1.0);
}
