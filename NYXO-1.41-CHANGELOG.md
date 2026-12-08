# NYXO 1.41 · Build 42

## Zusammenführung und Datenschutz-Protokollierung
- Basiert vollständig auf NYXO 1.40 (Build 41); keine Funktionen aus dem neueren Stand werden durch den älteren 1.39-Quellcode ersetzt.
- Übernimmt die optionale ausführliche Debug-Protokollierung aus dem zweiten Archiv.
- Vollständige Gemini-Requests, rohe Serverantworten und geparste Antworten werden nur gespeichert, wenn „Vollständige Gemini-Anfragen und Antworten speichern“ aktiviert ist.
- Standardmäßig ist die ausführliche Protokollierung ausgeschaltet.
- Die vorhandene Pseudonymisierung bleibt separat ein- und ausschaltbar und standardmäßig aktiviert.
- Der API-Key wird weiterhin nicht protokolliert. Payloads werden nicht in Android Logcat geschrieben.
- Chat und automatische Nachrichtenanalyse verwenden dieselbe Einstellung für ausführliche Payload-Logs.

## Hinweise
Bei aktivierter ausführlicher Protokollierung können Logs und Exporte persönliche Inhalte enthalten. Auch bei aktivierter Pseudonymisierung kann Gemini in seiner Antwort private Angaben wiedergeben. Logs daher vertraulich behandeln.
