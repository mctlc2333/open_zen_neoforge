#version 330 core

// OpenZen - 2D/GUI coloured geometry (1.21.11 render pipeline era).
// Attributes come from DefaultVertexFormat.POSITION_COLOR:
//   location 0 = Position (vec3, float)
//   location 1 = Color    (vec4, normalised unsigned byte)
layout (location = 0) in vec4 position;
layout (location = 1) in vec4 color;

// Uniform block filled by shit.zen.render.gl.ZenRender each draw call.
layout (std140) uniform ZenMeshData {
    mat4 u_Projection;
    mat4 u_ModelView;
};

out vec4 v_Color;

void main() {
    gl_Position = u_Projection * u_ModelView * position;
    v_Color = color;
}
