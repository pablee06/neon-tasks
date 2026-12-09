# NYXO

Android/Kotlin-Aufgabenverwaltung mit optionaler Gemini-Nachrichtenanalyse.

## Tabs
- **Aufgaben**: normale To-do-Verwaltung, Aufgaben hinzufügen, abhaken und löschen.
- **Plan**: lokale Übersicht und Sortierung offener Aufgaben.
- **Kalender**: Kalenderansicht und Kalenderintegration.
- **KI-Zentrale**: Statusübersicht, Gemini-Modell, Nachrichtenquellen, Datenschutzstatus, letzte KI-Verarbeitungsvorgänge und persistenter Gemini-Chat mit Gesprächsverlauf, Rückfragen, Datei-Anhängen (PDF, DOCX, TXT, MD, CSV, JSON, XML, HTML) und direkten Aufgaben-/Kalenderaktionen.
- **Inbox**: dauerhaft gespeicherte Entscheidungen mit Offen-, Übernommen- und Ignoriert-Verlauf.
- **System**: Gemini API-Key, Quellen-Schalter, Benachrichtigungszugriff und technische Einstellungen.

## Debugprotokoll
In Einstellungen kann die ausführliche Protokollierung eingeschaltet werden. Dann werden der tatsächlich gesendete Gemini-Request-Body (einschließlich Nachrichtentext) und die rohe Antwort lokal auf dem Gerät protokolliert. Ohne diese Option werden nur Metadaten protokolliert. Der API-Key wird nie geloggt. Die Logs können in der App angesehen, aktualisiert und gelöscht werden.

**Datenschutz:** Ausführliche Logs können private Nachrichteninhalte enthalten. Nur bei Bedarf aktivieren und nach dem Debuggen löschen. Nachrichtentexte werden für die KI-Analyse an Google Gemini übertragen.

## Build
Im GitHub-Repository den Workflow `Build NYXO APK` ausführen. Das Artefakt `NYXO-APK-v<Version>` enthält die Debug-APK.

## Hinweise
- Für Gemini ist ein gültiger API-Key erforderlich.
- Die App kann nur Nachrichtentexte analysieren, die in Android-Benachrichtigungen verfügbar sind.
- Ein Debug-APK-Build ist nicht automatisch für die Veröffentlichung im Play Store geeignet.
- Der API-Key ist lokal mit Android Keystore verschlüsselt. Für eine öffentliche Verteilung sollte ein Backend verwendet werden, damit kein persönlicher API-Key in einer APK liegt.

## NYXO – Nachrichtenverarbeitung (aktualisiert)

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

## Version 1.10 (versionCode 11)
- Gemini erhält bis zu 50 offene Aufgaben aus allen Nachrichtenquellen als Kontext, damit kanalübergreifende Bezüge erkannt werden können.
- Die KI darf weiterhin nur Aufgaben-IDs aus diesem Kontext ändern.
- Neue Aufgaben erhalten eine KI-bewertete Priorität (0 niedrig, 1 normal, 2 hoch).
- Zusätzlicher Duplikatabgleich anhand von normalisiertem Titel, Fälligkeit und Kategorie.
- Bestehende Room-Datenbankstruktur bleibt unverändert; keine Migration erforderlich.

## NYXO 1.11

- Gesprächskontext desselben Absenders wird quellenübergreifend aus WhatsApp, SMS und Gmail zusammengeführt.
- Kalendertermine werden als Kontext an Gemini übergeben; erkannte Änderungen erscheinen zuerst als Bestätigungsbenachrichtigung.
- Kalenderänderungen werden nur nach Bestätigung übernommen. Wiederkehrende Termine, nicht bearbeitbare Kalender und zwischenzeitlich geänderte Termine werden blockiert.
- Unklare Änderungen erzeugen eine Rückfrage-Benachrichtigung, statt stillschweigend etwas zu verändern.
- Aufgabenprioritäten werden von Gemini nicht mehr ausgewertet oder gespeichert. Das alte Datenbankfeld bleibt ausschließlich erhalten, damit bestehende Installationen ohne Datenverlust aktualisiert werden können.
- Versionsnummer: 1.11 (VersionCode 12).


## Version 1.14 (versionCode 15)

- Entfernt: Erkennung ausgehender WhatsApp-Nachrichten über Android-Bedienungshilfen. Der AccessibilityService, seine Manifest-Registrierung, Konfiguration und Einstellung wurden entfernt. Eine alte gespeicherte Aktivierung wird beim Start gelöscht.
- Bleibt erhalten: Eingehende WhatsApp-Nachrichten über Android-Benachrichtigungen sowie Gmail- und SMS-Erkennung.
- Neuer Tab **Plan**: lokale Übersicht offener Aufgaben mit geschätztem Zeitaufwand, Aufgaben für kurze Zeitfenster, zuhause machbaren Aufgaben und einer transparenten Reihenfolge nach Frist und Dauer. Der Plan erstellt keine erfundenen Kalendertermine.
- Bestehende Datenbankstruktur und vorhandene Aufgaben bleiben unverändert.

## Version 1.15 (versionCode 16)
- Neues NYXO-Designsystem mit dunklem Navy-Hintergrund, Cyan-/Violett-Akzenten und zurückhaltenden Glass-/Glow-Elementen.
- Neue System-Kopfzeile und untere Navigation für Aufgaben, Plan, Kalender und System.
- Aufgabenübersicht mit hervorgehobenem Tagesfortschritt, Schnell-Erfassung, klareren Aufgaben-Karten und verbessertem Leerzustand.
- Plan-, Kalender- und Einstellungen-Ansichten an die neue Farbwelt angepasst.
- Android-Startbildschirm-Widget optisch an das NYXO-Design angepasst.
- Bestehende Datenbank-, Aufgaben-, Gemini-, Benachrichtigungs-, Kalender-, Regel- und Widget-Aktionen bleiben erhalten.


## Version 1.16 (versionCode 17)
- Neuer eigener Tab **KI-Zentrale** als Dashboard für den KI-Status und die Nachrichtenverarbeitung.
- Zeigt an, ob ein Gemini-API-Key hinterlegt ist, welches Modell ausgewählt ist und ob mindestens eine Nachrichtenquelle aktiviert wurde.
- Übersicht über erfolgreiche Verarbeitungen, Fehler, laufende Vorgänge sowie offene und erledigte Aufgaben.
- WhatsApp-, Gmail- und SMS-Quellen sowie der Status der lokalen Pseudonymisierung werden sichtbar dargestellt.
- Die letzten zwölf KI-/Systemvorgänge können direkt in der KI-Zentrale aufgeklappt werden, einschließlich Nachrichtentext, Trace-ID und technischer Details.
- Der bisherige Einstellungsbereich bleibt als **System** erhalten. Datenbank und bestehende Aufgaben bleiben unverändert.


## Version 1.17 (versionCode 18)
- Neue Benachrichtigungszentrale mit den Bereichen Offen, Übernommen und Ignoriert.
- Erkannte manuell zu bestätigende Aufgabenentscheidungen werden dauerhaft lokal gespeichert und bleiben nach dem Wegwischen der Android-Benachrichtigung verfügbar.
- Aufgaben können in der App übernommen oder ignoriert werden; Android-Aktionsschaltflächen aktualisieren denselben Entscheidungsstatus.
- Room-Datenbankmigration 7→8 ergänzt die Tabelle `pending_decisions`; vorhandene Aufgaben und Daten bleiben erhalten.


## NYXO 1.18 (versionCode 19)
- Benachrichtigungszentrale visuell gegliedert: kompakte Übersicht offener Entscheidungen, Statuszähler und klarere Entscheidungs-Karten.
- Aufgabenmetadaten wie Kategorie, Fälligkeit und geschätzte Dauer werden in Entscheidungskarten besser lesbar angezeigt.
- Navigation zeigt die offene Anzahl an Entscheidungen direkt am Inbox-Eintrag.
- Benachrichtigungsaktionen markieren Entscheidungen erst nach erfolgreicher Aufgabenpersistenz als übernommen. Veraltete Aktionsaufrufe werden abgefangen.
- Keine neuen Produktfunktionen; Fokus auf Übersichtlichkeit und verlässlichere Statusführung.


## NYXO 1.19 (versionCode 20)
- Debug-Protokolle speichern eingehende Absender und Nachrichtentexte nur noch pseudonymisiert.
- Die Pseudonymisierung greift bereits beim Eingang in die Protokollierung und damit vor Speicherung in den exportierbaren Debug-Einträgen sowie vor der Ausgabe des Nachrichteneingangs in Logcat.
- Bestehende Aufgaben, Benachrichtigungsentscheidungen und Datenbankschema bleiben unverändert; es ist keine Datenbankmigration erforderlich.

## NYXO 1.22 (versionCode 22)
- Duplikatprüfung und Speicherung automatisch erkannter Aufgaben laufen jetzt in einer Room-Transaktion. Dadurch können parallel verarbeitete Nachrichten nicht mehr gleichzeitig dieselbe offene Aufgabe anlegen.
- Die Übernahme einer Entscheidung prüft zusätzlich auf bereits vorhandene offene Aufgaben mit gleichem Titel, Fälligkeitsdatum und Kategorie. Bereits vorhandene Aufgaben werden nicht erneut angelegt; die Entscheidung wird trotzdem korrekt als übernommen markiert.
- Dieselbe Duplikatbehandlung gilt sowohl für die In-App-Benachrichtigungszentrale als auch für Android-Benachrichtigungsaktionen.
- Versionsanzeige in der App auf 1.20 aktualisiert. Keine Datenbankmigration erforderlich.


## NYXO 1.22 (versionCode 22)

- Hintergrundverarbeitung benötigt eine aktive Netzwerkverbindung.
- Fehlgeschlagene Nachrichten bleiben dauerhaft in der lokalen Warteschlange und werden nicht automatisch gelöscht.
- Verarbeitungsstatus und letzter Fehler werden in Room gespeichert (Migration 8 → 9).
- Unerwartete Worker-Ausnahmen werden als begrenzter Wiederholungsversuch behandelt.
- Beim Verbinden des Benachrichtigungsdienstes werden gespeicherte, noch nicht endgültig fehlgeschlagene Nachrichten wieder in WorkManager vorgemerkt.
- Worker-Abbruch wird an WorkManager weitergereicht, statt als fachlicher Fehler behandelt zu werden.


## NYXO 1.22 – Aufgabenverwaltung

- Aufgaben im Widget lassen sich direkt antippen, um sie als erledigt/offen umzuschalten.
- Widget-Aktionen verwenden ein atomares Datenbank-Update.
- Der Widget-Aktionsreceiver ist explizit und nicht exportiert im Manifest registriert.
- Das Löschen einer Aufgabe in der App benötigt eine Bestätigung.
- Keine Datenbankmigration erforderlich.


## NYXO 1.23 – Kalenderberechtigungen und Termin-Schutz

- Der Kalender kann bereits mit reinem Lesezugriff angezeigt werden. Schreibzugriff wird separat und erst bei Bedarf angefordert.
- Fehlender Schreibzugriff verhindert nicht mehr die Anzeige vorhandener Termine.
- Vor einer bestätigten Terminänderung prüft NYXO jetzt zusätzlich, ob auch die Endzeit seit der Analyse unverändert geblieben ist. Veraltete Vorschläge werden dadurch eher abgewiesen, statt eine zwischenzeitliche Änderung zu überschreiben.
- Kalenderänderungen setzen sowohl Lese- als auch Schreibberechtigung voraus.
- Version 1.23 / VersionCode 24. Keine Datenbankmigration.


## NYXO 1.24 – UI- und Design-Qualität

- Versionsnummer in der App-Kopfzeile wird direkt aus `BuildConfig.VERSION_NAME` gelesen und kann dadurch nicht mehr unabhängig von der Build-Version veralten.
- Untere Navigation verwendet einheitliche Material-Symbole statt uneinheitlicher Unicode-Zeichen.
- Navigationsziele erhalten eine größere Mindesthöhe und klarere aktive Zustände.
- Aktionsbuttons in der Benachrichtigungszentrale erhalten gleich viel Platz und eine ausreichende Touch-Fläche; lange Beschriftungen dürfen umbrechen.
- Keine Datenbankmigration und keine Änderung an KI-, Kalender-, Aufgaben- oder Hintergrundlogik.
- Version 1.24 / VersionCode 25.

## NYXO 1.25 – Detailgestaltung und Lesbarkeit

- Aufgaben-Titel werden auf maximal zwei Zeilen begrenzt und sauber abgeschnitten, statt lange Einträge die Kartenbreite sprengen zu lassen.
- Zusatzinformationen zu Aufgaben sind besser lesbar und auf zwei Zeilen begrenzt.
- Abhängigkeiten und KI-Begründungen werden ebenfalls begrenzt dargestellt, damit einzelne Aufgaben nicht unverhältnismäßig groß werden.
- Der Aufgaben-Zähler verwendet die klare Bezeichnung „Offen“.
- Die Benachrichtigungszentrale hat besser lesbare Filter und gleichmäßigere Kartenabstände.
- Kalendertermine verwenden eine klarere Titel-/Detail-Hierarchie.
- KI-Aktivitätsdetails sind besser lesbar.
- Keine Datenbankänderung und keine Änderung an KI-, Kalender-, Aufgaben- oder Hintergrundlogik.
- Version 1.25 / VersionCode 26.


## NYXO 1.26 – UX-Lesbarkeit

- Kleine Beschriftungen in Aufgaben, Plan, Kalender, KI-Zentrale, Benachrichtigungszentrale und Systemeinstellungen wurden jeweils um eine typografische Stufe vergrößert.
- Die visuelle Hierarchie der Überschriften und Inhalte bleibt erhalten; die Änderung betrifft ausschließlich die Darstellung.
- Keine Datenbankmigration und keine Änderung an Aufgaben-, KI-, Kalender-, Benachrichtigungs- oder Hintergrundlogik.
- Version 1.26 / VersionCode 27.


## NYXO 1.27 (versionCode 28)

- Datenschutz: Freitext aus Diagnoseaufrufen wird nicht mehr in den In-App-Protokollen oder Logcat gespeichert.
- Diagnoseeinträge behalten Ereignistag, Zeitstempel und Trace-ID zur technischen Zuordnung.
- Ergebnisdetails, Fehlertexte, Aufgaben-/Kalendertitel und Automationsphrasen werden nicht mehr als freie Logtexte persistiert.
- Versionsnummer auf 1.27 und versionCode auf 28 erhöht.
- Keine Datenbankmigration und keine Änderung an KI-, Aufgaben- oder Kalenderlogik.

Hinweis: Bereits in älteren Versionen gespeicherte Protokolle werden durch dieses Update nicht automatisch bereinigt. Sie sollten in NYXO vor dem Update/der Weitergabe manuell gelöscht werden. Die bereits gespeicherten Logeinträge können weiterhin sensible Inhalte enthalten.


## NYXO 1.28 – Hintergrund- und Wiederherstellungszuverlässigkeit

- Die periodische Erinnerungsarbeit wird beim wiederholten App-Start nicht mehr mit `UPDATE` neu terminiert. `KEEP` erhält den bereits geplanten Lauf und verhindert, dass häufiges Öffnen der App den nächsten Erinnerungszeitpunkt immer wieder verschiebt. Beim bewussten Aktivieren nach einer Deaktivierung wird die Arbeit weiterhin neu angelegt.
- Beim Öffnen der App werden lokal gespeicherte, noch nicht endgültig fehlgeschlagene Nachrichten zusätzlich zur Listener-Wiederherstellung erneut an WorkManager übergeben. So hängt die Wiederaufnahme nach einem Prozessabbruch nicht ausschließlich davon ab, dass der Notification Listener zuerst verbunden wird.
- Die Wiederherstellung verwendet weiterhin eindeutige WorkManager-Arbeit mit `KEEP`; bereits aktive Verarbeitung wird nicht parallel dupliziert.
- Keine Room-Schemamigration. Vorhandene Aufgaben und Entscheidungen bleiben erhalten.
- Version 1.28 / versionCode 29.

Hinweis: WorkManager führt Hintergrundarbeit abhängig von Android-Systembedingungen aus. Energiesparmodus, erzwungenes Stoppen der App, fehlende Netzwerkverbindung und Hersteller-Beschränkungen können die Ausführung verzögern. Eine sofortige Ausführung zu einer exakt festgelegten Uhrzeit wird dadurch nicht garantiert.


## NYXO 1.29 – Anleitung & Hilfe

- In den bestehenden Einstellungen gibt es jetzt den Button „Anleitung öffnen“. Er öffnet ein internes, scrollbares Handbuch, ohne einen zusätzlichen Hauptnavigationseintrag anzulegen.
- Das Handbuch erklärt Ersteinrichtung, Gemini-Modell, Benachrichtigungszugriff, Inbox-Entscheidungen, Kalenderberechtigungen, Pseudonymisierung, Debug-Protokoll, Aufgaben/Widget und App-Updates.
- Die GitHub-Pages-Webseite enthält einen eigenen Navigationspunkt „Hilfe“ mit einer ausführlichen, mobiloptimierten Anleitung.
- Bestehende Aufgaben-, KI-, Kalender-, Datenbank- und Hintergrundfunktionen wurden nicht absichtlich verändert.
- Keine Datenbankmigration.
- Version 1.29 / versionCode 30.

## GitHub Release und Downloadseite

- Die Downloadseite liegt unter `docs/` und ist für GitHub Pages vorbereitet.
- Aktiviere im Repository **Settings → Pages → Deploy from a branch → main → /docs**.
- Der Workflow baut die APK mit dem in `app/build.gradle.kts` konfigurierten NYXO-Signaturschlüssel.
- Nach erfolgreicher Signaturprüfung wird die APK zusätzlich als GitHub Actions-Artefakt gespeichert und an ein GitHub Release `v<versionName>` angehängt.
- Die Website liest das neueste Release über die öffentliche GitHub-API und bietet dessen APK automatisch an.
- Für jede neue App-Version müssen `versionCode` und `versionName` in `app/build.gradle.kts` erhöht werden. Die `versionCode` muss bei Android-Updates immer größer werden.
- Die vier GitHub Actions Secrets aus `UPDATE-SIGNATUR-ANLEITUNG.md` müssen im Repository eingerichtet sein.

**Hinweis:** Der Workflow baut weiterhin `assembleDebug`, wie im bestehenden Projekt vorgesehen. Diese APK wird mit dem NYXO-Schlüssel signiert, ist aber ein Debug-Build und kein Play-Store-Release-Build.


## Manueller KI-Chat (Version 1.30)

- In der KI-Zentrale können Nutzer Text einfügen oder ein Dokument anhängen.
- Unterstützte Formate: PDF, DOCX, TXT, MD, CSV, JSON, XML und HTML; maximal 30.000 extrahierte Zeichen pro Datei.
- Der Inhalt wird lokal ausgelesen und anschließend über `GeminiTaskAnalyzer.analyzeAndSave` mit der vorhandenen Aufgabenprüfung verarbeitet.
- Aufgaben-Deduplizierung, lokale Pseudonymisierung, Debug-Trace und Bestätigungsablauf für mehrdeutige Kandidaten bleiben erhalten.
- Die Datei wird nicht dauerhaft in NYXO gespeichert; verarbeitet wird der extrahierte Text.


## NYXO 1.31 (versionCode 32)

- Der bisherige Einmal-Analysedialog wurde durch einen echten Gemini-Chat mit lokal dauerhaft gespeichertem Verlauf ersetzt. Gemini kann Rückfragen stellen und den bisherigen Gesprächskontext bei Folgeantworten berücksichtigen.
- Chatnachrichten und Dateianhänge werden lokal in Room gespeichert; Datenbankmigration 9 → 10 ergänzt die Chat-Tabelle, vorhandene Aufgaben und Entscheidungen bleiben erhalten.
- Gemini kann ausdrücklich beauftragte Aufgaben direkt in NYXO erstellen und Kalendereinträge direkt im Android-Kalender anlegen. „Trag das in den Kalender ein“ wird als Kalenderaktion behandelt und nicht als Aufgabe umformuliert.
- Kalenderaktionen benötigen eine erteilte Android-Kalender-Schreibberechtigung und einen beschreibbaren Kalender.
- Inbox-Rückfragen ohne konkrete Aufgaben-Kandidaten werden nun ebenfalls dauerhaft gespeichert und bleiben nach dem Wegwischen der Android-Benachrichtigung in der Benachrichtigungszentrale sichtbar.
- Chatverlauf und Inbox-Daten bleiben lokal auf dem Gerät. Die Gemini-Anfrage wird weiterhin über den verschlüsselten API-Key gesendet; die lokale Pseudonymisierung wird vor dem Versand angewendet.


## NYXO 1.32 – Gemini-Chat-Wiederholungen

Chat-Anfragen werden lokal einmal gespeichert und über WorkManager verarbeitet. Bei Netzwerkfehlern sowie HTTP 408, 425, 429 und 5xx erfolgen bis zu fünf Versuche mit exponentiellem Backoff ab 60 Sekunden. Statusmeldungen bleiben im lokalen Chatverlauf erhalten. Nicht vorübergehende Fehler werden nicht endlos wiederholt. Android kann Hintergrundausführungen verzögern.


## NYXO 1.33 – Diagnosegründe und vollständiges Scrollen

- Die Aufgabenansicht scrollt jetzt als eine zusammenhängende Seite. Kopfbereich, Fortschritt, Schnellerfassung und sämtliche Aufgaben bewegen sich gemeinsam.
- KI-Protokolle zeigen verständliche, datensparsame Gründe, wenn keine Aufgabe erstellt wurde (z. B. nicht aufgabenrelevant, mehrdeutig/Bestätigung nötig, Duplikat, fehlender Titel, Automatisierungsregel oder technischer Fehler).
- Der manuelle Gemini-Chat protokolliert ebenfalls, ob Aktionen geliefert und ausgeführt wurden oder warum keine Aufgabe entstanden ist. Nachrichteninhalte und API-Schlüssel werden nicht in die technischen Diagnose-Details kopiert.
- Versionsnummer: 1.33; versionCode: 34.


## NYXO 1.34 – Daily Intelligence / KI-Tagesplaner

- Der bisherige Plan-Bereich wurde um einen manuell erstellbaren KI-Tagesplan ergänzt.
- Gemini ordnet ausschließlich bereits vorhandene, offene Aufgaben anhand ihrer Fälligkeit, geschätzten Dauer, Kategorie, Aufwand, Energie, Ort und Abhängigkeiten.
- Bei erteiltem Kalender-Lesezugriff werden die heutigen festen Termine lokal aus dem Android-Kalender gelesen und pseudonymisiert als Kontext an Gemini übergeben. Die echten Termine werden zusätzlich im Plan angezeigt.
- Der Plan enthält eine Tageszusammenfassung, einen Fokus, eine begründete Reihenfolge und grobe Reihenfolge-Blöcke rund um Kalendertermine. Es werden keine freien Kalenderzeiten oder exakten Aufgaben-Uhrzeiten erfunden.
- Aufgaben-IDs werden gegen die tatsächlich offenen Aufgaben geprüft; unbekannte oder doppelte IDs aus der KI-Antwort werden verworfen. Nicht eingeplante Aufgaben bleiben sichtbar und werden nicht gelöscht.
- Der Tagesplan wird lokal für das jeweilige Datum gespeichert. Aufgaben können direkt im Plan erledigt werden.
- Der Gemini-API-Key wird aus dem bestehenden verschlüsselten Speicher gelesen; die vorhandene lokale Pseudonymisierung wird vor dem Versand angewendet.
- Keine Room-Datenbankmigration erforderlich.
- Versionsnummer: 1.34; versionCode: 35.
- Ein vollständiger Android-Gradle-Build und Gerätetest sind vor Installation noch auszuführen.


## In-App-Updates (NYXO 1.35)

- NYXO prüft in den Einstellungen über die GitHub-Releases-API, ob eine neuere stabile Version veröffentlicht wurde.
- Die App zeigt Versionsnummer und Release-Hinweise an und lädt die APK über Androids DownloadManager herunter.
- Nach abgeschlossenem Download kann der Android-Paketinstaller direkt aus NYXO geöffnet werden.
- Android verlangt gegebenenfalls einmalig die Berechtigung, dass NYXO unbekannte Apps installieren darf.
- Ein Update funktioniert nur mit derselben Signatur wie die installierte App. Die bestehende GitHub-Actions-Pipeline signiert die APK mit dem hinterlegten NYXO-Schlüssel.
- Aufgaben und Einstellungen werden bei einer normalen Installation über die bestehende App aktualisiert, nicht durch vorherige Deinstallation.


## Version 1.41 (versionCode 42)
- Die ausführliche Gemini-Protokollierung ist jetzt separat ein- und ausschaltbar.
- Standardmäßig werden keine vollständigen Request-/Response-Payloads gespeichert; technische Status- und Fehlerzusammenfassungen bleiben verfügbar.
- Bei Aktivierung werden die tatsächlich gesendeten Requests sowie rohe und geparste Gemini-Antworten lokal protokolliert.
- Die Pseudonymisierung bleibt eine unabhängige Einstellung und ist standardmäßig aktiviert.
- Die Änderungen aus dem zweiten Quellcodearchiv wurden selektiv in NYXO 1.40 übernommen, ohne die ältere Versionsnummer oder die entfernte Datenschutz-Umschaltung zurückzuholen.


## Version 1.42 (versionCode 43)
- Übernimmt das überarbeitete Website-Design aus dem zusätzlichen Quellstand.
- Behält die optionale ausführliche Debug-Protokollierung und die getrennte Pseudonymisierungseinstellung bei.

## NYXO 1.43 (versionCode 44)
- Zentraler Intelligence Core für Langzeitgedächtnis und Aufgabenabhängigkeiten.
- Aufgabenketten-Status mit freigegebenen und blockierten Aufgaben sowie Prüfung gegen zirkuläre Abhängigkeiten.
- Langzeitgedächtnis führt ähnliche Einträge zusammen und entfernt abgelaufene Einträge.
- Verschlüsselte lokale Sicherungen, automatische 24-Stunden-Sicherung, manuelle Sicherung und Wiederherstellung bei fehlender Datenbankdatei.
- Die Sicherung ist an den Android-Keystore dieser Installation gebunden und ersetzt keinen externen Export für den Fall einer Deinstallation.

## NYXO 1.45 (versionCode 45)
- Vereinheitlicht bekannte Feiertagsnamen auf deutsche Bezeichnungen und fasst doppelte Feiertagseinträge am selben Tag zusammen.
- SMS, Instagram und eBay sind einzeln schaltbare Nachrichtenquellen.
- Instagram und eBay werden über Android-Benachrichtigungen erkannt; deaktivierte Quellen werden vor der Gemini-Warteschlange verworfen.


## NYXO 1.46 (versionCode 47)
- Kalender: erweiterte Erkennung und deutsche Vereinheitlichung gängiger Feiertags- und Adventsbezeichnungen.
- Doppelte erkannte Feiertage am selben Datum werden ausschließlich in der NYXO-Anzeige zusammengeführt.
- Android-Kalendereinträge und Erinnerungen werden nicht verändert.


## NYXO 1.47 (versionCode 48)

- Eigener lokaler Feiertagskalender für Baden-Württemberg mit deutschen Feiertagsnamen und Adventssonntagen.
- Feiertage aus externen Kalendern werden in NYXO nicht zusätzlich angezeigt oder an die Gemini-Kalenderanalyse weitergereicht.
- Normale Android-Kalendertermine bleiben erhalten; externe Einträge werden nicht verändert oder gelöscht.

## NYXO 1.48 (versionCode 49)

- Feiertagskalender werden zusätzlich anhand ihrer Kalender-Metadaten (Kalendername/Konto) erkannt und vollständig aus der NYXO-Anzeige sowie dem Gemini-Kalenderkontext ausgeschlossen.
- Englische Varianten und erweiterte Feiertagstitel wie „New Year's Day (Observed)“ oder „Christmas Day“ werden zusätzlich erkannt.
- NYXO erzeugt weiterhin ausschließlich die eigenen deutschen Feiertage und Adventssonntage für Baden-Württemberg.
- Normale Termine aus anderen Kalendern bleiben erhalten; Android-/Google-Kalendereinträge werden nicht gelöscht oder verändert.


## NYXO 1.49 (versionCode 50)

- Kontextintelligenz verknüpft relevante Nachrichten über unterschiedliche Quellen hinweg anhand ihres Inhalts mit offenen Aufgaben und Gesprächsverläufen.
- Spätere Nachrichten können frühere Informationen ergänzen, Termine verschieben oder Absagen zurücknehmen; bei mehrdeutiger Zuordnung bleibt NYXO vorsichtig und fragt nach.
- Zusätzliche Informationen zu einer bestehenden Aufgabe werden als Kontextnotiz gespeichert.
- Aufgabenabsagen werden im System-Center zur Bestätigung vorgelegt und erst nach Bestätigung als abgesagt markiert. Der Verlauf bleibt erhalten, damit eine spätere Rücknahme erkannt werden kann.
- Eindeutige Kalenderabsagen werden mit Bestätigung vorgeschlagen; wiederkehrende und nicht beschreibbare Termine sind geschützt.
- Kalenderänderungen können neue Beschreibungen ergänzen und prüfen vor dem Schreiben, ob der Termin zwischenzeitlich verändert wurde.
- Gemini-Pseudonyme werden lokal wiederhergestellt, bevor die Antwort mit lokalen Aufgaben und Kalenderdaten abgeglichen wird.
