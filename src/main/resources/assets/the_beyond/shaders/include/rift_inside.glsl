// one texel for each cell, where red is the step that opens it, green the step when the halo reaches it and 0 means never
uniform sampler2D Sampler1;
uniform vec3 Eye;
uniform float Opening;
uniform int Seed;

const int CELL = 4;
const float BLOCK = 16.0;
const float WALL_ROWS = 32.0;
const float WALL_DEPTH = WALL_ROWS / BLOCK;
const int WALL_CELLS = 40;
const float FAR = 20.0; // from here on the outline gets thicker, since a thin one falls between the pixels of the screen

uint scramble(uint h) {
    h = (h ^ (h >> 16u)) * 0x7feb352du;
    h = (h ^ (h >> 15u)) * 0x846ca68bu;
    return h ^ (h >> 16u);
}

uint hash(ivec3 at) {
    return scramble(uint(at.x) + scramble(uint(at.y) + scramble(uint(at.z) + uint(Seed))));
}

float roll(ivec3 at) {
    return float(hash(at) & 0xffffu) / 65536.0;
}

vec3 gradient(ivec3 corner) {
    uint k = hash(corner) % 12u;
    float a = (k & 1u) == 0u ? 1.0 : -1.0;
    float b = (k & 2u) == 0u ? 1.0 : -1.0;
    return k < 4u ? vec3(a, b, 0.0) : k < 8u ? vec3(a, 0.0, b) : vec3(0.0, a, b);
}

float simplex(vec3 p) {
    vec3 base = floor(p + dot(p, vec3(1.0 / 3.0)));
    vec3 a = p - base + dot(base, vec3(1.0 / 6.0));
    vec3 high = step(a.yzx, a);
    vec3 low = 1.0 - high;
    vec3 second = min(high, low.zxy);
    vec3 third = max(high, low.zxy);
    vec3 b = a - second + 1.0 / 6.0;
    vec3 c = a - third + 1.0 / 3.0;
    vec3 d = a - 0.5;
    vec4 falloff = max(0.5 - vec4(dot(a, a), dot(b, b), dot(c, c), dot(d, d)), 0.0);
    falloff *= falloff;
    falloff *= falloff;
    ivec3 corner = ivec3(base);
    return 74.0 * dot(falloff, vec4(
            dot(a, gradient(corner)),
            dot(b, gradient(corner + ivec3(second))),
            dot(c, gradient(corner + ivec3(third))),
            dot(d, gradient(corner + ivec3(1)))));
}

vec2 stepsAt(ivec2 cell) {
    ivec2 size = textureSize(Sampler1, 0);
    if (cell.x < 0 || cell.y < 0 || cell.x >= size.x || cell.y >= size.y) {
        return vec2(0.0);
    }
    return floor(texelFetch(Sampler1, cell, 0).rg * 255.0 + 0.5);
}

bool reached(float opensAt) {
    return opensAt > 0.5 && opensAt <= Opening;
}

bool isOpenCell(ivec2 cell) {
    return reached(stepsAt(cell).r);
}

bool isOpen(ivec2 pixel) {
    return pixel.x >= 0 && pixel.y >= 0 && isOpenCell(pixel / CELL);
}

float freshness(ivec2 pixel) {
    return clamp(1.0 - (Opening - stepsAt(pixel / CELL).r) / 26.0, 0.0, 1.0);
}

bvec2 nearEdge(ivec2 pixel) {
    ivec2 cell = pixel / CELL;
    ivec2 texel = pixel % CELL;
    ivec2 turn = ivec2(texel.x < CELL / 2 ? -1 : 1, texel.y < CELL / 2 ? -1 : 1);
    bvec2 close = bvec2(texel.x % (CELL - 1) == 0, texel.y % (CELL - 1) == 0);
    bool sideways = !isOpenCell(cell + ivec2(turn.x, 0));
    bool upright = !isOpenCell(cell + ivec2(0, turn.y));
    bool across = !isOpenCell(cell + turn);
    return bvec2(sideways && close.x || upright && close.y || across && close.x && close.y, sideways || upright || across);
}

float lipGlow(vec2 at) {
    return mix(0.35, 1.0, clamp(length(vec3(at - Eye.xy, Eye.z)) / FAR - 1.0, 0.0, 1.0));
}

vec2 sightSlope(vec2 at) {
    return clamp((at - Eye.xy) / max(abs(Eye.z), 0.2), -4.0, 4.0);
}

bool meetsWall(vec2 at, vec2 slope, inout ivec2 cell, out ivec2 turn, out float depth) {
    vec2 start = at * BLOCK / float(CELL);
    vec2 run = slope * BLOCK / float(CELL);
    ivec2 way = ivec2(sign(run));
    vec2 every = 1.0 / max(abs(run), vec2(0.001));
    vec2 next = (vec2(cell) + step(vec2(0.0), run) - start) * vec2(way) * every;
    for (int i = 0; i < WALL_CELLS; i += 1) {
        bool sideways = next.x < next.y;
        depth = min(next.x, next.y);
        turn = sideways ? ivec2(way.x, 0) : ivec2(0, way.y);
        if (depth >= WALL_DEPTH) {
            return false;
        }
        if (!isOpenCell(cell + turn)) {
            return true;
        }
        cell += turn;
        next += sideways ? vec2(every.x, 0.0) : vec2(0.0, every.y);
    }
    return false;
}

float pastWall(ivec2 pixel, float depth) {
    return smoothstep(0.30, 1.0, depth / WALL_DEPTH + (roll(ivec3(pixel, 5)) - 0.5) * 0.15);
}

uniform float Clock;

const int LAYERS = 3;
const float NOWHERE = 1000.0;

float layerDepth(int layer) {
    return 5.0 + 7.0 * float(layer);
}

vec2 fromMiddle(vec2 at) {
    return at - vec2(textureSize(Sampler1, 0)) * 0.5 * float(CELL) / BLOCK;
}

float haze(vec2 slope) {
    return simplex(vec3(slope * vec2(1.1, 2.0), 7.0 + Clock * 0.03)) * 0.5
            + simplex(vec3(slope * vec2(2.6, 4.5), 19.0 + Clock * 0.05)) * 0.25;
}
