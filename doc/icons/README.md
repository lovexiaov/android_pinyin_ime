# IMELite icon set

Design spec and approved mockup: [`doc/icon-redesign.html`](../icon-redesign.html).

## Source files

- `ui-icons.svg` — 24×24 line icons (2px round-cap / round-join strokes).
  Exported per density to `res/drawable-*dpi/*.png`; PNGs are authoritative
  at runtime because the app supports API 19+.
- `app-icon.svg` — 512×512 legacy launcher icon source (blue gradient rounded
  square, white speech bubble with 「拼」, amber `#FFC857` dot). Exported to
  `res/drawable-*dpi/app_icon.png` and `res/mipmap-*dpi/ic_launcher.png`.
- `app-icon-foreground.svg` — 108dp adaptive-icon foreground layer. Exported to
  `res/mipmap-*dpi/ic_launcher_foreground.png`; the background gradient layer is
  exported to `res/mipmap-*dpi/ic_launcher_background.png` and wired up in
  `res/mipmap-anydpi-v26/ic_launcher.xml`.
- Status-bar badges (`ime_pinyin`, `ime_en`) are exported at 24dp to
  `res/drawable-*dpi/`.

The app-icon sources contain SVG `<text>` for 「拼」, so rasterized PNG exports
are committed and used by the build; no font is needed at runtime. If the
master SVG is edited, re-export the PNGs with a font that has a bold Chinese
glyph (e.g. PingFang SC `800`).

## Palette and sizes

| Use | Colour | Size |
| --- | --- | --- |
| Quick bar / navigation | `#4B5565` | 20dp |
| Key glyphs | `#1E2430` | 24dp |
| Active accent (Shift on, smiley toggle) | `#2563EB` | 24dp |
| Accent-key inverse glyphs | `#FFFFFF` | 24dp |
| Popup glyphs | `#0F172A` | 24dp |

Densities exported: mdpi (1x), hdpi (1.5x), xhdpi (2x), xxhdpi (3x), xxxhdpi (4x).
