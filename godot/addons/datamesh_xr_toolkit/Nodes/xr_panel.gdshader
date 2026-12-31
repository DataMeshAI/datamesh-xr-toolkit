// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

// A rounded panel: fill, a border and an optional left-to-right progress fill (hold-to-confirm). Sizes in metres.
// On optical see-through displays dark colours are nearly transparent, so the outline comes from a bright border.
shader_type spatial;
render_mode unshaded, shadows_disabled, depth_test_disabled, cull_disabled;

uniform vec2 size = vec2(0.1, 0.05);
uniform float radius = 0.01;
uniform float border_width = 0.0015;
uniform float progress = 0.0;
// Fill the progress from the right instead (right-to-left layouts).
uniform bool mirror = false;
uniform vec4 fill : source_color = vec4(0.04, 0.05, 0.07, 0.8);
uniform vec4 border : source_color = vec4(0.55, 0.8, 1.0, 1.0);
uniform vec4 progress_color : source_color = vec4(0.55, 0.8, 1.0, 0.45);
// The whole panel's opacity (a fade in); 1 draws it as it is.
uniform float opacity = 1.0;

void fragment() {
	// Signed distance to a rounded rectangle centred on the quad.
	vec2 q = abs((UV - 0.5) * size) - size * 0.5 + radius;
	float d = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
	float aa = max(fwidth(d), 1e-5);
	vec4 c = (mirror ? 1.0 - UV.x : UV.x) < progress ? progress_color : fill;
	c = mix(c, border, smoothstep(-border_width - aa, -border_width, d));
	ALBEDO = c.rgb;
	ALPHA = c.a * (1.0 - smoothstep(-aa, 0.0, d)) * opacity;
}
