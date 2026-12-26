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

(The gallery's captions are drawn straight onto the backdrop, so some are hard to read over the bright window: in an
app, text sits on a plate.)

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
faces are opaque; Passthrough is AA or better over any feed. `CommandDock` / `Dock` / `DockButton` are the exception:
they always draw the Additive look (a fixed dock that existing apps rely on) and do not follow the theme. Additive and MRTK3-style are meant to be seen over black; over a white wall they drop to about 4.9:1 for
`meta`, which is why they are not offered for passthrough. Disabled controls (38 % or 50 % opacity) are exempt in
WCAG and are not measured. On an additive display the real contrast also depends on the room's brightness, which no
number here captures: judge on the device.

## Your own theme

Small changes: copy a preset.

```kotlin
val brand = XrThemes.Additive.withAccent(Color(0xFFFFB86B), name = "brand")     // accent, glow and pressed tint follow
val roomy = XrThemes.Passthrough.copy(button = XrThemes.Passthrough.button.copy(size = 112.dp))
val calm = XrThemes.Additive.copy(colors = XrThemes.Additive.colors.copy(panel = Color(0xCC0A0D11)))
```

A full theme: build `XrTheme(name, XrColors(...), XrShapes(...), XrButtonTokens(...))`. The newer token fields have
defaults: `XrColors.tonalFill` (the TONAL face, defaults to `edgeLow`), `XrColors.buttonBase` (a plate under every
face, transparent by default), `XrShapes.edgeWidth` (1.5 dp) and `XrButtonTokens.edgeScale` (1). Note that
`colors.copy(edgeLow = ...)` does not move `tonalFill` along; set both if you want them to match.

Checks before shipping a theme:

- Text on its fill at 4.5:1 or better (`contrastRatio`), measured over black for additive displays and over white for
  passthrough.
- On additive displays no light blocks with dark text (they glare, and dark text reads as a hole), and no grey below
  about `#6F7C8A` for anything that must be read.
- Labels stay at 14 sp or more; the components wrap them rather than shrink.

`AdditiveColors.scheme` is a Material 3 dark scheme matching the Additive preset, for Material components inside XR
panels.
