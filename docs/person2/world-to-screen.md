# ARMADRILLO Person 2 — World to Screen Transform

## 1. Coordinate Frames Definition

### Robot / World Space $(x_w, y_w)$
* **Origin $(0, 0)$**: Robot initial pose at session start.
* **$+X_w$ (Forward)**: Primary axis of initial travel (points rightward on map).
* **$+Y_w$ (Left / 90° CCW)**: Perpendicular axis pointing to the robot's left (points upward on map).
* **Heading $\theta_w \in [0, 360)^\circ$**: Measured counter-clockwise (CCW) from $+X_w$.
  - $\theta_w = 0^\circ \implies$ Forward ($+X_w$, East)
  - $\theta_w = 90^\circ \implies$ Left ($+Y_w$, North)
  - $\theta_w = 180^\circ \implies$ Backward ($-X_w$, West)
  - $\theta_w = 270^\circ \implies$ Right ($-Y_w$, South)

### Screen Canvas Space $(s_x, s_y)$
* **Origin $(0, 0)$**: Top-left corner of the Android screen/canvas.
* **$+X_s$ (Right)**: Screen pixels increasing to the right.
* **$+Y_s$ (Down)**: Screen pixels increasing downward.
* **Screen Rotation $\phi_s$**: Measured clockwise (CW) from $+X_s$ (standard 2D computer graphics convention).

---

## 2. Why Screen Y is Inverted

In standard Cartesian / top-down 2D surveying frames, $+Y$ represents "North" or "Left of Forward", moving **upward**.
However, in standard 2D UI rendering engines (including Jetpack Compose `Canvas`, Android `Canvas`, HTML5 Canvas):
$$\text{Top of screen} = y = 0, \quad \text{Bottom of screen} = y = H$$

Therefore, as a robot moves forward in world $+Y_w$ (turning left and driving "up"), its on-screen coordinate $s_y$ must **decrease** (move towards 0, the top of the screen).

```text
World Frame (+Y is UP)               Screen Frame (+Y is DOWN)
        +Y (Left/North)                      (0,0) ------> +Xs (Right)
         ^                                     |
         |                                     |
-X <-----+-----> +X (Forward)                  v
         |                                   +Ys (Down)
         v
        -Y (Right/South)
```

---

## 3. Mathematical Equations

Let:
- $(W, H) = (\text{canvasWidthPx}, \text{canvasHeightPx})$
- $(c_{xw}, c_{yw}) = (\text{centerWorldXm}, \text{centerWorldYm})$
- $S = \text{scalePxPerM}$

### 3.1 World to Screen $(x_w, y_w) \to (s_x, s_y)$
$$s_x = \frac{W}{2} + (x_w - c_{xw}) \cdot S$$
$$s_y = \frac{H}{2} - (y_w - c_{yw}) \cdot S$$

### 3.2 Screen to World $(s_x, s_y) \to (x_w, y_w)$ (Tap Hit-Testing)
$$x_w = c_{xw} + \frac{s_x - \frac{W}{2}}{S}$$
$$y_w = c_{yw} - \frac{s_y - \frac{H}{2}}{S}$$

### 3.3 Robot Heading to On-Screen Marker Rotation
Because world angles are positive CCW while screen rotations are positive CW:
$$\phi_s = (((-\theta_w \bmod 360) + 360) \bmod 360)$$

- $\theta_w = 0^\circ \implies \phi_s = 0^\circ$ (pointing right)
- $\theta_w = 90^\circ \implies \phi_s = 270^\circ \equiv -90^\circ$ (pointing straight up)
- $\theta_w = 180^\circ \implies \phi_s = 180^\circ$ (pointing left)
- $\theta_w = 270^\circ \implies \phi_s = 90^\circ$ (pointing straight down)

---

## 4. Invariant Transforms & Dynamic Behaviors

### 4.1 Pinch Focal Invariance
When pinching with focal point $(f_x, f_y)$ on screen:
1. The world coordinate under the finger is calculated prior to scale update: $W_f = \text{screenToWorld}(f_x, f_y)$.
2. After changing scale $S \to S_{new}$, the new world center is adjusted such that $\text{worldToScreen}(W_f) = (f_x, f_y)$ remains exact:
$$c_{xw, new} = x_{wf} - \frac{f_x - \frac{W}{2}}{S_{new}}$$
$$c_{yw, new} = y_{wf} + \frac{f_y - \frac{H}{2}}{S_{new}}$$

### 4.2 Follow Mode & Manual Pan
- When `isFollowingRobot == true`, new robot state packets update $(c_{xw}, c_{yw}) = (x_{\text{robot}}, y_{\text{robot}})$.
- Any manual screen pan $(\Delta s_x, \Delta s_y)$ moves the world center by:
  $$\Delta x_w = -\frac{\Delta s_x}{S}, \quad \Delta y_w = +\frac{\Delta s_y}{S}$$
  and immediately sets `isFollowingRobot = false`.
- Calling `fitToBounds()` (Reset View) centers the path with margin and re-enables `isFollowingRobot = true`.
