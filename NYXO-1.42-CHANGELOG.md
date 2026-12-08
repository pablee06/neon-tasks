# NYXO 1.42 · Build 43

## Zusammenführung der drei Quellstände
- Technische Grundlage ist NYXO 1.41 (Build 42), einschließlich der vorhandenen App-Funktionen und Datenschutzoptionen.
- Das überarbeitete Website-Design aus dem dritten Quellstand wurde in `docs/index.html` übernommen.
- Die optionale ausführliche Gemini-Protokollierung bleibt standardmäßig deaktiviert und separat schaltbar.
- Die lokale Pseudonymisierung bleibt erhalten und standardmäßig aktiviert.
- Vollständige Gemini-Payloads werden nur bei aktivierter ausführlicher Protokollierung gespeichert.
- Versionsnummer auf 1.42 und versionCode auf 43 erhöht.

## Prüfung
- ZIP-Inhalte und CRC-Prüfsummen geprüft.
- Android-Build wurde in dieser Umgebung nicht ausgeführt.

## Datenschutz-Hinweis
Bei aktivierter ausführlicher Protokollierung können lokale Logs private Nachrichteninhalte enthalten. Logs nur bei Bedarf aktivieren und vertraulich behandeln. Der API-Key darf nicht protokolliert werden.
