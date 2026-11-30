# Security and local configuration

Penflow Lab accepts remote pen, keyboard and mouse input. Use it only with a trusted tablet on a trusted LAN.

- Wi-Fi uses unencrypted TCP, including its pairing-password exchange. Pairing is an access check, not encryption. Do not port-forward the listener or use it on an untrusted network.
- Each user chooses a pairing password. It is stored in `%APPDATA%/Penflow Lab/settings.json` and the tablet's private preferences. Do not commit or attach those files to an issue.
- Restrict firewall access to the app, selected TCP port, intended PC adapter and tablet LAN subnet. The project does not install a universal inbound rule.
- Diagnostic logs can contain IP addresses, device identifiers and application details. Review/redact them before sharing.
- Keep keystores, private keys, tokens, `.env` files and signing passwords outside Git. A signed APK includes a public signing certificate; it does not include the private keystore.
- The present Android artifact is a debug-signed test build. A persistent private signing key is required for a reliable future update channel.

To report a suspected credential disclosure, remove the exposed value from public content and rotate it. Do not paste passwords, tokens, private keys or full personal settings into a public issue.
