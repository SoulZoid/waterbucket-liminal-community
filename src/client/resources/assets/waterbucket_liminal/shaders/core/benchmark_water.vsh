#version 150

#moj_import <minecraft:fog.glsl>

in vec3 Position;
in vec4 Color;
in vec2 UV0;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform int FogShape;

out vec4 surfaceColor;
out vec2 surfacePosition;
out vec3 relativePosition;
out float vertexDistance;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    surfaceColor = Color;
    surfacePosition = UV0;
    relativePosition = Position;
    vertexDistance = fog_distance(Position, FogShape);
}
