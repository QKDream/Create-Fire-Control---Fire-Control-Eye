#version 150

uniform sampler2D DiffuseSampler;

in vec2 texCoord;
out vec4 fragColor;

// 亮度 -> 热色带（黑蓝 -> 紫 -> 红 -> 橙 -> 白），用来把电视画面变成热成像。
vec3 thermal(float heat) {
    if (heat < 0.2) {
        return mix(vec3(0.02, 0.02, 0.08), vec3(0.10, 0.02, 0.30), heat / 0.2);
    } else if (heat < 0.45) {
        return mix(vec3(0.10, 0.02, 0.30), vec3(0.55, 0.05, 0.35), (heat - 0.2) / 0.25);
    } else if (heat < 0.7) {
        return mix(vec3(0.55, 0.05, 0.35), vec3(0.95, 0.35, 0.10), (heat - 0.45) / 0.25);
    }
    return mix(vec3(0.95, 0.35, 0.10), vec3(1.0, 0.98, 0.85), (heat - 0.7) / 0.3);
}

void main() {
    vec3 colour = texture(DiffuseSampler, texCoord).rgb;
    float heat = dot(colour, vec3(0.299, 0.587, 0.114));
    // 高对比：中间亮度压暗、亮部抬亮，再套色带。
    heat = clamp(pow(heat, 1.35) * 1.25, 0.0, 1.0);
    vec3 tinted = thermal(heat);
    // 一点点扫描线，保证看上去是"机器画面"而不是滤镜。
    float scan = 0.94 + 0.06 * sin(texCoord.y * 1080.0);
    fragColor = vec4(tinted * scan, 1.0);
}