# NYXO Downloadseite

GitHub Pages für dieses Repository aktivieren:

1. Repository `pablee06/neon-tasks` öffnen.
2. **Settings → Pages** öffnen.
3. Source: **Deploy from a branch**.
4. Branch: `main`, Ordner: `/docs`.
5. Speichern.

Die Website fragt `https://api.github.com/repos/pablee06/neon-tasks/releases/latest` ab und verlinkt automatisch die erste `.apk`-Datei im neuesten Release. Der Workflow `.github/workflows/build-apk.yml` veröffentlicht diese Datei nach erfolgreichem Build.
