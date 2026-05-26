#ifndef CAFFTRAK_NFC_H
#define CAFFTRAK_NFC_H

#include "config.h"

void     nfc_init();              // SPI.begin(), mfrc522.PCD_Init()
void     nfc_poll();              // called by FreeRTOS task every 250 ms
bool     nfc_is_tag_present();    // return tag_present
uint8_t* nfc_get_last_uid();      // pointer to last_uid buffer
uint8_t  nfc_get_last_uid_len();  // length of last UID (4, 7, or 10)
bool     nfc_has_error();         // true if init failed

#endif // CAFFTRAK_NFC_H
