# NYXO 1.40 · Build 41

## Datenschutz und vollständige Gemini-Protokollierung
- Datenschutz-Pseudonymisierung lässt sich direkt in der KI-Zentrale und weiterhin in den Systemeinstellungen ein- und ausschalten.
- Standard bleibt aktiviert. Erkannte Namen, Absender, E-Mail-Adressen, Telefonnummern, IBANs, Adressen und lange Nummern werden lokal vor dem Versand pseudonymisiert.
- Die automatische Nachrichtenanalyse protokolliert den vollständigen tatsächlich gesendeten Gemini-Request sowie rohe und geparste Gemini-Antworten.
- Der manuelle Gemini-Chat protokolliert ebenfalls Request, Serverantwort, Fehlerantwort und geparste Antwort.
- Payloads werden ausschließlich in der lokalen NYXO-Protokollhistorie gespeichert, nicht in Android Logcat.
- Der Gemini-API-Key wird nicht in Request-/Response-Logs aufgenommen.
- Payload-Einträge sind auf 30.000 Zeichen pro Eintrag begrenzt, damit die lokale Protokolldatei nicht unbegrenzt wächst.

## Datenschutz-Hinweis
Bei aktivierter Pseudonymisierung enthält der protokollierte Request die pseudonymisierten Daten, die Gemini tatsächlich erhalten hat. Die Antwort wird exakt so protokolliert, wie Gemini sie zurückliefert, und kann deshalb weiterhin persönliche Inhalte enthalten. Bei deaktivierter Pseudonymisierung können bereits die Requests Originaldaten enthalten. Logs und Exporte entsprechend vertraulich behandeln.
