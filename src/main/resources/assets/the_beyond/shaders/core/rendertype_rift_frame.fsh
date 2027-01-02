#version 150

#moj_import <the_beyond:rift_inside.glsl>

uniform sampler2D Sampler0; // the palette, its rows are beyond, wall, outline and halo

out vec4 fragColor;

const int SHADES = 16;
const int HALO = 5;
const int HALO_CELLS = 2;

vec4 shade(int row, float value) {
    return texelFetch(Sampler0, ivec2(clamp(int(value * float(SHADES)), 0, SHADES - 1), row), 0);
}

float drift(vec2 at) {
    return simplex(vec3(at * 0.45, Clock * 0.12)) * 0.5 + 0.5;
}

vec3 outline(vec2 at) {
    return shade(2, drift(at)).rgb;
}

vec4 outside(ivec2 pixel, vec2 at, int row) {
    int ends = textureSize(Sampler1, 0).x - 1 - pixel.x / CELL;
    if (ends == 0) {
        return vec4(mix(shade(2, 0.5).rgb, vec3(1.0), 0.6), 1.0);
    }
    bool soft = row >= int(WALL_ROWS);
    float depth = (float(row % int(WALL_ROWS)) + 0.5) / WALL_ROWS;
    float strand = simplex(vec3(float(pixel.x) * 0.45, Clock * 0.4, 3.0)) * 0.10
            + roll(ivec3(pixel.x, 7, int(Clock * 3.0))) * 0.16;
    float level = (0.92 + strand - depth) * 2.5;
    if (level <= 0.0 || soft == (level >= 1.0)) {
        return vec4(0.0);
    }
    int texel = pixel.x % CELL;
    bool edge = (ends == 1 || ends == 3) && texel == 0 || (ends == 2 || ends == 3) && texel == CELL - 1;
    float tint = smoothstep(0.0, 0.9, depth);
    if (edge) {
        tint *= 0.45;
    }
    float bright = drift(at);
    return vec4(mix(shade(2, bright).rgb, shade(3, bright).rgb, tint), ceil(min(level, 1.0) * 5.0) / 5.0);
}

vec4 halo(ivec2 pixel, vec2 at) {
    ivec2 own = pixel / CELL;
    if (!reached(stepsAt(own).g)) {
        return vec4(0.0);
    }
    float nearest = float(HALO) + 1.0;
    for (int dy = -HALO_CELLS; dy <= HALO_CELLS; dy += 1) {
        for (int dx = -HALO_CELLS; dx <= HALO_CELLS; dx += 1) {
            ivec2 cell = own + ivec2(dx, dy);
            float away = length(vec2(max(max(cell * CELL - pixel, pixel - cell * CELL - CELL + 1), 0)));
            if (away < nearest && isOpenCell(cell)) {
                nearest = away;
            }
        }
    }
    if (nearest > float(HALO)) {
        return vec4(0.0);
    }
    float flicker = simplex(vec3(at * 3.0, Clock * 0.6)) * 1.2 + roll(ivec3(pixel, int(Clock * 6.0))) * 1.0;
    float level = 1.0 - (nearest + flicker) / float(HALO);
    return level <= 0.0 ? vec4(0.0) : vec4(shade(3, drift(at)).rgb, ceil(level * 4.0) / 4.0 * 0.55);
}

// the last number says how much of the place the wall hides, and the color is already multiplied by it
vec4 inside(ivec2 pixel, vec2 at) {
    vec2 slope = sightSlope(at);
    ivec2 cell = pixel / CELL;
    ivec2 turn;
    float depth;
    if (!meetsWall(at, slope, cell, turn, depth)) {
        return vec4(0.0);
    }
    bool sideways = turn.x != 0;
    vec2 hit = fract((at + slope * depth) * BLOCK / float(CELL));
    float across = sideways ? hit.y : hit.x;
    ivec2 along = sideways ? ivec2(0, 1) : ivec2(1, 0);
    if (across < 0.5) {
        along = -along;
    }
    float line = 0.13 * (1.0 + depth / max(abs(Eye.z), 0.2));
    bool edge = abs(across - 0.5) > 0.5 - line && (!isOpenCell(cell + along) || isOpenCell(cell + along + turn));
    float fade = depth / WALL_DEPTH;
    float facing = sideways ? 0.12 : turn.y > 0 ? 0.24 : 0.0;
    vec3 wall = shade(1, fade * 0.7 + facing).rgb;
    if (edge) {
        wall = mix(wall, outline(at), 0.55 - 0.45 * fade);
    }
    return vec4(wall, 1.0) * (1.0 - pastWall(pixel, depth));
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec2 at = (vec2(pixel) + 0.5) / BLOCK;
    int sheet = textureSize(Sampler1, 0).y * CELL;
    if (pixel.y >= sheet) {
        fragColor = outside(pixel, at, pixel.y - sheet);
        return;
    }
    if (!isOpen(pixel)) {
        fragColor = halo(pixel, at);
        return;
    }
    float fresh = freshness(pixel);
    bvec2 edge = nearEdge(pixel);
    if (edge.x) {
        fragColor = vec4(mix(outline(at), vec3(1.0), fresh * 0.6), 1.0);
        return;
    }
    vec4 color = inside(pixel, at);
    if (edge.y) {
        color = mix(color, vec4(outline(at), 1.0), lipGlow(at));
    }
    fragColor = mix(color, vec4(shade(1, 1.0 - fresh).rgb, 1.0), min(fresh * 1.5, 1.0));
}
