// A computed interior returns the tone seen through one point of the opening, from 0 to 1 along the first row of the palette.
// The point (at) is in blocks, and the sight moves by slope for every block of depth. A projector lights what solidDepth finds.
uniform int Interior;
uniform sampler2D Sampler3;
uniform int Layers;
uniform vec4 Distances;
uniform vec4 Drifts;

bool isIsland(ivec2 block, int layer) {
    vec2 at = vec2(block) * vec2(0.17, 0.26);
    return simplex(vec3(at, 60.0 + float(layer) * 9.0)) + simplex(vec3(at * 2.7, 90.0 + float(layer) * 9.0)) * 0.35
            - abs(float(block.y) + 1.0 + float(layer)) * 0.09 > 0.10;
}

float islands(vec2 at, vec2 slope) {
    for (int layer = 0; layer < LAYERS; layer += 1) {
        vec2 there = fromMiddle(at + slope * layerDepth(layer));
        ivec2 block = ivec2(floor(there));
        if (isIsland(block, layer)) {
            bool top = fract(there.y) > 0.65 && !isIsland(block + ivec2(0, 1), layer);
            float ground = top ? 0.26 : roll(ivec3(block, layer)) * 0.10;
            return 0.08 + 0.15 * float(layer) + ground;
        }
    }
    return clamp(0.84 - abs(slope.y + 0.05) * 0.70 + haze(slope) * 0.30, 0.05, 0.98);
}

bool isPlate(ivec2 block, int layer) {
    return simplex(vec3(vec2(block) * vec2(0.16, 0.24), 60.0 + float(layer) * 9.0)) - abs(float(block.y) + 1.5) * 0.10 > 0.05;
}

float plates(vec2 at, vec2 slope) {
    for (int layer = 0; layer < LAYERS; layer += 1) {
        ivec2 block = ivec2(floor(fromMiddle(at + slope * layerDepth(layer))));
        if (isPlate(block, layer)) {
            float top = isPlate(block + ivec2(0, 1), layer) ? 0.0 : 0.22;
            return 0.10 + 0.16 * float(layer) + top + roll(ivec3(block, layer)) * 0.05;
        }
    }
    return clamp(0.80 - abs(slope.y + 0.05) * 0.75 + haze(slope) * 0.30, 0.05, 0.98);
}

float nebula(vec2 at, vec2 slope) {
    vec2 far = slope * 0.9 + at * 0.12;
    float warp = simplex(vec3(far * 0.8, Clock * 0.04));
    float cloud = simplex(vec3(far * 0.75 + warp * 0.45, 7.0 + Clock * 0.03));
    float detail = simplex(vec3(far * 2.2 + warp * 0.3, 19.0 + Clock * 0.05));
    float glow = simplex(vec3((at + slope * 2.0) * 0.5, 40.0 + Clock * 0.06));
    float tone = 0.45 + cloud * 0.38 + detail * 0.12 + max(glow, 0.0) * 0.25;
    return floor(clamp(tone, 0.0, 0.99) * 8.0) / 8.0 + 0.03;
}

const vec2 SUN = vec2(0.07, 0.10);

// low enough that only the thin tips of a tall opening hang under the floor
int ground() {
    return min(-3, -textureSize(Sampler1, 0).y * CELL * 3 / (int(BLOCK) * 8));
}

bool isArch(ivec2 block, int layer) {
    int bay = int(floor((float(block.x) + 4.5) / 14.0));
    int side = abs((block.x + 4 - bay * 14) * 2 - 7) / 2;
    int foot = side < 3 ? 3 - side : ground();
    return side < 4 && block.y >= foot && block.y <= 4 - side && (bay == 0 || roll(ivec3(bay, layer, 12)) < 0.6);
}

bool isShaded(vec2 spot, float depth) {
    for (int layer = 0; layer < LAYERS; layer += 1) {
        float gap = layerDepth(layer) - depth;
        if (gap > 0.0 && (isArch(ivec2(floor(spot + SUN * gap)), layer)
                || isArch(ivec2(floor(spot + SUN * (gap + 1.0))), layer))) {
            return true;
        }
    }
    return false;
}

float sunset(vec2 from, vec2 slope) {
    vec2 away = abs(floor((slope - SUN) * 20.0) + 0.5) / 20.0;
    float ring = max(max(away.x, away.y), (away.x + away.y) * 0.72);
    if (ring < 0.14) {
        return 0.98;
    }
    ivec2 tower = ivec2(floor((from + slope * 45.0) / 3.0));
    if (ring > 0.2 && tower.y < int(roll(ivec3(tower.x, 4, 4)) * 9.0) - 1) {
        return 0.58;
    }
    float dusk = min(floor(max(slope.y - 0.3, 0.0) * 6.0) * 0.05, 0.5);
    return max(0.86 - floor(ring * 6.0) * 0.04, 0.74) - dusk;
}

float paving(vec2 from, vec2 slope, float depth) {
    float across = from.x + slope.x * depth;
    bool sunlit = abs(across - SUN.x * depth) < 1.2 + depth * 0.06;
    float tone = isShaded(vec2(across, float(ground())), depth) ? 0.16 : sunlit ? 0.64 : 0.50;
    float tile = depth < 16.0 ? mod(floor(across) + floor(depth), 2.0) * 0.07 : 0.0;
    return tone + tile + floor(min(depth, 32.0) / 4.0) * 0.025;
}

const int FRONT = 0;
const int SUNNY = 1;
const int SHADY = 2;
const int UNDER = 3;
const int FLOOR = 4;

float hallDepth(vec2 from, vec2 slope, out int part, out int layer) {
    float bottom = float(ground());
    part = FRONT;
    layer = 0;
    // rounding would put a lens in line with a face now on one side and now on the other, so small margins stop the flicker
    if (from.y < bottom + 0.0001) {
        return 0.0;
    }
    float paved = slope.y < 0.0 ? (bottom - from.y) / slope.y : NOWHERE;
    ivec2 way = ivec2(sign(slope));
    vec2 every = 1.0 / max(abs(slope), vec2(0.0001));
    for (int next = 0; next < LAYERS; next += 1) {
        layer = next;
        part = FRONT;
        float depth = layerDepth(layer);
        vec2 front = from + slope * depth;
        ivec2 block = ivec2(floor(front));
        vec2 turn = (vec2(block) + step(vec2(0.0), slope) - front) * vec2(way) * every;
        float gone = 0.0;
        for (int i = 0; i < 10 && gone <= 1.0 && depth + gone < paved; i += 1) {
            if (isArch(block, layer)) {
                return depth + gone;
            }
            gone = min(turn.x, turn.y) + 0.0005;
            bool sideways = turn.x < turn.y;
            int turned = sideways ? way.x : way.y;
            part = turned < 0 ? SUNNY : sideways ? SHADY : UNDER;
            block += sideways ? ivec2(way.x, 0) : ivec2(0, way.y);
            turn += sideways ? vec2(every.x, 0.0) : vec2(0.0, every.y);
        }
    }
    part = FLOOR;
    return paved;
}

float arches(vec2 at, vec2 slope) {
    vec2 from = fromMiddle(at);
    int part;
    int layer;
    float depth = hallDepth(from, slope, part, layer);
    if (depth >= NOWHERE) {
        return sunset(from, slope);
    }
    if (part == FLOOR) {
        return paving(from, slope, depth);
    }
    bool lit = part == SUNNY && !isShaded(from + slope * depth, depth);
    float tone = part == FRONT ? 0.095 : part == UNDER ? 0.34 : lit ? 0.40 : 0.20;
    return tone + 0.16 * float(layer);
}

const int PAINTED = -1;
const float PAINTER = 8.0; // seen from this many blocks in front of the rift, all the layers have the same scale
const float PIXELS = 48.0;

vec4 painting(vec2 at, vec2 slope, out float depth) {
    ivec2 size = textureSize(Sampler3, 0) / ivec2(1, Layers);
    int shift = int(roll(ivec3(3, 1, 21)) * float(size.x));
    for (int layer = 0; layer < Layers; layer += 1) {
        depth = Distances[layer];
        vec2 there = depth <= 0.0 ? slope : (fromMiddle(at) + slope * depth) / (PAINTER + depth);
        ivec2 pixel = ivec2(floor(there * PIXELS));
        pixel.x += shift + int(floor(Drifts[layer] * Clock));
        // some cards divide an exact multiple to just below the whole number, so half a pixel is added first
        pixel.x -= int(floor((float(pixel.x) + 0.5) / float(size.x))) * size.x;
        pixel.y = clamp(size.y / 2 - 1 - pixel.y, 0, size.y - 1) + layer * size.y;
        vec4 seen = texelFetch(Sampler3, pixel, 0);
        if (seen.a > 0.5) {
            depth = depth <= 0.0 ? NOWHERE : depth;
            return seen;
        }
    }
    depth = NOWHERE;
    return vec4(0.0);
}

vec3 beyond(vec2 at, vec2 slope) {
    if (Interior == PAINTED) {
        float depth;
        return painting(at, slope, depth).rgb;
    }
    if (Interior == 1) {
        return vec3(plates(at, slope));
    }
    if (Interior == 2) {
        return vec3(nebula(at, slope));
    }
    if (Interior == 3) {
        return vec3(arches(at, slope));
    }
    return vec3(islands(at, slope));
}

float solidDepth(vec2 at, vec2 slope) {
    if (Interior == PAINTED) {
        float depth;
        painting(at, slope, depth);
        return depth;
    }
    vec2 from = fromMiddle(at);
    if (Interior == 3) {
        int part;
        int arch;
        return hallDepth(from, slope, part, arch);
    }
    for (int layer = 0; layer < LAYERS; layer += 1) {
        float depth = layerDepth(layer);
        ivec2 block = ivec2(floor(from + slope * depth));
        if (Interior == 0 && isIsland(block, layer) || Interior == 1 && isPlate(block, layer)) {
            return depth;
        }
    }
    return NOWHERE;
}
