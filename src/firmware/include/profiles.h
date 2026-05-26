#ifndef CAFFTRAK_PROFILES_H
#define CAFFTRAK_PROFILES_H

#include "config.h"

void          profiles_init();                                  // load from NVS
DrinkProfile* profiles_get_active();                            // return &profiles[active_index]
uint8_t       profiles_get_active_index();                      // return active_index
void          profiles_cycle_next();                            // active_index = (active_index+1) % count
void          profiles_set_active(uint8_t idx);                 // set active_index directly (from app)
bool          profiles_match_nfc(uint8_t* uid, uint8_t len);   // find matching profile; set active
void          profiles_sync(const char* json);                  // deserialize JSON, update array, save NVS
void          profiles_reset_to_default();                      // active_index = 0, nfc_override = false
uint8_t       profiles_get_count();                             // return count
DrinkProfile* profiles_get_list();                              // return profiles[]

#endif // CAFFTRAK_PROFILES_H
