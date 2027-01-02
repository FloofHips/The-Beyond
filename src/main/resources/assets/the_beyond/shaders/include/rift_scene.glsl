vec3 beyond(vec2 at, vec2 slope) {
    return scene(at, slope).rgb;
}

float solidDepth(vec2 at, vec2 slope) {
    float away = scene(at, slope).a;
    return away > 0.0 ? away : NOWHERE;
}
