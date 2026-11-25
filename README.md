# NEON TASKS

Android/Kotlin-Aufgabenverwaltung mit optionaler Gemini-Nachrichtenanalyse.

## Tabs
- **Aufgaben**: normale To-do-Verwaltung, Aufgaben hinzufügen, abhaken und löschen.
- **Einstellungen**: Gemini API-Key, Quellen-Schalter, Benachrichtigungszugriff und Debugprotokoll.

## Debugprotokoll
In Einstellungen kann die ausführliche Protokollierung eingeschaltet werden. Dann werden der tatsächlich gesendete Gemini-Request-Body (einschließlich Nachrichtentext) und die rohe Antwort lokal auf dem Gerät protokolliert. Ohne diese Option werden nur Metadaten protokolliert. Der API-Key wird nie geloggt. Die Logs können in der App angesehen, aktualisiert und gelöscht werden.

**Datenschutz:** Ausführliche Logs können private Nachrichteninhalte enthalten. Nur bei Bedarf aktivieren und nach dem Debuggen löschen. Nachrichtentexte werden für die KI-Analyse an Google Gemini übertragen.

## Build
Im GitHub-Repository den Workflow `Build NEON TASKS APK` ausführen. Das Artefakt `NEON-TASKS-APK` enthält die Debug-APK.

## Hinweise
- Für Gemini ist ein gültiger API-Key erforderlich.
- Die App kann nur Nachrichtentexte analysieren, die in Android-Benachrichtigungen verfügbar sind.
- Ein Debug-APK-Build ist nicht automatisch für die Veröffentlichung im Play Store geeignet.
- Der API-Key ist lokal mit Android Keystore verschlüsselt. Für eine öffentliche Verteilung sollte ein Backend verwendet werden, damit kein persönlicher API-Key in einer APK liegt.
