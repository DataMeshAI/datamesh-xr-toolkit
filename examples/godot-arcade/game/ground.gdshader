// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0
//
// The floor drawn when the room is not passthrough: soft tiles of slightly varied green, thin seams that fade out with
// distance (so they never shimmer), and a lighter play area around the rings. No textures; a few multiplies per pixel.
shader_type spatial;
render_mode cull_back;

uniform vec3 base_color : source_color = vec3(0.38, 0.47, 0.35);
uniform vec3 seam_color : source_color = vec3(0.27, 0.34, 0.26);
uniform vec3 play_color : source_color = vec3(0.47, 0.55, 0.43);
uniform float tile_m = 1.0;
uniform vec2 play_centre = vec2(0.0, -2.4);
uniform float play_radius_m = 1.9;

varying vec3 world_pos;

float hash(vec2 p) {
	return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
}

void vertex() {
	world_pos = (MODEL_MATRIX * vec4(VERTEX, 1.0)).xyz;
}

void fragment() {
	vec2 p = world_pos.xz / tile_m;
	vec2 cell = floor(p);
	// Each tile a little lighter or darker.
	vec3 col = base_color * (0.93 + 0.14 * hash(cell));
	// A lighter round play area under the rings, with a soft edge.
	float d = length(world_pos.xz - play_centre);
	col = mix(play_color * (0.96 + 0.08 * hash(cell)), col, smoothstep(play_radius_m - 0.25, play_radius_m + 0.25, d));
	// Seams, faded out with their screen size.
	vec2 f = abs(fract(p) - 0.5);
	vec2 w = fwidth(p);
	float seam = max(smoothstep(0.5 - w.x * 1.5, 0.5, f.x), smoothstep(0.5 - w.y * 1.5, 0.5, f.y));
	seam *= 1.0 - smoothstep(0.08, 0.25, max(w.x, w.y));
	ALBEDO = mix(col, seam_color, seam * 0.35);
	ROUGHNESS = 0.95;
	SPECULAR = 0.2;
}
