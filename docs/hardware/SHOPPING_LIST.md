# ARMADRILLO — Shopping List (Prototype)

Last updated: 2026-11-30. Prices are from robu.in search results and product pages where noted. Re-check stock and price before buying.

---

## A. Already owned

| Item | Qty | Notes |
|---|---|---|
| Raspberry Pi 5 | 1 | |
| Pi 5 official power supply (5.1 V, 5 A) | 1 | Pi only |
| 5 V DC power box, 2 A | 1 | Motor supply for light tests only |
| 5 V DC gear motor (micro:bit TT style, 200 RPM, 1:48) | 1 (or 4 — confirm) | Need 4 total. Confirm how many are owned |
| Raspberry Pi camera module | 1 | |
| Android phone | 1 | Operator screen (assumed) |

---

## B. Confirmed (checked on robu.in)

| Item | SKU | Qty | Price (incl. GST) | Stock | Link |
|---|---|---|---|---|---|
| DRV8833 2-channel DC motor driver | 699498 | 2 | ₹79 each (₹158) | In stock | https://robu.in/product/drv8833-2-channel-dc-motor-driver-module/ |

---

## C. Still to buy (not yet checked)

| Item | Qty | Status | Notes |
|---|---|---|---|
| 5 V DC gear motor (200 RPM, 1:48) | 3 more (if only 1 owned) | Listing: "Pair 5V 200RPM Microbit TT DC motor 148" (robu.in). Stock/price not checked | Listing page was blocked (403) when fetched. Check manually. Confirm 1:48 ratio. |
| IR optical slotted switch (photointerrupter) | 8 | Not checked | For encoders. 2 per motor. |
| 40-slot encoder disc | 4 | Print in PLA | Not bought — design only |
| MPU-6050 6-axis IMU module | 1 | Not checked | |
| MQ-4 methane gas sensor module | 1 | Not checked | |
| MQ-136 H2S gas sensor module | 1 | Not checked | Check onboard load resistor (~20 kΩ spec) |
| ADS1115 16-bit I2C ADC module | 1 | Not checked | For gas and battery voltage readings |
| White LED, 2 W, with heatsink | 1 | Search open | Check if driver is included |
| Jumper wires (M-F and M-M) | 1 set each | Not checked | |
| Hardwired kill switch (latching, mushroom) | 1 | Not decided | Required before any powered run |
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
