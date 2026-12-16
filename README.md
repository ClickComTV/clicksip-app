# ClickSIP

Aplicație SIP pentru interfoane video (Android și iOS). Se înregistrează pe o
extensie FreePBX și primește apelul video de la interfon (ex. Hikvision), cu
buton de deschidere a ușii.

- `android/` – aplicația Android (Kotlin, Linphone SDK)
- `ios/` – aplicația iOS (Swift, Linphone SDK, CallKit + PushKit) – în lucru
- `brand/` – logo și iconițe ClickSIP

## Instalare pe emulator / telefon Android

1. Deschide tab-ul **Actions** → ultimul „Android build" → descarcă
   `ClickSIP-debug-apk`.
2. Dezarhivează și trage fișierul `app-debug.apk` peste fereastra emulatorului
   (sau `adb install app-debug.apk`).
3. În aplicație: „Scanează cod QR" sau completează manual serverul FreePBX,
   extensia și parola.

## Notificări push

Pentru apeluri când aplicația e închisă, aplicația folosește serverul de push
ClickSIP (repository separat) și Firebase Cloud Messaging. Pune
`google-services.json` în `android/app/` (sau ca secret `GOOGLE_SERVICES_JSON`
în GitHub, codat base64).

## Licență

Aplicația folosește [Linphone SDK](https://linphone.org) (AGPLv3), deci și
codul acestei aplicații este publicat sub licența **GNU AGPLv3**
(vezi `LICENSE`). Numele și logo-ul ClickSIP nu sunt incluse în licență.
