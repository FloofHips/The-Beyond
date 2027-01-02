const float FACE = 3.0;
const vec2 LOW = vec2(-3.0, -3.0);
const vec2 HIGH = vec2(3.0, 2.0);
const float END = 44.0;

vec4 scene(vec2 at, vec2 slope) {
    vec2 from = fromMiddle(at);
    vec2 front = from + slope * FACE;
    if (any(lessThan(front, LOW)) || any(greaterThan(front, HIGH))) {
        return vec4(vec3(0.12 + roll(ivec3(ivec2(floor(front)), 1)) * 0.10), FACE);
    }
    vec2 wall = abs(mix(LOW, HIGH, step(vec2(0.0), slope)) - from);
    vec2 steep = max(abs(slope), vec2(0.0001));
    vec2 reach = wall / steep;
    float depth = min(reach.x, reach.y);
    if (depth > END) {
        return vec4(vec3(0.97), NOWHERE);
    }
    bool side = reach.x < reach.y;
    vec2 before = (wall - Grain) / (steep + Grain / max(abs(Eye.z), 0.2));
    float grain = depth - (side ? before.x : before.y);
    vec2 there = from + slope * depth;
    int along = int(floor(grain < 1.0 ? depth : -depth / 5.0));
    int across = int(floor(side ? there.y : there.x));
    float tone = 0.26 + floor(depth / 5.0) * 0.07 + roll(ivec3(along, across, side ? 2 : 3)) * 0.10;
    if (side) {
        tone += 0.14;
    }
    float ribs = grain < 2.0 ? 5.0 : 10.0;
    if (grain < 5.0 && mod(depth, ribs) < max(1.0, grain)) {
        tone = 0.10 + depth * 0.010;
    }
    if (mod(depth + Clock * 7.0, 28.0) < max(2.0, grain)) {
        tone += 0.28;
    }
    return vec4(vec3(tone), depth);
}
