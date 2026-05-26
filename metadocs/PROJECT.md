# ECE 5466 — Embedded Computer Systems: Project Handout

**Spring 2026 · Prof. Xiaorui (Ray) Wang**

---

## Overview

The semester-long group project is the centerpiece of ECE 5466. Your team will design, build, and demonstrate a complete embedded computer system that addresses a real-world problem. The project accounts for **50 %** of your final grade and spans the entire semester — from early ideation through a final report.

At its core, every project must involve an embedded device that **reads data from multiple sensors**, **performs meaningful processing**, and **communicates with a mobile device over a wireless protocol** (e.g., Bluetooth, Wi-Fi, ESP-NOW). The system you build should reflect the design methodology taught in this course: requirements analysis, specification, architecture design, component design, and system integration.

---

## Team Formation

Teams consist of **3 students** (2 may be acceptable with instructor approval). Use the Carmen discussion forum to find teammates, or the instructor will randomly assign remaining students after the team-forming deadline.

**Deadline:** Team forming by **6 PM, January 26**.

---

## Project Requirements

### Mandatory Constraints

1. **Sensor integration** — The system must use sensors, either on an Android device (accelerometer, gyroscope, proximity, light, temperature, etc.) or on an ESP32/Arduino.
2. **On-device processing** — Raw sensor data should be processed in some meaningful way (filtering, fusion, classification, control logic, etc.).
3. **Wireless communication** — The embedded device must communicate with a mobile device (Android phone/tablet) using Bluetooth, Wi-Fi, or a similar radio protocol.
4. **Working demo** — You must demonstrate a functioning system at the midterm and final presentations.

### Strongly Encouraged

- The idea should be **new** and preferably involve sensors and/or actuators.
- Creative and original ideas are highly valued — think like a startup founder pitching to a venture capitalist.
- The instructor may provide suggestions and is open to purchasing new equipment for compelling proposals.

---

## Project Categories

| Category | Description |
|---|---|
| **Application** | Develop an interesting, useful application that solves a real problem. |
| **Experimentation** | Evaluate and compare existing embedded techniques or algorithms. |
| **New Ideas** | Explore a novel concept — something that could be a startup pitch. |

---

## Example Projects from Previous Years

The following projects have been completed by past ECE 5466 students. They are shared to inspire ideas, not to be copied.

- **Smart Gloves for Sign Language Interpreting** — Flex sensors + MPU6050 on an ESP32 glove; ML model predicts ASL signs in real time.
- **Sensor-Based Drone Controller** — Gyroscope, accelerometer, and magnetometer fused to map hand motion to drone commands over Wi-Fi UDP.
- **Parallel Parking Assistance** — Ultrasonic sensors + gyroscope on ESP32s communicating via ESP-NOW; camera feed from ESP32-Cam displayed on an Android app.
- **Gesture-Controlled Model Car** — MediaPipe hand/foot tracking on Android; ESP32 in Wi-Fi AP mode drives motors; FreeRTOS splits control and video streaming across cores.
- **In-Store Smart Basket** — Barcode scanner + ultrasonic sensor on an Arduino with Bluetooth; Android app tracks items and generates a checkout QR code.
- **Converting a Toaster Oven to a Smart Oven** — Thermocouple + Arduino relay; Bluetooth communication with an Android phone for wireless temperature control.
- **Flight Turbulence Recorder** — 2-D accelerometers on Tmote sensor motes with Garmin GPS; turbulence data mapped to satellite imagery.
- **Brainwave Mind-Controlled Car** — EEG headset detects tense/relax states; ML classifier drives a model car forward or backward.
- **Voice-Controlled Home Automation** — Android app converts speech to text, sends commands via Bluetooth to an HC-05 module; Arduino UNO drives a relay board.
- **Robotic Fish** — ESP32-based fish with two motors and IR sensors; swims in real water and avoids obstacles.
- **Car Locator for Parking Garage** — GPS for outdoor location, accelerometer for indoor distance estimation, pressure sensors for floor detection.
- **Smart Solar Panel Arrays** — Sensor motes read light intensity and compare with panel output; multi-hop communication reports failures to a base station.

---

## Available Equipment

The ECE department provides a range of equipment. Check the Carmen equipment list for full details and availability.

**Embedded Computers:** Arduino Uno, ESP32 (with built-in Wi-Fi and Bluetooth), Raspberry Pi 5 (8 GB), Tmote Sky sensor motes, MCS410 Cricket Motes.

**Kits:** Mini drone with camera, robotic arm, robot dog, 4WD car kit, PPPK robot, smart robot car kit, NVIDIA Jetson, RGB full-color LED matrix panel.

**Sensors & Peripherals:** Accelerometers, infrared sensors, temperature/humidity sensors, soil moisture sensors, camera modules, sound sensors, speakers, Arduino sensor kits, round LCD displays, water pumps, breadboards, LEDs, jump wires, resistors, and more.

You are also welcome to use your own hardware — model cars, VR headsets, vacuum robots, smart speakers, etc. If you have a strong idea that requires new equipment, the instructor may purchase it.

---

## Design Methodology

Your project should follow the five-phase embedded system design process covered in Lectures 3 and 4:

1. **Requirements** — Write a plain-language description of what the system should do. Use the requirements form (name, purpose, inputs, outputs, functions, performance, cost, power, size/weight).
2. **Specification** — Develop a more precise description: data formats, user interface elements, operations needed, background tasks (event-driven vs. periodic).
3. **Architecture** — Identify the major hardware components (MCU, sensors, radios, displays) and software components (drivers, processing algorithms, communication stacks). Produce block diagrams.
4. **Component Design** — Design or select each hardware and software component. Components may be ready-made, modified from existing designs, or built from scratch.
5. **System Integration** — Assemble and test the full system. Expect many bugs at this stage — test individual components first. Plan for multiple iterations back through earlier phases.

---

## Milestones & Deadlines

| Milestone | Weight | Date |
|---|---|---|
| Team forming deadline | — | Jan 26, 6 PM |
| Idea discussion with instructor (office hours) | — | Feb 2 – Feb 11 |
| **Proposal Presentation** | 5 % | Feb 12, 6 PM |
| **Midterm Presentation / Demo** | 10 % | Mar 24, 6 PM |
| **Final Presentation / Demo** | 15 % | Apr 19, 6 PM |
| **Final Report** | 20 % | May 2, 6 PM |

> **Total project weight: 50 % of your course grade.**

---

## Project Proposal

Before finalizing your idea, **discuss it with Prof. Wang**:
- First, email him **3 project ideas** for initial comments.
- Then visit any office hours between **Feb 2 – Feb 11** (or schedule a Zoom meeting).

The proposal presentation is **one per team**, consisting of 4–5 slides covering:

- Team members
- Description of the project and the problem it addresses
- Goals — what you hope to learn or accomplish
- Preliminary system architecture and component choices

**Format:** 6 minutes of presentation + 4 minutes of Q&A.

---

## Midterm Presentation

Report your current findings, progress, and any problems encountered. You should have a working (possibly partial) demo at this point. This is an opportunity to get feedback and course-correct.

---

## Final Presentation & Demo

Present your completed system, including a live demo. Discuss results, lessons learned, and any deviations from the original proposal. Be prepared for questions from the class and instructor.

---

## Final Report

Write a comprehensive technical report structured like an executive tech report. It should cover:

- Problem statement and motivation
- Requirements and specifications
- System architecture (hardware and software block diagrams)
- Component design details
- Implementation and integration challenges
- Experimental results and evaluation
- Conclusions and future work

---

## Advice

- **Start early and work on it regularly.** The semester goes fast.
- **Hold a weekly team meeting** to stay coordinated.
- **Discuss with the instructor often** for feedback and pointers — that is what office hours are for.
- **Test components individually** before integrating them. Many bugs only appear during system integration.
- **Plan for iteration.** You will almost certainly need to revisit earlier design phases as you learn more about your system.

---

## Phone / Device FAQ

- You will need an **Android device** for the labs and possibly for the project. You may use your own phone, get a used phone, or borrow one.
- A 3–4 year old phone works fine. Any brand is acceptable.
- Installing project apps will not affect your other apps.
- No specific carrier or data plan is needed.
- The phone does not need to be unlocked.

---

## Contact

- **Instructor:** Prof. Xiaorui (Ray) Wang — `wang.3596@osu.edu` (appointment requests only; post technical questions on Carmen)
- **Office Hours:** 11:15 AM – 12:00 PM, MWF, 508 Dreese Lab
- **Grader:** Zach Herman — `herman.453@buckeyemail.osu.edu`
- **Grader Office Hours:** 2–3 PM Tuesdays, 10–11 AM Thursdays, DL331