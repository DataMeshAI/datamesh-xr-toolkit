// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

// The highlight round an entity: a rounded outline, solid or dashed, with an optional glow (two wider, fainter strokes
// under the line). Sizes in metres on the quad; the node sizes them from angles seen from the eye. Every stroke is
// centred on the same rectangle, inset by half the widest one (the node makes the quad that much larger than the
// entity's frame, so the rectangle is the frame), so the glow spreads evenly on both sides of the line.
shader_type spatial;
render_mode unshaded, shadows_disabled, cull_disabled, depth_draw_never;

uniform vec2 size = vec2(0.5, 0.5);
uniform float radius = 0.02;
uniform float stroke = 0.005;
uniform bool glow = false;
// The glow's widest stroke: four lines, or less on a small frame (the node decides).
uniform float widest = 0.02;
uniform bool dashed = false;
uniform float dash_on = 0.025;
uniform float dash_off = 0.0175;
uniform vec4 color : source_color = vec4(0.55, 0.8, 1.0, 1.0);

// Coverage of a stroke of width w centred where the distance d is 0.
float band(float d, float w, float aa) {
	return 1.0 - smoothstep(w * 0.5 - aa, w * 0.5 + aa, abs(d));
}

void fragment() {
	float w = glow ? widest : stroke;
	vec2 half_size = max(size * 0.5 - w * 0.5, vec2(1e-4));
	float r = min(radius, min(half_size.x, half_size.y));
	vec2 p = (UV - 0.5) * size;
	vec2 q = abs(p) - half_size + r;
	float d = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
	float aa = max(fwidth(d), 1e-5);
	float a = band(d, stroke, aa);
	if (glow) {
		a = 1.0 - (1.0 - a) * (1.0 - 0.25 * band(d, stroke + (w - stroke) * 0.5, aa)) * (1.0 - 0.12 * band(d, w, aa));
	}
	if (dashed) {
		// The distance along the edge: x on the top and bottom, y on the sides, the arc length in a corner. Each
		// quadrant is mirrored, so the pattern is symmetric; dashes may meet unevenly where the pieces join.
		vec2 ap = abs(p);
		float s;
		if (q.x > 0.0 && q.y > 0.0) {
			s = (half_size.x - r) + atan(q.x, q.y) * r;
		} else if (q.y > q.x) {
			s = ap.x;
		} else {
			s = (half_size.x - r) + 1.5707963 * r + (half_size.y - r - ap.y);
		}
		if (mod(s, dash_on + dash_off) > dash_on) a = 0.0;
	}
	ALBEDO = color.rgb;
	ALPHA = color.a * a;
}
