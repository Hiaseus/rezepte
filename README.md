# Vegetarischer Wochenplan – Build und Betrieb

Die Änderungen für variable Personenzahlen und ganze Gramm sind implementiert;
ein bereits laufender älterer Container wird dadurch nicht aktualisiert.
Vor einem Upgrade bestehender Daten die Hinweise unter „Heimnetz-Betrieb“
und „Backup und Wiederherstellung“ beachten.

## Voraussetzungen und Konfiguration

Docker Engine mit Linux-Containern und Docker Compose v2 oder höher, ausreichend
Speicherplatz und ein freier Anwendungsport sind erforderlich. Auf Windows
beispielsweise Docker Desktop mit laufender Linux-Engine verwenden. Für den
ersten Build werden Internetzugriff auf die Image- und Paketregister und die
Dateien `frontend/package.json` **und** `frontend/package-lock.json` benötigt.
Der Frontend-Build muss `dist/` erzeugen, der Backend-Build eine ausführbare
Spring-Boot-Anwendung mit Hauptklasse. Die Images und der Spring-Boot-Parent
sind auf Versionen festgelegt; dessen Dependency-Management legt die Versionen
der verwalteten Java-Abhängigkeiten fest. Versionstags sind keine unveränderlichen
Image-Digests; Updates und Sicherheitsprüfung liegen beim Betreiber.

Je Umgebung eine eigene, nicht versionierte und nur für den Betreiber lesbare
Compose-Umgebungsdatei erstellen, etwa `.env.test` beziehungsweise
`.env.production`. Unter Linux z. B. `chmod 600 .env.test`; unter Windows die
Datei über NTFS-Berechtigungen auf das eigene Konto beschränken. Die folgenden
Werte sind **Platzhalter**, keine Zugangsdaten:

```dotenv
DB_NAME=wochenplan
DB_USER=wochenplan
DB_PASSWORD=HIER_EIGENES_LANGES_ZUFAELLIGES_PASSWORT_EINSETZEN
APP_BIND=127.0.0.1
APP_PORT=80
TEST_APP_PORT=18080
```

In jeder Umgebung ein eigenes zufälliges Passwort einsetzen. Für einfache
Compose-Interpolation ein langes alphanumerisches Passwort wählen; unquotierte
Sonderzeichen wie `$` werden sonst möglicherweise interpretiert. Der
Prozess-Environment hat bei Compose Vorrang vor `--env-file`: vorhandene
Variablen `DB_*`, `APP_*` und `TEST_APP_PORT` vorher entfernen bzw. bewusst
setzen. Niemals echte Zugangsdaten einchecken oder die Ausgabe von
`docker compose config` mit aufgelösten Zugangsdaten veröffentlichen. Die
Docker-Verwaltung selbst ist privilegiert; Nutzer mit Docker-Zugriff können
Containerumgebungen und Daten einsehen.

## PostgreSQL für ein lokal gestartetes Backend

`compose.local.yml` startet ausschließlich PostgreSQL, ohne Backend- oder
Frontend-Build. Docker mit Linux-Containern muss laufen. Eine nicht versionierte
`.env.local` mit eigenen Zugangsdaten anlegen (Passwortplatzhalter ersetzen):

```dotenv
DB_NAME=wochenplan
DB_USER=wochenplan
DB_PASSWORD=HIER_EIGENES_LANGES_ZUFAELLIGES_PASSWORT_EINSETZEN
DB_PORT=5432
```

Alle Befehle im Workspace ausführen:

```powershell
docker compose --env-file .env.local -f compose.local.yml config --quiet
docker compose --env-file .env.local -f compose.local.yml up -d --wait
docker compose --env-file .env.local -f compose.local.yml ps
docker compose --env-file .env.local -f compose.local.yml exec -T db sh -c 'exec psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "SELECT 1;"'
```

Die Datenbank ist ausschließlich über `127.0.0.1:5432` erreichbar; bei
Portkonflikten `DB_PORT` ändern. Das eigene Projekt `wochenplan-local-db`
verwendet das Volume `wochenplan-local-db_local_postgres_data` und keine
Betriebs- oder Compose-Testdaten. Den Projektnamen nicht für andere Umgebungen
verwenden. Bei Startfehlern `logs --tail=100 db` mit denselben Compose-Optionen
aufrufen.

Für das **auf dem Host** gestartete Backend diese Umgebungsvariablen in der
IDE-Startkonfiguration oder im startenden Prozess setzen:

* `DB_HOST=127.0.0.1`
* `DB_PORT`, `DB_NAME`, `DB_USER` und `DB_PASSWORD` wie in `.env.local`

Compose liest `.env.local` nur für seine Container; die IDE übernimmt diese
Werte nicht automatisch. `application.yml` verwendet die genannten Variablen;
Flyway verwaltet beim Backend-Start das Schema. Ein erfolgreiches `SELECT 1`
belegt die Datenbankverbindung, nicht den erfolgreichen Anwendungsstart.

```powershell
docker compose --env-file .env.local -f compose.local.yml down
```

Die Daten bleiben erhalten. Nur zum bewussten Löschen **dieser lokalen
Datenbank** zusätzlich `--volumes` verwenden. Benutzer, Passwort und
Datenbankname werden nur bei leerem Volume initialisiert; spätere Änderungen
in `.env.local` ändern vorhandene Datenbankrollen nicht automatisch.

## Isolierter lokaler Test

Dieser Stack aktiviert das Spring-Boot-Profil `DEV`; der Heimnetz-Stack unten
aktiviert `PRD`. Die beiden App-Dienste verwenden denselben festen
Containernamen `wochenplan-aktives-profil`, sodass Docker nicht beide
gleichzeitig starten kann. Vor dem Wechsel den bisherigen App-Dienst stoppen
oder entfernen; Datenbankcontainer und Volumes bleiben erhalten. Ältere
App-Container ohne diesen Namen müssen vor dem ersten Wechsel ebenfalls
gestoppt werden. Die Sperre gilt für diese Compose-Dienste auf derselben
Docker-Engine, nicht für manuell gestartete Anwendungen oder andere Rechner.

Alle Befehle im Workspace ausführen. `.env.test` unabhängig von einer
Betriebskonfiguration anlegen. `-p wochenplan-test` und die **eigenständige**
`compose.test.yml` sind bei jedem Befehl erforderlich: Sie verwenden ein
eigenes Netzwerk und Volume `wochenplan-test_test_postgres_data`, keine
Betriebsdaten und veröffentlichen ausschließlich `127.0.0.1:18080`. Den
Projektnamen nicht für den Betrieb verwenden.

```sh
docker compose -p wochenplan-test --env-file .env.test -f compose.test.yml config --quiet
docker compose -p wochenplan-test --env-file .env.test -f compose.test.yml up --build -d
docker compose -p wochenplan-test --env-file .env.test -f compose.test.yml ps
docker compose -p wochenplan-test --env-file .env.test -f compose.test.yml logs --tail=100 app
```

Bei Portkonflikt `TEST_APP_PORT` in `.env.test` ändern und entsprechend die
Browser-URL anpassen. `http://127.0.0.1:18080/` öffnen. Manueller Rauchtest:

1. Rezept für vier Portionen mit 400 g Tomaten und Zubereitung erfassen,
   prüfen und ohne Vegetarisch-Checkbox speichern.
2. Wochenplan ab einem gültigen Datum mit diesem Rezept an sieben Tagen
   speichern. Für einen Tag zwei und für die übrigen sechs Tage jeweils
   drei Personen wählen. Tage und Einkaufsliste kontrollieren: 200 g für
   zwei, 300 g für drei und insgesamt 2000 g.
3. Plan erneut öffnen, Rezeptmenge auf 800 g ändern und Plan nochmals öffnen.
   Die Personenzahlen müssen erhalten bleiben; angezeigt werden 400 g,
   600 g und insgesamt 4000 g. Nach Neustart erneut prüfen.

`pg_isready` meldet nur die Datenbankbereitschaft; Anwendungsstart und Flyway
müssen zusätzlich über Logs und Browser überprüft werden. Ein Fehler oder eine
Neustartschleife bedeutet keinen erfolgreichen Start.

```sh
# Stoppt und entfernt Container/Netzwerk, erhält das Testvolume:
docker compose -p wochenplan-test --env-file .env.test -f compose.test.yml down
# Nur wenn alle Testdaten bewusst gelöscht werden sollen:
docker compose -p wochenplan-test --env-file .env.test -f compose.test.yml down --volumes
```

`--volumes` niemals mit dem Betriebsprojekt ausführen. Ohne `--volumes`
bleiben Testdaten für den nächsten Test erhalten. Wenn das Image bereits
gebaut und das PostgreSQL-Image lokal vorhanden ist, lässt sich der Neustart
ohne `--build` auch ohne Internet durchführen; der Link-Import benötigt
dagegen Netzwerk und die zulässigen Bedingungen der Quelle.

## Heimnetz-Betrieb

In `.env.production` insbesondere ein eigenes Passwort und `APP_BIND` auf die
konkrete private IPv4-Adresse des Hosts setzen, z. B. `192.168.1.10`;
`APP_PORT=80` ermöglicht die Adresse ohne Portangabe und ist auch der Standard,
falls `APP_PORT` nicht gesetzt ist. Die Adresse muss auf dem Host existieren.
Firewall auf vertrauenswürdige Heimnetz-Clients beschränken, keine
Internet-Portweiterleitung. HTTP ist unverschlüsselt, es gibt keine Anmeldung:
alle erreichbaren Clients können gemeinsame Daten lesen und ändern. Für ein
nicht vertrauenswürdiges Netz sind zusätzliche Authentifizierung und TLS
erforderlich; diese sind hier nicht eingerichtet.

`PRD` verwendet ein eigenes Datenbankvolume und übernimmt DEV-Daten nicht
automatisch. Eine einmalige Übernahme muss vor dem ersten Start der PRD-App
mit einem konsistenten PostgreSQL-Backup und einer Wiederherstellung in eine
nachweislich leere PRD-Datenbank erfolgen. DEV vorher anhalten, das Backup
geschützt aufbewahren und nach der Wiederherstellung Rezepte, Zutaten, Pläne
und Flyway-Historie vergleichen. Ein vorhandener PRD-Datenbestand darf nicht
ohne gesonderte Freigabe überschrieben werden. Für das Umschalten müssen
beide Umgebungen mit ihren jeweiligen Zugangsdaten konfiguriert sein.

```sh
docker compose -p wochenplan --env-file .env.production -f compose.yml up --build -d
docker compose -p wochenplan --env-file .env.production -f compose.yml ps
docker compose -p wochenplan --env-file .env.production -f compose.yml logs --tail=100 app
docker compose -p wochenplan --env-file .env.production -f compose.yml down
```

Gewünschter Aufruf: `http://rezepte/`. Hierfür muss der im jeweiligen Heimnetz
verwendete DNS-Server den Namen `rezepte` zur privaten Adresse des App-Hosts
auflösen; beispielsweise kann ein entsprechender lokaler DNS-Eintrag im Router
eingerichtet werden, sofern dieser das unterstützt. Eine DHCP-Reservierung
verhindert, dass eine spätere Adressänderung den Eintrag ungültig macht.
`localhost` bezeichnet dagegen immer das jeweilige Gerät. Die Compose-
Konfiguration kann den Router-DNS nicht automatisch konfigurieren; ohne
passenden DNS-Eintrag ist `http://rezepte/` nicht zuverlässig erreichbar.
Ein lokaler Hosts-Eintrag allein würde nur auf dem jeweiligen Gerät wirken.
Beim Test die Adresse einschließlich `http://` eingeben, damit der Browser den
kurzen Namen nicht als Suchbegriff behandelt. Ist Port 80 bereits belegt oder
die Namensauflösung nicht eingerichtet, den Konflikt beziehungsweise DNS
vorher beheben; andernfalls mit `http://<private-host-ip>:<APP_PORT>/` prüfen.

Nur der Anwendungssocket wird
veröffentlicht; PostgreSQL bleibt im Compose-Netz. Das benannte Volume
`wochenplan_postgres_data` übersteht `down` und Container-Neuerstellung.
PostgreSQL initialisiert Benutzer, Passwort und Datenbank **nur bei leerem
Volume**. Eine spätere Änderung in der Umgebungsdatei ändert bestehende
Datenbankrollen nicht automatisch. Zugangsdatenrotation gesondert in PostgreSQL
durchführen und Anwendungskonfiguration synchron anpassen.

Flyway migriert beim Start; der konfigurierte Nutzer muss das Schema, die
Flyway-Historie und die von Migrationen benötigten Objekte anlegen und ändern
dürfen. Beim mit Compose neu initialisierten PostgreSQL ist dies der
initiale Datenbankbesitzer. Für externe Datenbanken `DB_HOST`, `DB_PORT`,
`DB_NAME`, `DB_USER` und `DB_PASSWORD` direkt der Anwendung übergeben und
diese Rechte vorab sicherstellen. Änderungen an einer bestehenden Datenbank
vorher sichern. Bei Migrationfehlern Logs prüfen, Ursache beheben und erst
dann erneut starten; keine erfolgreiche Verfügbarkeit annehmen.

Für das Upgrade auf die Version mit variabler Personenzahl alle alten
Anwendungsinstanzen und schreibenden Clients stoppen und ein konsistentes
Backup einschließlich Wiederherstellungsprobe erstellen. Danach neue Version
bauen, Migration und Oberfläche prüfen und nur noch aktualisierte Clients
verwenden. Vorhandene Planeinträge erhalten drei Personen; frühere
Vegetarisch-Kennzeichnungen bleiben technisch erhalten, schränken aber die
Planbarkeit nicht mehr ein.

Alte Clients können Pläne ohne Personenzahl nicht mehr speichern. Nach der
Migration darf auch die alte Serverversion nicht einfach wieder gestartet
werden: Ein Rückweg benötigt ein vorher geprüftes Backup oder einen explizit
geplanten Rückweg. Daten, die seit dem Backup entstanden sind, müssen bei
einer Wiederherstellung gesondert behandelt werden.

## Backup und Wiederherstellung

Regelmäßig ein konsistentes PostgreSQL-Backup mit `pg_dump` erzeugen, geschützt
und getrennt vom Docker-Host aufbewahren. Beispiel für Linux/macOS-Shell; der
Ausgabepfad muss existieren und darf nicht im Repository liegen:

```sh
docker compose -p wochenplan --env-file .env.production -f compose.yml exec -T db \
  sh -c 'exec pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Fc' > /sicherer/pfad/wochenplan.dump
```

Auf Erfolg/Exit-Code und Dateigröße achten; ein fehlgeschlagenes Kommando kann
eine leere Datei hinterlassen. Das Backup enthält persönliche Daten. Eine
Wiederherstellung regelmäßig **zuerst in einer isolierten Datenbank** mit
passender PostgreSQL-Version und passender Anwendungsversion proben. Beispiel
für die isolierte Testumgebung: Die folgenden Befehle **löschen das gesamte
public-Schema der Testdatenbank**:

```sh
docker compose -p wochenplan-test --env-file .env.test -f compose.test.yml stop app
docker compose -p wochenplan-test --env-file .env.test -f compose.test.yml exec -T db \
  sh -c 'exec psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "DROP SCHEMA public CASCADE; CREATE SCHEMA public;"'
docker compose -p wochenplan-test --env-file .env.test -f compose.test.yml exec -T db \
  sh -c 'exec pg_restore --exit-on-error --single-transaction --no-owner -U "$POSTGRES_USER" -d "$POSTGRES_DB"' < /sicherer/pfad/wochenplan.dump
docker compose -p wochenplan-test --env-file .env.test -f compose.test.yml up -d app
```

Beim Einspielen produktiver Daten in eine Testumgebung gelten dieselben
Zugriffsschutzanforderungen wie im Betrieb. Nach erfolgreicher Probe Rezepte,
Pläne und Flyway-Historie prüfen. Bei produktiver Rücksicherung vorab
Anwendung stoppen, Ziel und Datenverlust ausdrücklich prüfen, aktuelles
Backup sichern und erst dann analog im richtigen Projekt wiederherstellen.
Das Löschen des Schemas und die Rücksicherung sind getrennte Schritte: Bei
Fehler bleibt das Schema leer; Anwendung nicht starten, sondern Fehler beheben
und erneut einspielen.

## Automatisierte Entwicklerprüfungen

Mit Python 3 und dem Compose-Plugin prüft `python scripts/check_compose.py`
die statische Konfiguration und die Isolation; ein Docker-Daemon ist dafür
nicht erforderlich. Dies ersetzt keinen realen Containerstart.

Mit lokal installiertem Java 21 und Maven:

```sh
mvn -f backend/pom.xml test
```

Frontend-Tests gemäß dessen eigener Projektkonfiguration getrennt ausführen.
Der Docker-Build überspringt absichtlich Tests; `mvn test` ist daher kein
Ersatz für den Compose-Rauchtest und umgekehrt. PostgreSQL-Integrationstests
werden ohne `POSTGRES_TEST_URL` übersprungen. Für diese Tests zusätzlich
`POSTGRES_TEST_URL`, `POSTGRES_TEST_USER` und `POSTGRES_TEST_PASSWORD` im
aufrufenden Prozess setzen und ausschließlich eine eigens dafür bestimmte
Testdatenbank verwenden. Die Tests legen Daten an und entfernen sie nicht
selbst; niemals eine Betriebsdatenbank verwenden.
