# OmniTool — Android Hardware, RF & Network Multitool

Een strakke, minimalistische Android-multitool in **zwart/wit** (Kotlin + Jetpack Compose / Material 3) voor hardware-, RF-, NFC- en netwerkonderzoek. Automatisch gecompileerd via **GitHub Actions**.

## Design
- Strak **Wit / Zwart** kleurenpalet (zonder neon of "hacker-skid" effecten), met een schakelaar op het startscherm om direct te wisselen tussen **Wit** en **Zwart** (OLED-zwart).

## Modules

### 1. NFC Studio
- **Scan & Inspector:** UID-conversies (Hex, Colon, Dec LE/BE), ATQA, SAK, ATS/historical bytes, DSFID, tech-list en NDEF-decoding.
- **Raw Memory Dump:** MIFARE Classic (bewerkbare Key A/B dictionary), MIFARE Ultralight / NTAG213/215/216 en ISO 15693 (`NfcV`).
- **Dumps opslaan & klonen:** Lokale JSON-opslag en schrijven naar een beschrijfbare doeltag.
- **Hex Block/Page Editor & NDEF Writer:** Raw bytes schrijven met ASCII-preview, trailer-bescherming en NDEF-builder (Text, URL, MIME, Raw Hex override).
- **APDU Console:** Directe raw commands via `IsoDep`, `NfcA`, `NfcB`, `NfcF`, `NfcV` met presets en SW1/SW2 status-word decoding.
- **HCE Emulator (`HostApduService`):** Type 4 NDEF Tag & Custom APDU Responder met live TX/RX log.

> Op stock Android (zonder root) ondersteunt HCE ISO-DEP / Type 4 Tag en custom AID's (`D2760000850101`, `F04F4D4E49544F4F4C`, `F0010203040506`). Willekeurige hardware-UID spoofing vereist root/aangepaste firmware.

### 2. USB Serial Monitor (Arduino & Microcontrollers)
- Ondersteuning voor **Arduino, ESP32, ESP8266, RP2040, STM32, CH340/CH341, CP210x, FTDI en PL2303** via USB-OTG (`usb-serial-for-android`).
- Baudrate-selectie (9600 t/m 1.000.000), **DTR / RTS** schakelaars, line endings (`CRLF`, `NL`, `CR`, `NONE`), weergave in **Text / Hex / Split**, ASCII & Hex verzenden, timestamps en export/kopieerfunctie.

### 3. Terminal
- Lokale interactieve Android `/system/bin/sh` terminal met blijvende working directory (`cd`), commandogeschiedenis, snelle hardware/netwerk-commando's, selecteerbare uitvoer en stopknop.

### 4. WiFi Analyzer
- Lijst van accesspoints (2.4 / 5 / 6 GHz), kanaalbreedte, WPA2/WPA3/OWE/OPEN, WiFi 4–7, kanaal-spectrumgrafiek met aanbeveling en live RSSI-lijn.

### 5. BLE Scanner & GATT Explorer
- Live BLE-scanner met filter, RSSI, TX Power, manufacturer data, service UUID's, gekoppelde Classic-apparaten en volledige **GATT Explorer** (read/write hex & notifications).

### 6. Netwerk Toolkit
- **LAN Scanner (`/24`)**, **Ping & Traceroute**, **DNS Lookup** (`A`/`AAAA`/`MX`/`TXT`), **TCP Port Scanner** + banner grab, **Wake-on-LAN** en **IPv4 CIDR Subnet Calculator**.

### 7. Mobiel Signaal Inspector (4G/5G)
- Operator, SIM, netwerktype, roaming, Serving Cell ID/NCI, TAC/LAC, PCI, ARFCN, RSRP/RSRQ/SINR, live trendgrafiek en buurcellen.

### 8. Speedtest & Latency Monitor
- Live snelheidsmeter (Mbps), TCP ping & jitter, streaming download/upload-test, throughput-grafiek en geschiedenis.

### 9. Hardware & RF Utilities
- **RF Calculator:** Golflengte, λ/2 & λ/4 antennelengte, Free-Space Path Loss (FSPL), dBm ↔ mW en referentietabel voor LF/HF/Sub-GHz/WiFi-banden.
- **Codec & Hash:** UTF-8 → Hex / Base64 / Binair, CRC-32, MD5, SHA-1 en SHA-256.
- **Elektronica:** Spanningsdeler (bijv. 5V ↔ 3.3V logic) en LED-voorschakelweerstand.
- **Pinouts:** UART, I2C, SPI, SWD en JTAG referentie.

## GitHub Actions CI/CD
Elke `push` naar `main`/`master` triggert `.github/workflows/android-build.yml`, compileert `app-debug.apk` en uploadt deze als artifact **`OmniTool-debug-apk`** (en maakt een Release bij tags `v*`).
