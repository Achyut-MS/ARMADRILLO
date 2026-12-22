// Pi -> UNO command parsing and the watchdog. Pure C++ so it is tested on a PC
// (uno/tests/run_tests.sh); the Arduino sketch includes it unchanged.
//
//   M <left> <right>   motor speeds, integers -255..255
//   S                  stop
#pragma once

#include <stdint.h>

namespace armadrillo {

const int FULL_SCALE = 255;
const uint32_t WATCHDOG_MS = 250;
const int LINE_MAX = 32;

enum Kind { NONE, DRIVE, STOP, BAD };

struct Command {
  Kind kind;
  int left;
  int right;
};

// Reads an optionally signed integer. Returns false when there is none.
inline bool readInt(const char*& p, long& out) {
  while (*p == ' ') p++;
  bool negative = false;
  if (*p == '-' || *p == '+') {
    negative = (*p == '-');
    p++;
  }
  if (*p < '0' || *p > '9') return false;
  long value = 0;
  while (*p >= '0' && *p <= '9') {
    if (value < 100000) value = value * 10 + (*p - '0');
    p++;
  }
  out = negative ? -value : value;
  return true;
}

inline int clampSpeed(long value) {
  if (value > FULL_SCALE) return FULL_SCALE;
  if (value < -FULL_SCALE) return -FULL_SCALE;
  return (int)value;
}

inline Command parseLine(const char* line) {
  Command none = {NONE, 0, 0};
  Command bad = {BAD, 0, 0};
  while (*line == ' ') line++;
  if (*line == '\0') return none;
  if (line[0] == 'S' && (line[1] == '\0' || line[1] == ' ')) {
    Command stop = {STOP, 0, 0};
    return stop;
  }
  if (line[0] == 'M' && line[1] == ' ') {
    const char* p = line + 1;
    long left, right;
    if (!readInt(p, left) || !readInt(p, right)) return bad;
    while (*p == ' ') p++;
    if (*p != '\0') return bad;
    Command drive = {DRIVE, clampSpeed(left), clampSpeed(right)};
    return drive;
  }
  return bad;
}

// Collects bytes into lines. A line longer than LINE_MAX is dropped whole.
class LineBuffer {
 public:
  // Returns true when a complete line is ready in line().
  bool push(char c) {
    if (c == '\r') return false;
    if (c == '\n') {
      bool ok = !overflow_;
      buffer_[ok ? length_ : 0] = '\0';
      length_ = 0;
      overflow_ = false;
      return ok;
    }
    if (length_ < LINE_MAX - 1) {
      buffer_[length_++] = c;
    } else {
      overflow_ = true;
    }
    return false;
  }
  const char* line() const { return buffer_; }

 private:
  char buffer_[LINE_MAX];
  int length_ = 0;
  bool overflow_ = false;
};

// True when the last command is too old. Unsigned arithmetic survives millis() wrap.
inline bool watchdogExpired(uint32_t now, uint32_t lastCommand) {
  return (uint32_t)(now - lastCommand) >= WATCHDOG_MS;
}

}  // namespace armadrillo
