// Which drawing step turns black? See hp_look.cpp.
#pragma once
struct ID3D11DeviceContext;
extern "C" {
  extern volatile int hp_look_on;                 // 1: every step of this picture is looked at
  void hp_look_step(ID3D11DeviceContext* c);      // before other targets are set: what the last step drew, and from which pictures
  void hp_look_black(ID3D11DeviceContext* c, unsigned long n, int black);   // once a picture
}
