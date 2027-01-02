#moj_import <the_beyond:rift_sway.glsl>

uniform float Dots;
uniform vec2 Corner;
uniform vec2 Ring;
uniform mat4 OnScreen;
uniform float Grain;

vec2 dotHere() {
    return (gl_FragCoord.xy + Corner) / Dots;
}

ivec2 pixelUnder(int corner) {
    return ivec2((dotHere() + (vec2(corner % 2, corner / 2) * 0.998 - 0.499) / Dots) * BLOCK);
}

float texel(float depth) {
    return (1.0 + depth / max(abs(Eye.z), 0.2)) * Grain;
}

bool isUnused(vec2 at) {
    float away = distance(vec3(at, 0.0), Eye);
    vec3 sway = swayAt(at, textureSize(Sampler1, 0), Seed, Clock);
    vec4 seen = OnScreen * vec4(at + sway.xy, sway.z, 1.0);
    vec4 room = (abs(OnScreen[0]) + abs(OnScreen[1])) * (0.5 * Grain + 0.02);
    return away < Ring.x - Grain - 0.18 || away > Ring.y + Grain + 0.18
            || max(abs(seen.x) - room.x, abs(seen.y) - room.y) > seen.w + room.w;
}
