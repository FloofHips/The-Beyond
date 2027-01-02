#moj_import <the_beyond:rift_sway.glsl>

uniform sampler2D Sampler4;
uniform sampler2D Sampler5;
uniform sampler2D Sampler6;
uniform sampler2D Sampler7;
uniform mat4 RiftSpace0;
uniform mat4 RiftSpace1;
uniform mat4 RiftSpace2;
uniform mat4 RiftSpace3;
uniform vec4 RiftOpenings;
uniform vec4 RiftClocks;
uniform ivec4 RiftSeeds;
uniform int Rifts;

mat4 riftSpace(int rift) {
    return rift == 0 ? RiftSpace0 : rift == 1 ? RiftSpace1 : rift == 2 ? RiftSpace2 : RiftSpace3;
}

ivec2 riftSize(int rift) {
    return rift == 0 ? textureSize(Sampler4, 0) : rift == 1 ? textureSize(Sampler5, 0)
            : rift == 2 ? textureSize(Sampler6, 0) : textureSize(Sampler7, 0);
}

bool isOpenAt(int rift, vec2 at) {
    ivec2 cell = ivec2(floor(at));
    ivec2 size = riftSize(rift);
    if (cell.x < 0 || cell.y < 0 || cell.x >= size.x || cell.y >= size.y) {
        return false;
    }
    float opensAt = rift == 0 ? texelFetch(Sampler4, cell, 0).r : rift == 1 ? texelFetch(Sampler5, cell, 0).r
            : rift == 2 ? texelFetch(Sampler6, cell, 0).r : texelFetch(Sampler7, cell, 0).r;
    opensAt = floor(opensAt * 255.0 + 0.5);
    return opensAt > 0.5 && opensAt <= RiftOpenings[rift];
}

bool isLost(vec3 eye, vec3 at, vec3 facing) {
    for (int rift = 0; rift < Rifts; rift += 1) {
        mat4 space = riftSpace(rift);
        vec3 lens = (space * vec4(eye, 1.0)).xyz;
        vec3 here = (space * vec4(at, 1.0)).xyz;
        float side = lens.z < 0.0 ? 1.0 : -1.0;
        float away = max(abs(lens.z), 0.001);
        vec2 through = mix(lens.xy, here.xy, away / (away + max(here.z * side, 0.0)));
        vec3 wave = swayAt(through, riftSize(rift), RiftSeeds[rift], RiftClocks[rift]);
        through += (mat3(space) * facing).xy * 0.02 - wave.xy;
        if ((here.z - wave.z) * side > -0.05 && isOpenAt(rift, through * 4.0)) {
            return true;
        }
    }
    return false;
}
