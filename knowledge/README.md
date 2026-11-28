# Knowledge & Device Management

Struktur direktori untuk mengelola profil debloat, snapshot perangkat, dan script restore Head Unit (HU) Android.

## Struktur Direktori

```text
knowledge/
├── profiles/                  # Template aturan debloat & konfigurasi per tipe HU/chipset
│   └── <chipset>_android<ver>/
│       ├── debloat_list.txt   # Daftar package yang aman di-disable/uninstall
│       └── notes.md           # Catatan khusus (misal: whitelist CANBUS, DSP, MCU)
└── devices/                   # Snapshot & backup per unit fisik HU (unik)
    └── <chipset>_<unique_id>/ # <unique_id> dari android_id / MAC wlan0 / serialno
        ├── device_info.txt    # Spek lengkap (CPU, RAM, ABI, Android, ID)
        ├── packages_initial.txt # Baseline package saat pertama kali terhubung
        ├── debloated.txt      # Package yang sudah di-disable/uninstall
        └── restore.sh         # Script untuk mengembalikan HU ke kondisi awal
```

## Konvensi Unique ID

Karena `ro.serialno` pada beberapa HU sering bersifat generik (misal `0123456789ABCDEF`), penentuan `<unique_id>` menggunakan urutan prioritas:
1. `settings get secure android_id`
2. MAC Address Wi-Fi (`wlan0`)
3. `ro.serialno` (fallback)

## Prinsip Debloat & Restore

- Gunakan metode reversibel (`pm disable-user --user 0` atau `pm uninstall -k --user 0`).
- Jangan menimpa `packages_initial.txt` jika folder device sudah ada, agar baseline awal tetap terjaga.
- Selalu jaga whitelist service vital HU (CANBUS, MCU, Audio/DSP, Bluetooth/Radio, CarPlay/Zlink).
