# NEON TASKS

Native Android-To-do-App mit dunklem Cyberpunk-Look, lokaler Room-Datenbank und Android-Startbildschirm-Widget.

## Ohne Android Studio bauen: GitHub Actions

Du brauchst einen kostenlosen GitHub-Account und einen Browser.

1. ZIP entpacken.
2. Öffne https://github.com/new und erstelle ein Repository namens `neon-tasks`.
3. Stelle es auf **Private** und erstelle es ohne README oder andere Startdateien.
4. Im neuen Repository: **Add file > Upload files**.
5. Lade den Inhalt des entpackten Ordners `NeonTasks` hoch. Wichtig: Auch den versteckten Ordner `.github` mit hochladen. Darin liegt `workflows/build-apk.yml`.
6. Klicke auf **Commit changes**.
7. Öffne im Repository den Tab **Actions** und wähle **Build NEON TASKS APK**.
8. Falls der Workflow nicht bereits durch den Push gestartet wurde, klicke auf **Run workflow**.
9. Warte, bis der Lauf grün ist. Öffne den Lauf und lade unter **Artifacts** `NEON-TASKS-APK` herunter.
10. ZIP entpacken und `app-debug.apk` auf dein Android-Handy übertragen und öffnen.
11. Falls Android fragt, erlaube deinem Browser/Dateimanager die Installation unbekannter Apps.

## Widget hinzufügen

Nach der Installation:
1. Auf dem Startbildschirm eine freie Stelle lange drücken.
2. Widgets auswählen.
3. NEON TASKS suchen.
4. Widget auf den Startbildschirm ziehen.

## Technische Details

- Kotlin, Jetpack Compose, Room/SQLite
- Lokale Datenbank `neon_tasks.db`
- Android Widget mit anklickbaren Checkboxen
- Mindestversion Android 8.0 (API 26)
- Der GitHub Actions Workflow baut die Debug-APK in der Cloud; Android Studio ist auf deinem PC nicht nötig.

## Erster Stand

Enthalten: Aufgaben erstellen/löschen/abhaken, Prioritäten, Tagesfortschritt, lokales Speichern und Widget (bis zu fünf Aufgaben).

Noch nicht enthalten: Erinnerungen, Fälligkeitstermine, Kategorien und Aufgabenbearbeitung.

Hinweis: Das Projekt muss beim ersten Cloud-Build kompiliert und getestet werden. Ein erfolgreicher Build wurde hier nicht vorweggenommen.

## NEON AI (Gemini + Nachrichten-Benachrichtigungen)

- In NEON TASKS den Gemini API-Key in der NEON-AI-Karte eintragen und speichern.
- Danach „Android-Benachrichtigungszugriff aktivieren“ öffnen und NEON TASKS erlauben.
- Gmail, WhatsApp und SMS lassen sich einzeln aktivieren/deaktivieren.
- Die App analysiert sichtbare Benachrichtigungstexte mit `gemini-3.1-flash-lite` und speichert nur erkannte konkrete Aufgaben in Room.
- Erkannte Aufgaben bekommen Quelle, Priorität und ein nur dann gesetztes Fälligkeitsdatum, wenn die Nachricht eine eindeutige Frist enthält.

**Datenschutz / Schlüssel:** Der API-Key wird mit Android Keystore verschlüsselt auf dem Gerät abgelegt. Da die App Gemini direkt aufruft, ist der Schlüssel bei einer technisch versierten Analyse des laufenden Geräts dennoch nicht so gut geschützt wie hinter einem eigenen Backend. Für eine öffentliche Play-Store-Version sollte ein Backend verwendet werden. Nachrichtentexte werden zur Analyse an Google Gemini übertragen; der kostenlose Tarif kann zur Produktverbesserung verwendet werden. Keine vertraulichen Inhalte damit verarbeiten.

**Einschränkungen:** Es werden nur Inhalte analysiert, die Android in einer Benachrichtigung bereitstellt. Keine vollständigen Chatverläufe oder Postfächer. Manche SMS-/Messenger-Apps verwenden andere Paketnamen oder blenden Nachrichtenvorschauen aus. Die Benachrichtigungsberechtigung muss der Nutzer manuell in Android aktivieren.
