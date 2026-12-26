# Themes

The toolkit's components read an `XrTheme` (colour, shape and button tokens) from `LocalXrTheme`. Set it with
`XrThemeProvider`:

```kotlin
XrThemeProvider(XrThemes.HighContrast) { HandMenu(commands, visuals) }
```

## Presets

| Preset | Display | Look | When to use |
|---|---|---|---|
| `XrThemes.Additive` (default) | Optical see-through | Near-black translucent fills, 1.5 dp luminous edge, bright text, one pale accent | Additive displays, where black is transparent and light is the ink |
| `XrThemes.Mrtk3Style` | Optical see-through | MRTK3's slate-and-button look, kept dark so it does not fog; the pressed face sinks | Apps that want the MRTK3 look |
| `XrThemes.HighContrast` | Any | Opaque black plates and button faces, white text, solid white 2.5 dp edge, button outlines twice as thick, bright cyan accent | Low vision, very bright surroundings, or a user setting |
| `XrThemes.Passthrough` | Video see-through | Dark blue-grey plates at 94 %, hairline edges, every button on its own plate | Passthrough headsets, where black is black and a camera feed is behind the panels |

`XrThemes.all` lists them. The sample's Themes tab shows each preset on black, on grey and over a stand-in room;
`ThemesShotTest` renders one image per preset (`theme-<name>.png`).

| High contrast, on black | Passthrough, over a stand-in room |
|---|---|
| ![High contrast](images/theme-high-contrast.png) | ![Passthrough](images/theme-passthrough.png) |

The gallery's captions are drawn straight onto the backdrop. In the Passthrough preset they sit on the caption scrim
(`Modifier.xrScrim`, below), which keeps them readable over most of the room; over the bright window they are still
weaker than text on a plate.

### Captions over the camera feed

Secondary text with no plate under it (a caption, a hint, a label beside a floating control) has nothing between it and
the camera feed. No text tone fixes that over a mid-grey wall: even white on `#808080` is only 3.9:1. `XrColors.scrim`
is a translucent plate drawn behind such text by `Modifier.xrScrim(colors)`. It reaches a few dp past the text, does
not change the layout, and draws nothing when the scrim is transparent, so apply it in shared code without checking
the theme:

```kotlin
val c = LocalXrTheme.current.colors
Text(hint, Modifier.xrScrim(c), style = XrType.Meta, color = c.meta)
```

Passthrough's scrim is its plate colour at 72 % (the plate itself is 94 %), so the room still shows around the text.
The other presets leave it transparent: on an additive display black is transparent anyway.

Why a separate passthrough preset: the Additive preset's fills are 78 % near-black, which an additive display shows
as nearly transparent. On a passthrough display the same fill is a real dark plate, but a translucent one: a bright
window behind it shows through and text loses contrast. Passthrough uses more opaque plates, puts a plate under
every button face (`XrColors.buttonBase`), and replaces the luminous edge with a hairline, as the plate itself is
visible.

## Contrast

`contrastRatio(foreground, background, behind)` gives the WCAG 2 ratio after compositing translucent colours over
`behind`. `ThemeContrastTest` measures every preset and enforces the targets below. WCAG AA asks 4.5:1 for body text,
AAA 7:1.

| Preset, behind | textHi | text | meta | accent | fail | FILLED | TONAL | TEXT | DANGER |
|---|---|---|---|---|---|---|---|---|---|
| High contrast, any background | 21.0 | 18.8 | 14.9 | 14.1 | 8.4 | 10.8 | 14.7 | 14.9 | 7.4 |
| Passthrough, white feed | 12.3 | 10.0 | 6.7 | 8.0 | 6.2 | 5.5 | 7.3 | 6.7 | 4.9 |
| Passthrough, grey feed | 13.5 | 11.0 | 7.4 | 8.8 | 6.8 | 6.1 | 8.0 | 7.4 | 5.5 |
| Passthrough, black feed | 14.9 | 12.1 | 8.1 | 9.7 | 7.4 | 6.6 | 8.7 | 7.9 | 5.9 |
| Additive, black | 17.6 | 14.3 | 9.6 | 11.4 | 7.1 | 8.5 | 12.8 | 9.6 | 6.2 |
| MRTK3-style, black | 17.2 | 14.0 | 9.4 | 10.0 | 6.9 | 7.6 | 11.3 | 9.4 | 6.0 |

Text columns are on the panel; button columns are the label on its face (on the backplate; for Passthrough the
lower of on the backplate and floating alone). High contrast is AAA over black, grey and white, as its plates and
faces are opaque; Passthrough is AA or better over any feed. `CommandDock` / `Dock` / `DockButton` follow the theme
too (backplate, button looks and shapes); under the default Additive preset they look exactly as before. Additive and MRTK3-style are meant to be seen over black; over a white wall they drop to about 4.9:1 for
`meta`, which is why they are not offered for passthrough. Disabled controls (38 % or 50 % opacity) are exempt in
WCAG and are not measured. On an additive display the real contrast also depends on the room's brightness, which no
number here captures: judge on the device.

Passthrough captions on the caption scrim (no plate under them), as `ThemeContrastTest` measures them. AA is enforced
over a grey and a black feed; the white row is for reference.

| Passthrough caption on the scrim, behind | textHi | text | meta | accent | pass | warn | fail |
|---|---|---|---|---|---|---|---|
| Grey feed | 10.0 | 8.2 | 5.5 | 6.5 | 6.3 | 6.8 | 5.0 |
| Black feed | 16.0 | 13.0 | 8.7 | 10.4 | 10.0 | 10.8 | 8.0 |
| White feed (reference) | 5.8 | 4.7 | 3.2 | 3.8 | 3.6 | 3.9 | 2.9 |

Over a white wall a subtle scrim is not enough for secondary text: put anything longer than a short caption on a
plate (`XrSlate`, `Modifier.xrGlass`). `faint` is for idle indicators (page dots, idle segments), not text.

## Your own theme

Small changes: copy a preset.

```kotlin
val brand = XrThemes.Additive.withAccent(Color(0xFFFFB86B), name = "brand")     // accent, glow and pressed tint follow
val roomy = XrThemes.Passthrough.copy(button = XrThemes.Passthrough.button.copy(size = 112.dp))
val calm = XrThemes.Additive.copy(colors = XrThemes.Additive.colors.copy(panel = Color(0xCC0A0D11)))
```

A full theme: build `XrTheme(name, XrColors(...), XrShapes(...), XrButtonTokens(...))`. The newer token fields have
defaults: `XrColors.tonalFill` (the TONAL face, defaults to `edgeLow`), `XrColors.buttonBase` (a plate under every
face, transparent by default), `XrColors.scrim` (behind captions with no plate, transparent by default),
`XrShapes.edgeWidth` (1.5 dp) and `XrButtonTokens.edgeScale` (1). Note that
`colors.copy(edgeLow = ...)` does not move `tonalFill` along; set both if you want them to match.

Checks before shipping a theme:

- Text on its fill at 4.5:1 or better (`contrastRatio`), measured over black for additive displays and over white for
  passthrough.
- On additive displays no light blocks with dark text (they glare, and dark text reads as a hole), and no grey below
  about `#6F7C8A` for anything that must be read.
- Labels stay at 14 sp or more; the components wrap them rather than shrink.

`AdditiveColors.scheme` is a Material 3 dark scheme matching the Additive preset, for Material components inside XR
panels.
