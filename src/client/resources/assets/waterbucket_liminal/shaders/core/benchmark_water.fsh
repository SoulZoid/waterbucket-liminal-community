#version 150

#moj_import <minecraft:fog.glsl>

in vec4 surfaceColor;
in vec2 surfacePosition;
in vec3 relativePosition;
in float vertexDistance;

uniform vec4 ColorModulator;
uniform float GameTime;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;

out vec4 fragColor;

void main() {
    float t = GameTime * 1200.0;
    float bend = sin(dot(surfacePosition, vec2(2.7, -3.7)) + t * 0.57);
    float first = sin(dot(surfacePosition, vec2(9.3, 17.7)) + t * 1.36 + 1.7 * bend);
    float second = sin(dot(surfacePosition, vec2(-19.7, 9.1)) - t * 1.68 + first * 1.13);
    float involution = sin(dot(surfacePosition, vec2(3.1, -5.4)) + t * 0.68);
    float ripple = first * 0.028 + second * 0.019 + involution * 0.014;
    vec4 water = surfaceColor * ColorModulator;
    water.rgb = clamp(water.rgb * (0.98 + ripple * 0.9), 0.0, 1.0);
    water.a = clamp(water.a + ripple * 0.17, 0.0, 0.97);
    // Intersect the rippled viewing ray with the actual fluorescent fixture plane.
    if (surfacePosition.y < 27.0 && relativePosition.y < -0.05) {
        vec2 slopes = relativePosition.xz / -relativePosition.y;
        vec2 normalRipple = vec2(first * 0.042 + second * .017, second * .029 + involution * .023);
        vec2 hit = surfacePosition + (slopes + normalRipple * 2.0) * 2.425;
        float lampZ = round((hit.y - 2.5) * 0.25) * 4.0 + 2.5;
        float left = 1.9 * sin(lampZ * 3.14159265 / 27.0);
        float gap = min(abs(hit.x - left - 0.62), abs(hit.x - left - 6.18));
        float width = clamp(fwidth(hit.x) * 0.68, 0.022, 0.18);
        float lengthEdge = clamp(fwidth(hit.y) * 0.7, 0.03, 0.24);
        float shape = (1.0 - smoothstep(.13 - width, .19 + width, gap))
                    * (1.0 - smoothstep(.57 - lengthEdge, .77 + lengthEdge, abs(hit.y - lampZ)));
        float fresnel = 1.0 - clamp(-relativePosition.y / length(relativePosition), 0.0, 1.0);
        float shimmer = 0.76 + 0.24 * sin(dot(surfacePosition, vec2(37.4,-28.1)) + t * 2.1 + bend);
        if (lampZ >= 2.5 && lampZ <= 22.5) {
            float light = shape * shimmer * mix(.58, .96, fresnel);
            vec3 fixture = lampZ < 14.0 ? vec3(1.0, .62, .91) : vec3(.85, 1.0, .96);
            water.rgb = mix(water.rgb, fixture, light);
            water.a = max(water.a, light * .86);
        }
    }
    fragColor = linear_fog(water, vertexDistance, FogStart, FogEnd, FogColor);
}
