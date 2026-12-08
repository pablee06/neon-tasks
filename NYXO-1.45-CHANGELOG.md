# NYXO 1.45 · Build 46

## Build-Korrekturen
- Room-Datenbankabfrage für den WAL-Checkpoint auf die SupportSQLiteDatabase-API angepasst.
- Suspend-Aufrufe aus Default-Parameterwerten entfernt; Standardwerte werden in separaten suspendierenden Überladungen aufgelöst.
- Bestehende Funktionsaufrufe ohne Argumente sowie Aufrufe mit expliziter Aufgabenliste bleiben unterstützt.

