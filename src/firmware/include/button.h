#ifndef CAFFTRAK_BUTTON_H
#define CAFFTRAK_BUTTON_H

#include "config.h"

void button_init();   // pinMode INPUT_PULLUP, attachInterrupt
void button_check();  // called from task loop; processes state machine

#endif // CAFFTRAK_BUTTON_H
