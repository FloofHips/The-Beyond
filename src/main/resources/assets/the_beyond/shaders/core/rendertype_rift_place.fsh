#version 150

#moj_import <the_beyond:rift_inside.glsl>
#moj_import <the_beyond:rift_dots.glsl>
#moj_import <the_beyond:rift_interiors.glsl>

uniform sampler2D Sampler0;
uniform sampler2D Sampler2;

out vec4 fragColor;

const float TONES = 16.0;

bool isSeen(int corner) {
    ivec2 pixel = pixelUnder(corner);
    return isOpen(pixel) && (Dots < BLOCK || texelFetch(Sampler2, pixel, 0).a < 1.0);
}

void main() {
    vec2 at = dotHere();
    bool large = Dots < BLOCK / float(CELL);
    if (isUnused(at) || !large && !isSeen(0) && !isSeen(1) && !isSeen(2) && !isSeen(3)) {
        fragColor = vec4(0.0);
        return;
    }
    vec3 seen = beyond(at, sightSlope(at));
    if (seen.r == seen.g && seen.g == seen.b) {
        seen = texelFetch(Sampler0, ivec2(clamp(seen.r * TONES, 0.0, TONES - 1.0), 0), 0).rgb;
    }
    fragColor = vec4(seen, 1.0);
}
