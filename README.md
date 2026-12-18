# ClickSIP

Aplicație SIP pentru interfoane video (Android și iOS). Se înregistrează pe o
extensie FreePBX și primește apelul video de la interfon (ex. Hikvision), cu
buton de deschidere a ușii.

- `android/` – aplicația Android (Kotlin, Linphone SDK)
- `ios/` – aplicația iOS (Swift, Linphone SDK, CallKit + PushKit) – în lucru
- `brand/` – logo și iconițe ClickSIP

## Instalare pe telefon Android

Descarcă și instalează **doar** APK-ul din pagina Releases:
https://github.com/ClickComTV/clicksip-app/releases/latest/download/ClickSIP.apk

Este semnat cu cheia privată ClickSIP. Aplicația verifică singură dacă a apărut
o versiune nouă. În aplicație completezi serverul FreePBX, extensia și parola.

Build-urile din pull request-uri doar verifică codul și nu produc APK-uri.

## Notificări push

Pentru apeluri când aplicația e închisă, aplicația folosește serverul de push
ClickSIP (repository separat) și Firebase Cloud Messaging. Pune
`google-services.json` în `android/app/` (sau ca secret `GOOGLE_SERVICES_JSON`
în GitHub, codat base64).

## Licență

Aplicația folosește [Linphone SDK](https://linphone.org) (AGPLv3), deci și
codul acestei aplicații este publicat sub licența **GNU AGPLv3**
(vezi `LICENSE`). Numele și logo-ul ClickSIP nu sunt incluse în licență.
