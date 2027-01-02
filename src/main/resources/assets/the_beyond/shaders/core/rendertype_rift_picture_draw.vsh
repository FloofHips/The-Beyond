#version 150

in vec3 Position;
in vec2 UV0;

uniform mat4 ToScreen;

out vec2 texel;

void main() {
    gl_Position = ToScreen * vec4(Position, 1.0);
    texel = UV0;
}
