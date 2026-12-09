# NYXO 1.49 · Build 50

## Kontextintelligenz 2.0
- Relevante Gesprächsverläufe werden auch über unterschiedliche Nachrichtenquellen hinweg anhand des Inhalts mit offenen Aufgaben verknüpft.
- Gemini erhält klarere Regeln für mehrteilige Vorgänge: spätere Nachrichten können Absagen zurücknehmen, Termine verschieben oder zusätzliche Informationen ergänzen.
- Neue Informationen zu bestehenden Aufgaben werden als Kontextnotiz gespeichert, statt eine doppelte Aufgabe anzulegen.
- Aufgabenabsagen werden nicht mehr automatisch gelöscht. Sie erscheinen als bestätigungspflichtige Entscheidung im System-Center; erst nach Bestätigung wird die Aufgabe als abgesagt markiert. Der Verlauf bleibt erhalten, damit eine spätere Rücknahme erkannt werden kann.
- Eindeutige Kalenderabsagen können als Vorschlag erkannt werden und benötigen vor dem Löschen eine ausdrückliche Bestätigung. Wiederkehrende oder nicht beschreibbare Termine bleiben geschützt.
- Kalenderänderungen können zusätzliche Beschreibungen ergänzen. Vorhandene Kalenderdaten werden vor der Ausführung erneut auf Änderungen geprüft.
- Von Gemini zurückgegebene Pseudonyme werden lokal wiederhergestellt, bevor Vorschläge mit lokalen Aufgaben und Kalenderdaten abgeglichen werden.
- Versionierung: versionName 1.49, versionCode 50.

## Sicherheit
- Keine Aufgabe oder kein Termin wird bei mehrdeutiger Zuordnung automatisch geändert.
- Terminaktionen sind auf zuvor gelesene, einzelne und beschreibbare Kalendereinträge beschränkt.
- Absagen werden protokolliert und erfordern eine Nutzerbestätigung.
