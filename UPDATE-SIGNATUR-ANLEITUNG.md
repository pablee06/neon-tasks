# NYXO – dauerhaft signierte Updates

Die App-ID bleibt `de.neontasks`; die Room-Datenbankdatei bleibt `neon_tasks.db`. Ein normales Update mit gleicher Signatur und Paket-ID behält App-Daten. Die aktuelle Versionsnummer steht in `app/build.gradle.kts`.

## Einmalige Einrichtung der dauerhaften Signatur

In GitHub im Repository: **Settings → Secrets and variables → Actions → New repository secret**. Lege diese vier Secrets an:

- `NYXO_KEYSTORE_BASE64`: kompletter Inhalt der Datei `NYXO_KEYSTORE_BASE64.txt`
- `NYXO_KEYSTORE_PASSWORD`: Passwort aus der mitgelieferten privaten Schlüsseldatei
- `NYXO_KEY_ALIAS`: `nyxo`
- `NYXO_KEY_PASSWORD`: Passwort aus der mitgelieferten privaten Schlüsseldatei

Die Datei `nyxo-upload-key.jks` ist der private Signaturschlüssel. Bewahre sie sicher und dauerhaft auf. Nicht in ein öffentliches GitHub-Repository hochladen und nicht verlieren. Die Datei und Base64-Textdatei werden separat mitgeliefert, nicht in diesem Quellcode-ZIP.

Danach GitHub Actions starten. Alle zukünftigen APKs müssen mit genau diesem Schlüssel signiert werden.

## Wichtiger Hinweis zur bereits installierten App

Ein Update funktioniert nur, wenn der Signaturschlüssel exakt dem Schlüssel der installierten App entspricht. Die vorherige Workflow-Datei baute `assembleDebug` auf einem frischen GitHub-Runner ohne gespeicherten Debug-Keystore. Dadurch konnte bei jedem Build ein anderer Debug-Schlüssel entstehen. Den privaten Schlüssel einer bereits signierten APK kann man nicht aus der APK zurückgewinnen.

Deshalb kann ich nicht garantieren, dass die erste APK mit diesem neuen, dauerhaft gespeicherten Schlüssel über jede bisher installierte Version installiert werden kann. Wenn Android „App nicht installiert“ oder „Signatur stimmt nicht überein“ meldet, muss einmalig ein Wechsel auf die neue Signatur erfolgen. Vorher Daten exportieren/sichern, falls die App dies unterstützt. Nach diesem einmaligen Wechsel bleiben Daten bei Updates mit diesem Schlüssel erhalten.

Kein Build wurde hier ausgeführt; die APK muss über GitHub Actions gebaut und geprüft werden.
