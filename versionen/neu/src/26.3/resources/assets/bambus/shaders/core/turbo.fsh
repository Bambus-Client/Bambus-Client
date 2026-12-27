#version 330
#extension GL_ARB_separate_shader_objects : require

// Bambus Turbo: bringt die kleiner gezeichnete Welt auf Fenstergröße.
// Catmull-Rom mit nur fünf Zugriffen (weicher Verlauf, klare Kanten), danach leicht nachschärfen. Das Ergebnis bleibt
// zwischen den gelesenen Farben, damit an Kanten keine hellen oder dunklen Säume entstehen.

uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

const float SCHAERFE = 0.35;

void main() {
    vec2 groesse = vec2(textureSize(InSampler, 0));
    vec2 punkt = texCoord * groesse;
    vec2 mitte = floor(punkt - 0.5) + 0.5;
    vec2 f = punkt - mitte;

    vec2 w0 = f * (-0.5 + f * (1.0 - 0.5 * f));
    vec2 w1 = 1.0 + f * f * (-2.5 + 1.5 * f);
    vec2 w2 = f * (0.5 + f * (2.0 - 1.5 * f));
    vec2 w3 = f * f * (-0.5 + 0.5 * f);
    vec2 w12 = w1 + w2;

    vec2 t0 = (mitte - 1.0) / groesse;
    vec2 t12 = (mitte + w2 / w12) / groesse;
    vec2 t3 = (mitte + 2.0) / groesse;

    vec3 oben = texture(InSampler, vec2(t12.x, t0.y)).rgb;
    vec3 links = texture(InSampler, vec2(t0.x, t12.y)).rgb;
    vec3 innen = texture(InSampler, t12).rgb;
    vec3 rechts = texture(InSampler, vec2(t3.x, t12.y)).rgb;
    vec3 unten = texture(InSampler, vec2(t12.x, t3.y)).rgb;

    float gOben = w12.x * w0.y, gLinks = w0.x * w12.y, gInnen = w12.x * w12.y, gRechts = w3.x * w12.y, gUnten = w12.x * w3.y;
    vec3 farbe = (oben * gOben + links * gLinks + innen * gInnen + rechts * gRechts + unten * gUnten)
            / (gOben + gLinks + gInnen + gRechts + gUnten);
    farbe += (farbe - (oben + links + rechts + unten) * 0.25) * SCHAERFE;

    vec3 dunkel = min(innen, min(min(oben, unten), min(links, rechts)));
    vec3 hell = max(innen, max(max(oben, unten), max(links, rechts)));
    fragColor = vec4(clamp(farbe, dunkel, hell), 1.0);
}
