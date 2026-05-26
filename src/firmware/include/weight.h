#ifndef CAFFTRAK_WEIGHT_H
#define CAFFTRAK_WEIGHT_H

#include "config.h"

void  weight_init();                    // HX711 begin, load NVS cal/tare
void  weight_update();                  // called by FreeRTOS task every 100 ms
float weight_get_grams();               // return current filtered weight
bool  weight_is_drink_present();        // return drink_present flag
void  weight_tare();                    // zero offset, save to NVS
void  weight_calibrate(float known_g);  // compute cal_factor from known weight, save
bool  weight_has_error();               // return error_count > MAX

#ifdef DEV_MODE
long weight_get_raw();
long weight_get_raw_avg();
#endif

#endif // CAFFTRAK_WEIGHT_H
