# Mapping / CG Pillar

> [!WARNING]
> **SUPERSEDED SPECIFICATION**: Per `Mapping Split.docx` (Revision 2, Section 1), all 3D tube visualization (`TubeGeometry`, Three.js extrusion) described in this document is obsolete and has been superseded by a 2D top-down map rendered in a dedicated native Android mobile operator application. See [`docs/superpowers/specs/2026-09-21-person2-mobile-app-design.md`](superpowers/specs/2026-09-21-person2-mobile-app-design.md) for the active specification.

## What was rejected

- **Full 3D reconstruction / photogrammetry** — the original higher-effort plan, explicitly dropped per the team's request.
- **Flat 2D top-down line map** — technically simpler, but later adopted in an upgraded hardware-accelerated Android 2D HUD specification (see revision note above).

## Locked approach

Extrude the recorded travel path into a **3D tube** (e.g. Three.js `TubeGeometry` along the path spline), with hazard markers rendered as 3D pins along it.

This uses the same underlying path data a flat map would, but renders with real depth and reads as a genuine CG deliverable rather than a plotted line.

## Position data source

No GPS underground. Position is estimated via **dead reckoning**:

- Track/wheel encoder ticks → distance
- IMU → heading
- Integrated over time to produce a path

## Known limitation (state this honestly in the report)

Dead-reckoning error compounds over distance and turns. There's no visual-SLAM fallback, since pipe interiors are too featureless for camera-based correction.

This works for a short, mostly-straight demo run. It does **not** claim to accurately map long or winding real sewer networks — say this explicitly rather than letting the demo imply otherwise.

## Drift mitigation

A manual **"landmark" button** on the controller, pressed by the operator at known reference points (a marked manhole, a tape mark on the demo pipe), resets accumulated drift for the length of a bounded demo.
