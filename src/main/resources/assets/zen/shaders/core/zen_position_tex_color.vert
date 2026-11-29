#version 330 core

// OpenZen - textured geometry (fonts, player heads, images).
// DefaultVertexFormat.POSITION_TEX_COLOR:
//   0 = Position (vec3)
//   1 = UV       (vec2)
//   2 = Color    (vec4, normalised unsigned byte)
layout (location = 0) in vec4 position;
layout (location = 1) in vec2 uv;
layout (location = 2) in vec4 color;

layout (std140) uniform ZenMeshData {
    mat4 u_Projection;
    mat4 u_ModelView;
};

out vec2 v_Uv;
out vec4 v_Color;

void main() {
    gl_Position = u_Projection * u_ModelView * position;
    v_Uv = uv;
    v_Color = color;
}
