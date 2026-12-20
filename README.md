# OmniTool — Android RF, NFC & Network Multitool

Een moderne Android-multitool gebouwd in **Kotlin + Jetpack Compose (Material 3)**, met automatische APK-builds via **GitHub Actions**.

## Modules

### 1. NFC Studio (Advanced)
- **Scan & Inspector:** UID-conversies (Hex, Colon, Dec LE/BE), ATQA, SAK, ATS/Historical bytes, DSFID, tech-list en NDEF-decoding.
- **Raw Memory Dump:** MIFARE Classic (bewerkbare Key A/B dictionary), MIFARE Ultralight / NTAG213/215/216 en ISO 15693 (`NfcV`).
- **Dumps opslaan & klonen:** Sla raw dumps lokaal op (JSON) en schrijf/kloon ze naar een beschrijfbare doeltag.
- **Hex Block/Page Editor & NDEF Writer:** Schrijf raw bytes met ASCII-preview, trailer-bescherming en NDEF-builder (Text, URL, MIME, Raw Hex override).
- **APDU Console:** Verstuur directe raw commands via `IsoDep`, `NfcA`, `NfcB`, `NfcF` of `NfcV` met presets en SW1/SW2 status-word decoding.
- **HCE Emulator (`HostApduService`):** Emuleer een **Type 4 NDEF Tag** (URL/Text) of **Custom APDU Responder** met eigen prefix→response regels en live TX/RX log.

> **Opmerking over Android NFC zonder root:** HCE ondersteunt ISO-DEP / Type 4 Tag en custom AID's (`D2760000850101`, `F04F4D4E49544F4F4C`, `F0010203040506`). Willekeurige hardware-UID spoofing of low-level MIFARE Classic-emulatie wordt op stock Android geblokkeerd door het OS/hardware.

### 2. WiFi Analyzer
- Lijst van alle nabije accesspoints (2.4 / 5 / 6 GHz), kanaal, breedte (20/40/80/160 MHz), beveiliging (WPA2/WPA3/OWE/OPEN), WiFi-standaard (WiFi 4–7) en verbonden netwerkinfo.
- **Kanaal Spectrum Grafiek** met overlap-curves en automatische **kanaalaanbeveling**.
- **Live Signaal Grafiek** van je verbonden netwerk (laatste 60 metingen).

### 3. Bluetooth / BLE Scanner
- Live BLE-scanner met filter (naam/MAC/connectable), RSSI, TX Power, manufacturer data hex, service UUID's en gekoppelde Classic-apparaten.
- **GATT Explorer:** Verbind, ontdek services/characteristics, lees/schrijf raw hex of UTF-8 en abonneer op live notificaties.

### 4. Netwerk Toolkit
- **LAN Scanner (`/24`)** met poortdetectie en hostnames.
- **Ping & Traceroute** (TTL hop-by-hop).
- **DNS Lookup** (A, AAAA, MX, TXT).
- **TCP Port Scanner** met presets en banner grab.
- **Wake-on-LAN** magic packet sender.
- **IPv4 CIDR Subnet Calculator**.

### 5. Mobiel Signaal Inspector (4G/5G)
- Operator, SIM, netwerktype, roaming, Serving Cell ID/NCI, TAC/LAC, PCI, ARFCN, RSRP/RSRQ/SINR, live trendgrafiek en lijst van buurcellen.

### 6. Speedtest & Latency Monitor
- Live snelheidsmeter (Mbps), TCP ping & jitter, streaming HTTP download/upload test, live throughput-grafiek en geschiedenis.

## Automatisch compileren met GitHub Actions
Elke `push` naar `main`/`master` triggert `.github/workflows/android-build.yml`:
1. Compileert de app met `./gradlew assembleDebug`.
2. Uploadt `app-debug.apk` als artifact **`OmniTool-debug-apk`** onder het tabblad **Actions**.
3. Bij een versie-tag (bijv. `v1.0.0`) wordt automatisch een GitHub Release aangemaakt met de APK als bijlage.

## Lokaal bouwen
```bash
./gradlew assembleDebug
```
De APK staat daarna in `app/build/outputs/apk/debug/app-debug.apk`.
