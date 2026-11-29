#version 330 core

uniform sampler2D u_Texture;

in vec2 v_Uv;
in vec4 v_Color;

out vec4 fragColor;

void main() {
    fragColor = texture(u_Texture, v_Uv) * v_Color;
}
