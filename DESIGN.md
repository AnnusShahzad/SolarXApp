# SolarX Design Direction

Precision Energy Instrument for local SolaX inverter monitoring.

Dial: ENERGY 2 / RHYTHM 2 / MOTION 1

## Identity

SolarX is a LAN telemetry tool, not a cloud marketing app. The UI should feel like a calibrated field instrument: calm surfaces, crisp hairlines, tabular numbers, and semantic energy colors only where power actually flows.

## Palette

### Light (warm stone)

| Role | Hex | Contrast notes |
|------|-----|----------------|
| Canvas | `#F5F3EE` | Matte page background |
| Elevated surface | `#FFFFFF` | Panels and form fields |
| Tonal surface | `#ECE9E1` | Nested rows, selected chips |
| Hairline border | `#D8D3C8` | 1dp structural edges |
| Ink primary | `#141413` | Body and titles on canvas/surface (≥5.3:1) |
| Ink secondary | `#4A4945` | Supporting labels (≥5.3:1) |
| Ink muted | `#5F5D57` | Hints and meta (≥4.5:1) |
| Primary action | `#1D56B8` | Buttons and selected controls |
| Solar | `#8B4A00` | PV / solar series (≥5.6:1 on canvas; `#C46D00` failed AA) |
| Battery | `#047857` | Battery series |
| Grid | `#1D56B8` | Grid series |
| Alert | `#B91C1C` | Errors and active alarms |

### Dark (deep charcoal)

| Role | Hex | Contrast notes |
|------|-----|----------------|
| Canvas | `#111210` | Matte page background |
| Elevated surface | `#1A1B18` | Panels |
| Tonal surface | `#232420` | Nested rows |
| Hairline border | `#2E302B` | 1dp edges |
| Ink primary | `#F3F2EC` | Titles (≥5.2:1) |
| Ink secondary | `#B8B5AC` | Labels (≥5.2:1) |
| Ink muted | `#949188` | Hints (≥4.5:1) |
| Primary action | `#60A5FA` | Buttons and selected controls |
| Solar | `#F59E0B` | PV series |
| Battery | `#34D399` | Battery series |
| Grid | `#60A5FA` | Grid series |
| Alert | `#F87171` | Errors and active alarms |

## Typography

- Family: Inter (already shipped). Reason: readable instrument UI with strong weight steps; not a “default AI pick”, a continuity choice for existing assets.
- Numeric roles use tabular figures (`tnum`).
- Mono (`FontFamily.Monospace`, 12–13sp) only for IP addresses, serials, firmware, and alarm codes.

## Spacing & radius

- Spacing rhythm: 4 / 8 / 12 / 16 / 24 / 32 dp.
- Radius: 4 (chips), 8 (controls), 10 (primary button), 12 (panels), 16 (flow tiles). No pill-everything.

## Motion

MOTION 1: comet pulses and micro-press feedback only. When animator duration scale is 0, show a static directional indicator instead of looping motion.

## Screen rhythm

| Screen | Focal point | Composition |
|--------|-------------|-------------|
| Login | Connect form | Left-aligned editorial header + one flat panel |
| Home | Energy flow diamond | Header summary → diamond → yield ledger |
| History | Chart / alarm list | Segmented control → ledger → one working surface |
| Details | Subsystem hero value | Labeled sections, jump-to from Home nodes |
| Settings | Monitoring controls | Flat instrument groups + Appearance |

## Decision rationales (R-31)

1. **Flat matte canvas over sky gradient** — removes decorative atmosphere that competed with live power readings.
2. **Hairline panels over frosted glass + heavy shadow** — elevation comes from border and surface tone, not float.
3. **No colored left stripe on section cards** — hierarchy comes from section label + hero value, not a decorator bar.
4. **Yield ledger instead of nested yield cards** — one frame, two columns; avoids card-in-card nesting.
5. **Signed grid/battery charts** — import/export and charge/discharge must be visible, not abs()-flattened.
6. **ThemeMode System/Light/Dark** — owners use the app in plant rooms and daylight; both themes must be first-class.
7. **48dp minimum targets** — Android touch guidance; chips and icon buttons expand hit area.
8. **Per-node TalkBack on the diamond** — each tile is a real control that opens telemetry.
9. **Plain-language alarms** — no raw protocol strings in the UI.
10. **Inter + mono for codes** — keep Inter for reading; reserve mono for machine identifiers.
