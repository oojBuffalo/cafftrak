#!/usr/bin/env python3
"""Serial monitor logger — saves timestamped output to hardware_tests/logs/."""

import argparse
import os
import sys
from datetime import datetime

import serial
import serial.tools.list_ports

SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))
LOG_DIR = os.path.join(SCRIPT_DIR, "logs")

ESP32_VID_PIDS = [
    (0x10C4, 0xEA60),  # CP2102 (common ESP32-DevKitC)
    (0x1A86, 0x7523),  # CH340
    (0x0403, 0x6001),  # FTDI FT232
]


def find_esp32_port():
    for port in serial.tools.list_ports.comports():
        if port.vid and port.pid and (port.vid, port.pid) in ESP32_VID_PIDS:
            return port.device
    # Fallback: first /dev/cu.usb* port on macOS
    for port in serial.tools.list_ports.comports():
        if "usb" in port.device.lower():
            return port.device
    return None


def main():
    parser = argparse.ArgumentParser(description="Log ESP32 serial output with timestamps")
    parser.add_argument("--port", help="Serial port (auto-detected if omitted)")
    parser.add_argument("--baud", type=int, default=115200, help="Baud rate (default: 115200)")
    parser.add_argument("--name", default="serial", help="Log file name prefix (default: serial)")
    args = parser.parse_args()

    port = args.port or find_esp32_port()
    if not port:
        print("Error: no serial port found. Use --port to specify.", file=sys.stderr)
        sys.exit(1)

    os.makedirs(LOG_DIR, exist_ok=True)
    timestamp = datetime.now().strftime("%Y%m%d_%H%M%S")
    log_path = os.path.join(LOG_DIR, f"{args.name}_{timestamp}.log")

    print(f"Port: {port} @ {args.baud} baud")
    print(f"Log:  {log_path}")
    print("--- Ctrl+C to stop ---\n")

    ser = serial.Serial(port, args.baud, timeout=1)
    try:
        with open(log_path, "w") as log:
            while True:
                line = ser.readline()
                if not line:
                    continue
                text = line.decode("utf-8", errors="replace").rstrip()
                ts = datetime.now().strftime("[%H:%M:%S.%f]")[:14] + "]"
                stamped = f"{ts} {text}"
                print(stamped)
                log.write(stamped + "\n")
                log.flush()
    except KeyboardInterrupt:
        print(f"\n--- Saved to {log_path} ---")
    finally:
        ser.close()


if __name__ == "__main__":
    main()
