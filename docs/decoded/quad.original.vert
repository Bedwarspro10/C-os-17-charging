#version 300 es
in vec4 a_position;
in vec2 a_texCoord;
out vec2 v_texCoord;
uniform mat4 u_projectionView;
uniform mat4 u_view;
uniform mat4 u_model;
// @Vec2(iResolution,0.1)=[100,100]
uniform float iResolution;
void main() {
    // gl_Position = u_projectionView * u_view  * u_model *  a_position;
    gl_Position = a_position;
    v_texCoord = a_texCoord;
}

