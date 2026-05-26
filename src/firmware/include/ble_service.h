#ifndef CAFFTRAK_BLE_SERVICE_H
#define CAFFTRAK_BLE_SERVICE_H

#include "config.h"

void    ble_init();                                                           // full NimBLE setup
bool    ble_is_connected();                                                   // return connected flag
uint8_t ble_build_status_bits();                                              // single source of truth for CAF5 status
bool    ble_is_calibrating();                                                 // true while calibration mode active
uint8_t ble_get_removal_timeout();                                            // seconds before true removal
long    ble_get_sip_threshold();                                              // active RAW_SIP_DELTA
long    ble_get_place_threshold();                                            // active RAW_PLACE_DELTA
long    ble_get_remove_threshold();                                           // active RAW_REMOVE_DELTA
void    ble_notify_weight(float g);                                           // push weight notification
void    ble_notify_sip(uint8_t prof_idx, uint32_t timestamp, float delta_g);  // push sip event
void    ble_notify_nfc_tag(uint8_t* uid, uint8_t len);                        // push NFC tag UID
void    ble_notify_status(uint8_t status_bits);                               // push device status
void    ble_notify_active_profile(uint8_t idx);                               // push active profile index
void    ble_flush_buffered_events();                                          // flush buffered sips on reconnect

#endif // CAFFTRAK_BLE_SERVICE_H
