# NYXO 1.43 · Build 44

## Intelligence Core und Aufgabenketten
- `NyxoIntelligenceCore` ist jetzt der gemeinsame Einstiegspunkt für Langzeitgedächtnis und Abhängigkeitslogik.
- `TaskChainManager` löst Aufgabenabhängigkeiten gegen echte Room-Aufgaben auf, zeigt blockierte und freigegebene Aufgaben und verhindert Selbstreferenzen sowie zirkuläre Abhängigkeiten bei der Validierung.
- Der Tagesplan und die vorhandene Aufgabenverwaltung bleiben kompatibel; das bestehende Datenbankschema wird nicht verändert.

## Dynamisches Langzeitgedächtnis
- Ähnliche Einträge derselben Kategorie werden beim Speichern zusammengeführt bzw. aktualisiert statt unnötig vervielfacht.
- Abgelaufene Einträge werden bei der Kontextbildung bereinigt.
- Explizite Lösch- und Aktualisierungsschnittstellen sind im zentralen Intelligence Core verfügbar. Automatisches Speichern privater Inhalte ohne ausdrückliche Freigabe wird bewusst nicht aktiviert.

## Datensicherung
- Optionale automatische lokale Sicherung im 24-Stunden-Rhythmus.
- Manuelle Sicherung über Einstellungen.
- Sicherungen werden mit AES-GCM verschlüsselt; der Schlüssel liegt im Android-Keystore.
- Es bleiben maximal drei Sicherungsstände erhalten.
- Wenn die Room-Datenbankdatei fehlt, versucht NYXO beim Start die letzte lokale Sicherung wiederherzustellen.

## Gemini
- Der Chat besitzt bereits einen Modell-Fallback für temporäre HTTP- und Modellfehler; dieser bleibt erhalten.
- Die automatische Nachrichtenanalyse nutzt weiterhin die bestehende Free-Model-Allowlist und Fallback-Logik.
- Der Tagesplaner nutzt weiterhin das ausgewählte Modell direkt; ein vollständig gemeinsamer Netzwerk-Router für alle Gemini-Endpunkte ist noch nicht umgesetzt.

## Version und Prüfung
- Version: 1.43
- versionCode: 44
- Room-Datenbankschema unverändert (Version 11), daher keine Migration erforderlich.
- Android-Build wurde in dieser Umgebung nicht ausgeführt. Vor Veröffentlichung muss GitHub Actions den Build erfolgreich abschließen.

## Wichtiger Hinweis zur Sicherung
Die Sicherung liegt im privaten App-Speicher und ist an den Android-Keystore dieser Installation gebunden. Sie schützt vor einer beschädigten oder fehlenden Datenbankdatei innerhalb derselben Installation, aber nicht vor dem Löschen der App-Daten oder einer Deinstallation. Dafür ist ein separater Export mit vom Nutzer verwaltetem Passwort erforderlich.
