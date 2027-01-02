#version 150

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV2;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec2 local;
flat out vec2 size;
flat out vec2 shift;
flat out ivec2 look;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    size = floor(Color.ba * 255.0 + 0.5);
    local = Color.rg * 255.0 - float(UV2.y >> 8);
    shift = UV0;
    look = UV2;
}
