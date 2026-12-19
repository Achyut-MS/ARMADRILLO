// RGB status light: red = ESTOP or gas alert, white = LED switched on in the app,
// blue = driving, green = ready. Yellow is used only while starting up.
#pragma once

namespace armadrillo {

struct Rgb {
  bool r, g, b;
  bool operator==(const Rgb& o) const { return r == o.r && g == o.g && b == o.b; }
};

inline Rgb statusColor(bool estop, bool gas_alert, bool driving, bool headlamp) {
  if (estop || gas_alert) return {true, false, false};
  if (headlamp) return {true, true, true};
  if (driving) return {false, false, true};
  return {false, true, false};
}

}  // namespace armadrillo
