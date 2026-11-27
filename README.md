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

## Mehrere Aufgaben aus einer Nachricht

Die Gemini-Analyse kann mehrere voneinander unabhängige Aufgaben aus einer einzelnen E-Mail oder Nachricht erkennen. Gemini liefert dafür ein `tasks`-Array; jede Aufgabe wird separat mit eigener Frist, Priorität und Kategorie gespeichert und einzeln protokolliert/notifiziert. Reine Informationen und bloße Terminhinweise sollen weiterhin keine Aufgaben erzeugen. Die Duplikaterkennung verwendet die jeweilige Aufgabenidentität innerhalb der Nachricht, damit mehrere Aufgaben aus derselben Nachricht nicht gegenseitig blockiert werden.


## Bestätigung bei mehrdeutigen Nachrichten (Version 1.4)

Kurze Aussagen oder Selbstnotizen wie „Geh jetzt ins Gym“ werden nicht automatisch als Aufgabe gespeichert. Gemini kann sie als mögliche Aufgabe einstufen und eine Benachrichtigung mit „Als Aufgabe speichern“ und „Keine Aufgabe“ anzeigen. Erst nach Bestätigung wird der Eintrag in die Aufgabenliste übernommen. Eindeutige, ausdrücklich an den Nutzer gerichtete Arbeitsaufträge werden weiterhin automatisch verarbeitet.

## Nachrichtenbasierte Debug-Historie (Version 1.5)

Das Debug-Protokoll gruppiert technische Ereignisse anhand der Trace-ID zu einem Eintrag pro eingehender Nachricht. Die Übersicht zeigt Quelle (Gmail, WhatsApp, SMS oder System), Empfangszeit und Verarbeitungsstatus. Ein Eintrag kann aufgeklappt werden und enthält den lokalen Nachrichtentext sowie Zeitstempel, Gemini-Modellversuche, HTTP-Status, Serverantwort, Klassifikation, Task-Ergebnisse und Fehlerdetails. Wiederholungsversuche aktualisieren den Status desselben Eintrags. Der API-Key wird nicht protokolliert. Nachrichtentexte und Serverantworten werden lokal gespeichert; Debug-Exporte können deshalb private Inhalte enthalten.

## Kalender-Erkennung aus Nachrichten (Version 2.1)

- Erkennt Gemini in Nachrichten konkrete Termine und datierte Aufgaben, zeigt vor dem Eintragen eine Bestätigungsbenachrichtigung.
- Übernimmt Datum und, wenn vorhanden, Start-/Endzeit sowie Ort in den Android-Kalender. Ohne Uhrzeit wird ein ganztägiger Termin angelegt.
- Verknüpft bestätigte Einträge lokal mit Nachrichtenquelle und Absender, damit spätere Nachrichten zum selben Gespräch den Eintrag eindeutig aktualisieren oder bei ausdrücklicher Absage löschen können.
- Wenn eine datierte Aufgabe und ein passender Kalendereintrag gemeinsam geändert werden, werden beide Einträge synchronisiert.
- Kalenderänderungen werden nur für Einträge ausgeführt, die NYXO zuvor aus genau diesem Gespräch angelegt hat; unsichere Änderungen werden nicht übernommen.
