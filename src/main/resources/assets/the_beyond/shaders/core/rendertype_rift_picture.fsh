#version 150

#moj_import <the_beyond:rift_inside.glsl>
#moj_import <the_beyond:rift_dots.glsl>
#moj_import <the_beyond:rift_interiors.glsl>
#moj_import <the_beyond:rift_light.glsl>

uniform sampler2D Sampler0;
uniform sampler2D Sampler2; // the map of the projector, red is the distance to the nearest thing in parts of the throw
uniform vec3 Lens;
uniform mat4 ToPicture;
uniform float Throw;
uniform vec4 ImageRegion;
uniform vec4 Flags;

out vec4 fragColor;

vec4 lightAt(vec2 there, float depth) {
    float away = max(abs(Lens.z), 0.001);
    vec2 through = mix(Lens.xy, there, away / (away + depth));
    vec4 clip = ToPicture * vec4(through, 0.0, 1.0);
    if (clip.w <= 0.0 || !isOpenCell(ivec2(floor(through * BLOCK / float(CELL))))) {
        return vec4(0.0);
    }
    vec2 seen = clip.xy / clip.w * 0.5 + 0.5;
    vec2 spot = vec2(seen.x, 1.0 - seen.y);
    if (spot.x < ImageRegion.x || spot.y < ImageRegion.y || spot.x > ImageRegion.z || spot.y > ImageRegion.w) {
        return vec4(0.0);
    }
    float way = distance(vec3(through, 0.0), Lens) / Throw;
    ivec2 size = textureSize(Sampler2, 0);
    if (texelFetch(Sampler2, clamp(ivec2(seen * vec2(size)), ivec2(0), size - 1), 0).r < way - 0.1 / Throw
            || isLost(Lens, vec3(through, 0.0), vec3(0.0))) {
        return vec4(0.0);
    }
    vec2 inSlide = (spot - ImageRegion.xy) / (ImageRegion.zw - ImageRegion.xy);
    if (Flags.x > 0.5) {
        inSlide.y = 1.0 - inSlide.y;
    }
    vec4 slide = texture(Sampler0, inSlide);
    float edge = min(min(spot.x, 1.0 - spot.x), min(spot.y, 1.0 - spot.y));
    float rim = round(smoothstep(0.0, 0.06, edge) * 3.0) / 3.0;
    return vec4(slide.rgb, slide.a * Flags.z * rim * (1.0 - smoothstep(12.5 / Throw, 1.0, way)));
}

vec4 lightBeyond(vec2 at, vec2 slope) {
    float depth = solidDepth(at, slope);
    if (depth >= NOWHERE) {
        return vec4(0.0);
    }
    vec2 there = at + slope * depth;
    float away = max(abs(Lens.z), 0.001);
    // rounding alone would decide whether a face right in line with the lens is lit, so the light aims a hair into it
    vec2 aim = there + sign(slope) * vec2(lessThan(abs(there - Lens.xy), vec2(0.00002))) * 0.0001;
    vec2 through = mix(Lens.xy, aim, away / (away + depth));
    if (solidDepth(through, (through - Lens.xy) / away) < depth - 0.01) {
        return vec4(0.0);
    }
    vec4 light = lightAt(there, depth);
    light.a *= clamp(1.0 - (depth - layerDepth(0)) / 35.0, 0.0, 1.0);
    return light;
}

void main() {
    vec2 here = dotHere();
    ivec2 pixel = ivec2(here * BLOCK);
    for (int corner = 0; corner < 4; corner += 1) {
        if (!isOpen(pixel)) {
            pixel = pixelUnder(corner);
        }
    }
    if (!isOpen(pixel) || isUnused(here)) {
        discard;
    }
    vec2 at = (vec2(pixel) + 0.5) / BLOCK;
    vec2 slope = sightSlope(at);
    ivec2 cell = pixel / CELL;
    ivec2 turn;
    float depth;
    bool walled = meetsWall(at, slope, cell, turn, depth);
    float past = walled ? pastWall(pixel, depth) : 1.0;
    vec4 light = past > 0.0 ? lightBeyond(here, sightSlope(here)) : vec4(0.0);
    if (walled) {
        vec4 wall = lightAt(at + slope * (depth * 0.98), depth);
        float strength = mix(wall.a, light.a, past);
        light = vec4(mix(wall.rgb * wall.a, light.rgb * light.a, past) / max(strength, 0.0001), strength);
    }
    float strength = light.a * 0.8 * (1.0 - min(freshness(pixel) * 1.5, 1.0));
    if (nearEdge(pixel).y) {
        strength *= 1.0 - lipGlow(at);
    }
    if (strength < 0.002) {
        discard;
    }
    fragColor = vec4(light.rgb, strength);
}
