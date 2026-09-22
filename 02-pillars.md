# Pillar Breakdown — IoT / ML / CG

The course requires roughly equal contribution from IoT, ML, and computer graphics. Every subsystem below is chosen partly to earn its keep against this constraint, not just for mechanical novelty.

## IoT — data collection

- Gas sensors: MQ-4 (methane), MQ-136 (H2S)
- Camera (live video feed)
- Track/wheel encoders (distance)
- IMU (heading)

All reporting live data from the crawler to the operator console.

## ML — processing/analysis

1. **Gas-hazard classification** from sensor + camera fusion.
2. **Debris-vs-not recommendation** for the debris head — operator-confirmed, never automatic.

Both give the ML pillar a real functional role rather than a bolt-on demo model.

## CG — computer graphics

Live 3D tube path map, built from dead-reckoning position data, with hazard markers placed along the path.

This was chosen over two rejected mapping approaches specifically because a flat 2D line map was judged too thin to carry equal weight against the other two pillars, while full 3D reconstruction/photogrammetry was too high-effort for the team's scope. See `03-mapping-cg.md` for the full approach.

## Why this split works

Each pillar has a subsystem whose absence would be immediately obvious in a demo — gas sensors and encoders for IoT, the two classifiers for ML, the live 3D map for CG — rather than one dominant subsystem with the other two pillars represented by minor add-ons.
