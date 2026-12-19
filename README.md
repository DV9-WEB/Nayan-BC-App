# Nayan BC

A lightweight Android domain blocker prototype using Android `VpnService`.

## Import and build
1. Install Android Studio (Jellyfish or newer) with Android SDK Platform 35.
2. Open this folder in Android Studio.
3. Let Gradle sync and install the requested SDK/build tools.
4. Build > Build Bundle(s) / APK(s) > Build APK(s).
5. Install the debug APK on your Android phone.
6. Open Nayan BC, add domains (for example `youtube.com`) and tap Start.
7. Accept Android's VPN permission dialog.

## What it blocks
The app matches the exact domain and all its subdomains:
- `youtube.com`
- `www.youtube.com`
- `m.youtube.com`
- `music.youtube.com`

URL paths such as `/watch?v=...` are covered because DNS sees the hostname, not the path.
`myyoutube.com` and `youtube.in` are not matched.

## Important limitations
This is a minimal prototype, not a hardened production VPN:
- It intercepts IPv4 UDP DNS requests routed to its local DNS address.
- It forwards allowed DNS queries to Cloudflare DNS (1.1.1.1) and returns NXDOMAIN for blocked names.
- Apps/browsers using DNS-over-HTTPS (DoH), DNS-over-TLS, hard-coded IPs, some IPv6 paths, or other bypass methods may evade it.
- It does not inspect HTTPS URLs or create a custom browser error page.
- Android permits one active VPN service at a time. Other VPN/ad-blocker apps may conflict.
- Android battery/background restrictions can stop a prototype service on some devices.

For stronger coverage, add IPv6 handling, TCP DNS, encrypted-DNS policy, robust packet validation, reconnect handling, and extensive device testing.
