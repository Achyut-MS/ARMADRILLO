// Routes commands to the motors, drill, light switch and landmarks. Port of the
// routing in robot/gateway/server.py. No Arduino includes.
#pragma once
#include "dead_reckoning.h"
#include "motor_safety.h"
#include "protocol.h"

namespace armadrillo {

struct LandmarkEvent {
  bool applied = false;
  const char* id = "";
  double x_m = 0, y_m = 0, correction_m = 0;
};

class Controller {
 public:
  Controller(MotorSafety& motors, Drill& drill, DeadReckoning& loc, LandmarkSequence& landmarks)
      : motors_(motors), drill_(drill), loc_(loc), landmarks_(landmarks) {}

  bool headlamp = false;  // operator's LED switch

  LandmarkEvent handle(const Command& c, uint32_t now_ms) {
    LandmarkEvent event;
    switch (c.type) {
      case Cmd::Estop: motors_.estop(); drill_.off(); break;
      case Cmd::Stop: motors_.stop(); drill_.off(); break;
      case Cmd::Forward: case Cmd::Reverse: case Cmd::Left: case Cmd::Right:
        drill_.off();  // the supply cannot comfortably run both
        motors_.drive(driveName(c.type), now_ms);
        break;
      case Cmd::DrillOn:
        if (motors_.idle() && !motors_.latched()) drill_.on(now_ms);
        break;
      case Cmd::DrillOff: drill_.off(); break;
      case Cmd::LedOn: headlamp = true; break;
      case Cmd::LedOff: headlamp = false; break;
      case Cmd::Motor1On: drill_.off(); motors_.setSingle(0, true, now_ms); break;
      case Cmd::Motor1Off: motors_.setSingle(0, false, now_ms); break;
      case Cmd::Motor2On: drill_.off(); motors_.setSingle(1, true, now_ms); break;
      case Cmd::Motor2Off: motors_.setSingle(1, false, now_ms); break;
      case Cmd::LandmarkSet: {
        const Landmark* lm = landmarks_.select(c.landmark_id);
        if (lm) {
          event.applied = true;
          event.id = lm->id;
          event.x_m = lm->x_m;
          event.y_m = lm->y_m;
          event.correction_m = loc_.applyLandmark(lm->id, lm->x_m, lm->y_m);
        }
        break;
      }
    }
    return event;
  }

  // The client went away: nothing may keep running for it.
  void clientDropped() {
    headlamp = false;
    drill_.off();
    motors_.stop();
  }

 private:
  static const char* driveName(Cmd t) {
    switch (t) {
      case Cmd::Forward: return "FORWARD";
      case Cmd::Reverse: return "REVERSE";
      case Cmd::Left: return "LEFT";
      default: return "RIGHT";
    }
  }
  MotorSafety& motors_;
  Drill& drill_;
  DeadReckoning& loc_;
  LandmarkSequence& landmarks_;
};

}  // namespace armadrillo
