#version 150

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in vec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out float coneDist;
out vec2 texCoord0;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    // measured from the lens and not along its axis, since the decal compares this with its own length(worldRel - ProjectorEye)
    coneDist = length((ModelViewMat * vec4(Position, 1.0)).xyz);
    texCoord0 = UV0;
}
