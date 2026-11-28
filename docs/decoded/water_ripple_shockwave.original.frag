#version 300 es
precision highp float;

#define RIPPLES_TIME 3.
// Pi constant
#define PI 3.1415926538
//standar deviation of gaussian
#define STD 75.0
//offset scaling factor
#define OFFSET_SCALE 200.0
//refraction coefficient
#define REFRACTION_COEFFICIENT 1.0/1.333

// @Range(sys_effect,0,1080,1)=105
uniform float sys_effect;
// @Range(sys_parameter_id,0,1,1)=0
uniform float sys_parameter_id;
// @Range(sys_action,0,1080,1)=16
uniform float sys_action;
// @Range(sys_parameter,0,1080,1)=0
uniform float sys_parameter;

// @Texture(background, ignore)=[1,1,0,0]
uniform sampler2D u_input;                                                      
// @Range(iTime,0,100,0.01)=0.1
uniform float u_time;
// @Vec2(u_resolution,0.1)=[100,100]
uniform vec2 u_resolution;
// @Range(u_density,1,10,0.1)=1.0
uniform float u_density;
// @Vec2(uRippleSource,0.1)=[0.5,0.5]
uniform vec2 uRippleSource;
// @Range(uMinRadius,0,1080,2)=200
uniform float uMinRadius;
// @Range(uRadius,0,1080,2)=400
uniform float uRadius;
// @Range(uAmplitude,0,1080,2)=50
uniform float uAmplitude;
// @Range(uRipples,0,64,2)=5
uniform float uRipples;
// @Range(uFadingFactor,0,128,2)=75
uniform float uFadingFactor;
// @Range(uFadingFactor2,0,0.1,0.00001)=0.03
uniform float uFadingFactor2;
// @Range(uOffset,0,32, 2)=2
uniform float uOffset;
// @Range(uColorFullAlpha,0,1, 0.01)=1.0
uniform float uColorFullAlpha;
// @Range(uRotateSpeed,0,100, 2)=60
uniform float uRotateSpeed;
// @Range(uAngleS,0,90, 0.01)=20
uniform float uAngleS;
// @Range(uAngleE,0,90, 0.01)=40
uniform float uAngleE;

float square(float value) {
    return value * value;
}

float rippleGradient(float x) {
    float amplitude = uAmplitude * u_density;
    float ripples = uRipples * u_density;
    float fadingFactor = uFadingFactor * u_density;
    return (amplitude / ripples * exp(-square(x / ripples) / fadingFactor) * (sin(x / ripples)
    - 2.0 * x / square(ripples * STD) * cos(x / ripples)) / ripples);
}

mat2 rotate2d(float angle) {
    float radian = 3.14 * angle / 180.0;
    return mat2(cos(radian), -sin(radian),
                sin(radian), cos(radian));
}

in vec2 v_texCoord;
out vec4 fragColor;

void main() {
    float time = mod(u_time, RIPPLES_TIME);
    //derivative of the surface
    vec2 partial_derivative = vec2(0.0);

    //pixel position of droplet in the screen
    //手机上Y方向和编辑器上的相反，反转下
    vec2 source = vec2(uRippleSource.x, 1.0 - uRippleSource.y) * u_resolution;

    //uMinRadius of ripple
    // float r = mix(0.0, uMaxRadius, uProgress);

    float r = uRadius * u_density;

    //conversion derivative to normal angle
    vec2 radial_direction = gl_FragCoord.xy - source;
    //distance from droplet center
    float dist = length(radial_direction);
    float minRadius = uMinRadius * u_density;
    float appear = smoothstep(minRadius - 50.0, minRadius, dist);
    //proportions
    vec2 p = normalize(radial_direction);

    //function value;
    float x = dist - r;
    float offset = uOffset * u_density;
    vec3 col = vec3(rippleGradient(x - offset), rippleGradient(x), rippleGradient(x + offset)) * appear;

    // height of the water being uAmplitude*cos(x/SCALE)*exp(-pow(x/SCALE,2.0)/S) this is the derivative.
    // THe function is a product between a cosine function and a gaussian times a fading factor.
    partial_derivative = appear * p * rippleGradient(x) / (square(r * uFadingFactor2) + 1.0);

    vec3 normal = vec3(-partial_derivative.x, 1.0, -partial_derivative.y);
    vec3 eye = vec3(0.0, -1.0, 0.0);

    float c1 = dot(normal, eye);
    float c2 = sqrt(1.0 - square(REFRACTION_COEFFICIENT) * (1.0 - square(c1)));

    vec2 buv = gl_FragCoord.xy - u_resolution.xy * 0.5;
    buv = abs(buv * rotate2d(u_time * uRotateSpeed));
    float angle = degrees(atan(buv.y/buv.x));
    float mask = smoothstep(uAngleS, uAngleE, angle);
    //computing the refraction
    vec3 refracted = REFRACTION_COEFFICIENT * eye + (REFRACTION_COEFFICIENT * c1 - c2) * normal;
    vec2 originalUV = gl_FragCoord.xy / u_resolution;
    vec2 uv = originalUV + refracted.xz * mask;
    fragColor = texture(u_input, uv) + vec4(col * uColorFullAlpha, 1.0) * mask;
}
