#version 150

// The Tsukuyomi world (like the anime): everything near black, outlined in white, under a red-orange sky.

uniform sampler2D DiffuseSampler;
uniform sampler2D DepthSampler;

in vec2 texCoord;
in vec2 oneTexel;

out vec4 fragColor;

float lum(vec2 uv) {
    return dot(texture(DiffuseSampler, uv).rgb, vec3(0.299, 0.587, 0.114));
}

float dist(vec2 uv) {
    float z = texture(DepthSampler, uv).r * 2.0 - 1.0;
    return (2.0 * 0.05 * 512.0) / (512.0 + 0.05 - z * (512.0 - 0.05));
}

void main() {
    float depth = texture(DepthSampler, texCoord).r;
    if (depth >= 0.99999) {
        vec3 horizon = vec3(0.40, 0.10, 0.03);
        vec3 top = vec3(0.62, 0.27, 0.10);
        fragColor = vec4(mix(horizon, top, smoothstep(0.35, 1.0, texCoord.y)), 1.0);
        return;
    }
    vec2 o = oneTexel * 1.5;
    float tl = lum(texCoord + vec2(-o.x, o.y));
    float t = lum(texCoord + vec2(0.0, o.y));
    float tr = lum(texCoord + vec2(o.x, o.y));
    float l = lum(texCoord + vec2(-o.x, 0.0));
    float r = lum(texCoord + vec2(o.x, 0.0));
    float bl = lum(texCoord + vec2(-o.x, -o.y));
    float b = lum(texCoord + vec2(0.0, -o.y));
    float br = lum(texCoord + vec2(o.x, -o.y));
    float gx = (tr + 2.0 * r + br) - (tl + 2.0 * l + bl);
    float gy = (tl + 2.0 * t + tr) - (bl + 2.0 * b + br);
    float colourEdge = smoothstep(0.25, 0.6, length(vec2(gx, gy)));

    float d = dist(texCoord);
    float dd = abs(dist(texCoord + vec2(o.x, 0.0)) - dist(texCoord - vec2(o.x, 0.0)))
             + abs(dist(texCoord + vec2(0.0, o.y)) - dist(texCoord - vec2(0.0, o.y)));
    float depthEdge = smoothstep(0.06, 0.18, dd / max(d, 0.05));
    // Far away the lines fade, so the distance doesn't turn to white noise.
    float edge = max(colourEdge * 0.7, depthEdge) * (1.0 - smoothstep(40.0, 120.0, d));

    float shade = 0.03 + lum(texCoord) * 0.22;
    vec3 col = mix(vec3(shade), vec3(0.93, 0.92, 0.90), edge);
    // The far ground melts into the sky's red.
    col = mix(col, vec3(0.30, 0.07, 0.02), smoothstep(60.0, 200.0, d) * 0.8);
    fragColor = vec4(col, 1.0);
}
