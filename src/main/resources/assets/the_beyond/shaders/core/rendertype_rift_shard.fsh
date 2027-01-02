#version 150

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform sampler2D Sampler3;
uniform sampler2D Sampler4;
uniform sampler2D Sampler5;
uniform int Layered;
uniform float GameTime;

in vec2 local;
flat in vec2 size;
flat in vec2 shift;
flat in ivec2 look;

out vec4 fragColor;

const int RIM = 2;
const int HALO = 3;
const int TAPS = 6;
const float FLICKERS = 7200.0; // GameTime runs from 0 to 1 in 1200 seconds, so this makes six flickers a second
const int LEFT = 1;
const int RIGHT = 2;
const int BOTTOM = 4;
const int TOP = 8;

bool isBehind(sampler2D depth) {
    return gl_FragCoord.z > texelFetch(depth, ivec2(gl_FragCoord.xy), 0).r;
}

float roll(vec3 at) {
    return fract(sin(dot(at, vec3(12.9898, 78.233, 37.719))) * 43758.5453);
}

float awayFromLight(vec2 pixel, int sides) {
    vec2 end = pixel - size + 1.0;
    vec2 beside = max(max(-pixel, end), 0.0);
    float away = 99.0;
    if ((sides & LEFT) != 0) {
        away = min(away, length(vec2(pixel.x, beside.y)));
    }
    if ((sides & RIGHT) != 0) {
        away = min(away, length(vec2(end.x, beside.y)));
    }
    if ((sides & BOTTOM) != 0) {
        away = min(away, length(vec2(beside.x, pixel.y)));
    }
    if ((sides & TOP) != 0) {
        away = min(away, length(vec2(beside.x, end.y)));
    }
    return away;
}

void main() {
    if (Layered != 0 && (isBehind(Sampler2) || isBehind(Sampler3) || isBehind(Sampler4) || isBehind(Sampler5))) {
        discard;
    }
    float shown = abs(float(look.x)) / 255.0;
    int hue = look.y & 15;
    int sides = look.y >> 4 & 15;
    int reach = look.y >> 8;
    vec3 rim = texelFetch(Sampler1, ivec2(hue, RIM), 0).rgb;
    vec3 halo = texelFetch(Sampler1, ivec2(hue, HALO), 0).rgb;
    vec2 pixel = floor(local);
    float beat = mod(floor(GameTime * FLICKERS), 64.0);

    if (reach > 0) {
        float away = awayFromLight(pixel, sides);
        float level = 1.0 - (away + roll(vec3(pixel, beat + float(hue)))) / float(reach + 1);
        float light = max(ceil(level * 4.0), 0.0) / 4.0 * 0.7;
        if (any(lessThan(pixel, vec2(0.0))) || any(greaterThanEqual(pixel, size))) {
            // it also hides a little of what is behind, since light that only adds up turns white over a bright sky
            fragColor = vec4(halo, 0.5) * light * shown;
            return;
        }
        vec4 within = away < 1.0 ? vec4(rim, 1.0) : vec4(halo * light * 0.5, 0.0);
        fragColor = within * shown;
        return;
    }
    if (sides != 0) {
        float depth = (pixel.y + 0.5) / size.y;
        float strand = roll(vec3(pixel.x, float(hue), 3.0)) * 0.20 + roll(vec3(pixel.x, floor(beat * 0.5), 7.0)) * 0.16;
        float level = ceil(clamp((0.82 + strand - depth) * 2.5, 0.0, 1.0) * 5.0) / 5.0;
        float tint = mix(0.35, 1.0, smoothstep(0.0, 0.9, depth));
        if (pixel.x < 1.0 || pixel.x >= size.x - 1.0) {
            tint *= 0.45;
        }
        fragColor = vec4(mix(rim, halo, tint), 1.0) * level * shown;
        return;
    }

    vec2 screen = vec2(textureSize(Sampler0, 0));
    vec2 at = gl_FragCoord.xy / screen + shift;
    if (look.x > 0) {
        fragColor = vec4(mix(texture(Sampler0, at).rgb, halo, 0.16), 1.0) * shown;
        return;
    }

    // where one pixel up the shard lands on the screen, so that the smear follows the shard when it leans
    vec2 up = inverse(mat2(dFdx(local), dFdy(local)))[1] / screen;
    vec3 sum = vec3(0.0);
    for (int i = -TAPS; i <= TAPS; i += 1) {
        sum += texture(Sampler0, at + up * (float(i) * size.y * 0.05)).rgb;
    }
    vec2 soft = smoothstep(vec2(0.0), vec2(2.5, size.y * 0.45), min(pixel + 0.5, size - pixel - 0.5));
    fragColor = vec4(min(mix(sum / float(2 * TAPS + 1), halo, 0.25) * 1.15, 1.0), 1.0) * shown * soft.x * soft.y * 0.6;
}
