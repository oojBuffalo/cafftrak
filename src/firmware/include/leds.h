#ifndef CAFFTRAK_LEDS_H
#define CAFFTRAK_LEDS_H

#include "config.h"

void leds_init();                                                              // FastLED.addLeds(), set brightness
void leds_update();                                                            // called at 50 Hz; runs state machine
void leds_set_profile_color(uint32_t rgb);                                     // update tracking color
void leds_trigger_sip_flash();                                                 // queue SIP_FLASH transient
void leds_trigger_profile_switch(uint32_t rgb);                                // queue PROF_SWITCH transient
void leds_trigger_tare_confirm();                                              // queue TARE_CONFIRM transient
void leds_trigger_caffeine_warning();                                          // activate fast pulse overlay
void leds_trigger_error();                                                     // activate ERROR state
void leds_clear_error();                                                       // return to previous base state
void leds_set_custom(uint8_t mode, uint8_t r, uint8_t g, uint8_t b, uint8_t bright);  // BLE LED command
void leds_set_base_state(LedBaseState state);                                  // BLE_DISCON, IDLE, TRACKING, CUSTOM
void leds_set_calibration_mode(bool on);                                       // solid yellow when true

#endif // CAFFTRAK_LEDS_H
