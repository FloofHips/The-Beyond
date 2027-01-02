vec3 swayAt(vec2 at, ivec2 cells, int seed, float clock) {
    vec4 phase = vec4((ivec4(seed) >> ivec4(0, 8, 16, 24)) & 255) / 256.0 * 6.2831853;
    vec3 wave = vec3(0.030 * sin(1.7 * at.y + 1.1 * clock + phase.x) + 0.018 * sin(3.1 * at.y - 1.9 * clock + phase.y),
            0.030 * sin(1.5 * at.x - 0.9 * clock + phase.z) + 0.018 * sin(2.9 * at.x + 1.7 * clock + phase.w),
            0.070 * sin(0.9 * at.x + 1.2 * clock + phase.y) + 0.040 * sin(1.6 * at.y - 1.5 * clock + phase.z));
    return wave * (0.35 + 0.65 * length(at * 8.0 / vec2(cells) - 1.0));
}
