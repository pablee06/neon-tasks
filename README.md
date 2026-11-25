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
