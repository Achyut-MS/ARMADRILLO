# Pillar Breakdown — IoT / Threshold Analytics / CG

The system focuses on IoT telemetry, threshold-based gas hazard alerting, and live 2D computer graphics. Every subsystem below earns its place functionally rather than being mechanical novelty.

## IoT — data collection

- Gas sensors: MQ-4 (methane), MQ-136 (H2S)
- Camera (live video feed)
- Track/wheel encoders (distance)
- IMU (heading)

All reporting live data from the crawler to the operator console.

## Telemetry & threshold analysis

1. **Gas-hazard threshold alerting** from clean-air baseline tracking and rise-threshold comparison.
2. **Manual operator confirmation** for auxiliary actuators (if fitted), never autonomous triggering.

Both keep hazard reporting predictable and safety-interlocked on embedded hardware.

## CG — computer graphics

Live 3D tube path map, built from dead-reckoning position data, with hazard markers placed along the path.

> [!IMPORTANT]
> **Revision Note (2026-09-21)**: Per team decision in `Mapping Split.docx` (Revision 2), the 3D tube visualization was replaced by a high-performance 2D top-down map rendered in a dedicated native Android mobile operator application. The team's evaluation argument for the Graphics pillar shifts to hardware-accelerated spatial canvas rendering, dynamic matrix/coordinate transforms, real-time spatial clustering, and safety-critical HUD diagnostics. Confirm formal instructor sign-off on this revised weighting before demo day. See [`docs/superpowers/specs/2026-09-21-person2-mobile-app-design.md`](docs/superpowers/specs/2026-09-21-person2-mobile-app-design.md).

## Why this split works

Each pillar has a subsystem whose absence would be immediately obvious in a demo — gas sensors and encoders for IoT, deterministic threshold alerting and health diagnostics for processing, and the live 2D path map for CG.
