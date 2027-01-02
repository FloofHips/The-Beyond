const float FLOOR = -3.0;
const float CEILING = 2.0;
const float ROOM = 6.0;
const float FIRST = 4.0;
const float END = 46.0;
const vec3 LAMP = vec3(1.0, 0.95, 0.74);

float mist(float depth) {
    return floor((depth + ROOM - FIRST) / ROOM) * 0.08;
}

vec4 scene(vec2 at, vec2 slope) {
    vec2 from = fromMiddle(at) + vec2(3.5, 0.0);
    if (from.y > CEILING || from.y < FLOOR) {
        return vec4(vec3(0.10), 0.01);
    }
    vec2 steep = mix(vec2(-1.0), vec2(1.0), step(vec2(0.0), slope)) * max(abs(slope), vec2(0.0001));
    float end = min(((steep.y > 0.0 ? CEILING : FLOOR) - from.y) / steep.y, END);
    for (float row = FIRST; row < end; row += ROOM) {
        float x = from.x + slope.x * row;
        if (mod(x, ROOM) < 1.0) {
            return vec4(vec3(0.10 + mist(row)), row);
        }
        float edge = steep.x > 0.0 ? ceil(x / ROOM) * ROOM : floor(x / ROOM) * ROOM + 1.0;
        float depth = max((edge - from.x) / steep.x, row);
        if (depth < min(row + 1.0, end)) {
            return vec4(vec3(0.24 + mist(row)), depth);
        }
    }
    if (end == END) {
        return vec4(vec3(0.92), NOWHERE);
    }
    vec2 there = vec2(from.x + steep.x * end - 1.0, end - FIRST - 1.0);
    ivec2 room = ivec2(floor(there / ROOM));
    vec2 inside = mod(there, ROOM);
    float gap = abs((steep.y > 0.0 ? CEILING : FLOOR) - from.y);
    float grain = end - (gap - Grain) / (abs(steep.y) + Grain / max(abs(Eye.z), 0.2));
    bool under = inside.x >= 1.0 && inside.x < 4.0 && grain < 2.5 && inside.y >= 2.0 && inside.y < 2.0 + max(grain, 1.0);
    bool works = roll(ivec3(room, 1)) > 0.2 || roll(ivec3(room, int(Clock * 9.0))) > 0.3;
    if (steep.y > 0.0) {
        return under && works ? vec4(LAMP, end) : vec4(vec3(0.18 + mist(end)), end);
    }
    bool border = max(inside.x, inside.y) >= ROOM - 1.0;
    float tiles = grain >= 1.0 ? 0.0 : border ? -0.07 : mod(floor(inside.x) + floor(inside.y), 2.0) * 0.07;
    return vec4(vec3(0.34 + mist(end) + tiles + (under && works ? 0.16 : 0.0)), end);
}
