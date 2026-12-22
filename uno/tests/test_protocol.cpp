#include <cassert>
#include <cstdio>
#include <cstring>

#include "../armadrillo_uno/protocol.h"

using namespace armadrillo;

static void feed(LineBuffer& buffer, const char* text, int* lines, char out[][LINE_MAX]) {
  for (const char* p = text; *p; p++) {
    if (buffer.push(*p)) {
      strcpy(out[*lines], buffer.line());
      (*lines)++;
    }
  }
}

int main() {
  Command c = parseLine("M 102 -102");
  assert(c.kind == DRIVE && c.left == 102 && c.right == -102);
  c = parseLine("M 999 -999");
  assert(c.kind == DRIVE && c.left == 255 && c.right == -255);
  c = parseLine("M  +5   -7 ");
  assert(c.kind == DRIVE && c.left == 5 && c.right == -7);
  assert(parseLine("S").kind == STOP);
  assert(parseLine("").kind == NONE);
  assert(parseLine("M 5").kind == BAD);
  assert(parseLine("M a b").kind == BAD);
  assert(parseLine("M 1 2 3").kind == BAD);
  assert(parseLine("MM 1 2").kind == BAD);
  assert(parseLine("STOP").kind == BAD);
  assert(parseLine("M 99999999999 1").left == 255);

  LineBuffer buffer;
  char lines[4][LINE_MAX];
  int count = 0;
  feed(buffer, "M 1 2\r\nS\n", &count, lines);
  assert(count == 2 && strcmp(lines[0], "M 1 2") == 0 && strcmp(lines[1], "S") == 0);

  count = 0;
  feed(buffer, "M 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18\nS\n", &count, lines);
  assert(count == 1 && strcmp(lines[0], "S") == 0);  // the long line is dropped whole

  assert(!watchdogExpired(1000, 1000));
  assert(!watchdogExpired(1249, 1000));
  assert(watchdogExpired(1250, 1000));
  assert(!watchdogExpired(5, 0xFFFFFFF0u));   // millis() wrapped, 21 ms later
  assert(watchdogExpired(300, 0xFFFFFFF0u));  // 316 ms later

  std::puts("uno protocol tests passed");
  return 0;
}
