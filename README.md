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

## NEON TASKS – Nachrichtenverarbeitung (aktualisiert)

- WhatsApp, SMS und Gmail werden ausschließlich über den Android-Benachrichtigungszugriff erkannt. Es werden nur die Textfelder ausgewertet, die die jeweilige App in ihrer Benachrichtigung bereitstellt.
- Die Erkennung nutzt den eingestellten Namen und die E-Mail-Adresse sowie eine einstellbare Konfidenzschwelle. Unklare Fälle werden nicht automatisch als Aufgabe gespeichert.
- Gmail-Header, echte Empfängerlisten, CC und BCC sind über den Notification Listener in der Regel nicht verfügbar. Diese Prüfung ist daher keine vollständige Gmail-Postfach-/Headeranalyse.
- Nachrichten werden vor der Verarbeitung in Room gespeichert und über WorkManager verarbeitet. Temporäre HTTP-Fehler (429, 5xx), Timeouts und Netzwerkfehler werden erneut eingeplant; `Retry-After` wird soweit parsebar berücksichtigt. Es gibt höchstens fünf Versuche.
- Aufgaben aus Nachrichten erhalten einen SHA-256-Deduplizierungsschlüssel. Wiederholte Verarbeitung erzeugt so keine zweite Aufgabe.
- Bei erfolgreicher Speicherung wird eine Android-Benachrichtigung ausgelöst. Android 13+ benötigt dafür die Benachrichtigungsberechtigung.
- Ausführliche Nachrichtentexte und rohe KI-Antworten werden standardmäßig nicht protokolliert. Die optionale ausführliche Protokollierung kann private Inhalte enthalten.

## Build

Das Projekt verwendet Android Gradle Plugin 8.7.3, Gradle 8.9 und Java 17. Ein APK-Build wurde in dieser Bearbeitungsumgebung nicht ausgeführt, da kein Android SDK und kein Gradle installiert waren. Der GitHub-Actions-Workflow kann den Debug-Build nach dem Push ausführen.


## Gemini-Modellauswahl und automatischer Fallback

- In **Einstellungen → Gemini-Modell** lässt sich das Standardmodell auswählen.
- Über **Kostenlose Modelle aktualisieren** wird die Google-Model-Liste mit dem gespeicherten API-Key abgefragt und auf eine gepflegte Liste kostenloser Gemini-Textmodelle begrenzt.
- Bei HTTP 400/408/429/5xx, Zeitüberschreitungen, Verbindungsfehlern oder einer unvollständigen/ungültigen Modellantwort versucht NEON TASKS automatisch weitere verfügbare kostenlose Modelle.
- Das ausgewählte Standardmodell bleibt gespeichert; ein erfolgreicher Fallback ändert die Auswahl nicht.
- API-Key-Fehler (z. B. HTTP 403) werden nicht durch sinnlose Modellwechsel kaschiert.
- Wenn alle Modelle fehlschlagen, greift weiterhin die vorhandene WorkManager-Warteschlange mit späteren Wiederholungsversuchen.

Hinweis: Die Google-Model-API liefert keine Preis-/Free-Tier-Metadaten. Deshalb wird die Modellauswahl auf eine gepflegte Allowlist von Modellen beschränkt, die laut Google-Preisseite kostenlose Standard-Text-Ein- und -Ausgabe anbieten. Modellverfügbarkeit und Kontingente können je API-Key abweichen.
