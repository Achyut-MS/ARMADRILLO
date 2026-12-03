# ARMADRILLO — Shopping List (Prototype)

Last updated: 2026-12-03. Prices are from robu.in search results and product pages where noted. Re-check stock and price before buying.

---

## A. Already owned

Updated 2026-12-03. "First" = used in the minimum viable product (MVP).

| Item | Qty | Job | Version |
|---|---|---|---|
| Raspberry Pi 5 | 1 | Main computer | First |
| Pi 5 official power supply (5.1 V, 5 A) | 1 | Powers the Pi only | First |
| microSD card | 1 | Operating system | First |
| Raspberry Pi camera module + Pi 5 ribbon cable | 1 | Live video | First |
| MPU-6050 IMU | 1 | Heading | First |
| DC geared motors | 4 | Drive | First |
| Motor drivers (model to confirm) | 2 | Two motors each | First |
| 5 V DC supply, 2 A | 1 | Motor power, light tests only | First |
| DC barrel jack to screw terminal adapter | 1 | Connects the motor supply to wires | First |
| Kill switch | 1 | Cuts motor power | First |
| MQ-4 gas sensor module | 1 | Methane | First |
| Glyph S3 (ESP32-S3) | 1 | Reads the MQ-4, connects to the Pi over USB | First |
| USB data cable | 1 | Glyph to Pi | First |
| 10K resistors | 4 (2 used) | MQ-4 voltage divider | First |
| Breadboard | 1 | Holds the connections | First |
| Jumper wires | 1 set | Wiring | First |
| Android phone (confirm) | 1 | Operator app | First |
| RGB LED module (pins -, R, G, B) | 1 | Status light | Proposed for first |
| Assorted resistors (1E to 1M, includes 220E) | 1 box | 3 x 220E if the LED board has no resistors | With the LED |
| DC geared motor for the drill | 1 | Debris head | Later |

**MVP limits**
- No encoders: distance on the map is estimated from drive commands.
- No MQ-136: H2S is simulated.
- No fuse or motor-input pull-down resistors: keep the tracks off the ground and watch for heat.
- Chassis and drill head: not confirmed as owned.

**Still to confirm:** motor driver model, drill motor voltage, whether the status light is in the first version.

---

## B. Confirmed (checked on robu.in)

| Item | SKU | Qty | Price (incl. GST) | Stock | Link |
|---|---|---|---|---|---|
| DRV8833 2-channel DC motor driver | 699498 | 2 | ₹79 each (₹158) | In stock | https://robu.in/product/drv8833-2-channel-dc-motor-driver-module/ |

---

## C. Still to buy (not yet checked)

None of these are needed for the MVP.

| Item | Qty | Status | Notes |
|---|---|---|---|
| IR optical slotted switch (photointerrupter) | 8 | Not checked | For encoders. 2 per motor. |
| 40-slot encoder disc | 4 | Print in PLA | Not bought — design only |
| MQ-136 H2S gas sensor module | 1 | Not checked | Check onboard load resistor (~20 kΩ spec) |
| ADS1115 16-bit I2C ADC module | 1 | Not checked | For gas and battery readings. The MVP uses the Glyph S3 for the MQ-4 instead |
| White LED, 2 W, with heatsink | 1 | Search open | Check if driver is included |
| Power cable (bench to crawler) | 1 | Not decided | Size depends on length (open item O1) |

---

## D. Upgrade when in stock

| Item | Why | Status |
|---|---|---|
| 5 V DC supply, 8 A (NHP SKU 564860, ₹1,072) | Full motor stall margin | Out of stock |
| 5 V DC supply, 5 A (NHP SKU 1608082, ₹851) | Middle option | Out of stock |
| 5 V DC supply, 10 A | Ideal | Not found on robu.in |

---

## E. Not decided

| Item | Notes |
|---|---|
| Debris head motor and driver | Manually operated. Pick after chassis is designed |
| Chassis materials (PLA, PETG, or ASA) | PLA for prototype. Stronger filament for real build |
| Fasteners, tracks, sprockets | Depends on chassis design |
| Battery | Deferred (decision D18) |
| Pipe for test rig (PVC) | Length and diameter not decided |

---

## F. Prompts used (for re-checking in the browser chat)

**DRV8833 add-to-cart (do not check out):**
```
On robu.in, add 2 units of "DRV8833 2 Channel DC Motor Driver" (SKU 699498) to the cart.
Link: https://robu.in/product/drv8833-2-channel-dc-motor-driver-module/
Do NOT place the order or check out. Stop at the cart.
Then tell me: the cart total incl. GST, and confirm the quantity is 2.
```

**Remaining items search (cart only, do not check out):** see the prompt in chat on 2026-11-30 covering motors, IR slotted switches, MPU-6050, MQ-4, MQ-136, ADS1115, 2 W LED with heatsink, and jumper wires.
