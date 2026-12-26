# Backend: Validierung und Prüfungen

Rezeptportionen und Zutatenmengen sind positive Dezimalzeichenketten ohne
Exponent mit höchstens je 12 Vor- und Nachkommastellen. Namen sind höchstens
255 Zeichen lang, Einheiten 40, Zubereitung 20000, Quellen-URL 2048 und
Quellenhinweis 5000; ein Rezept enthält 1–200 Zutaten. IDs in Zuordnungen
haben höchstens 64 Zeichen, Versionen sind nicht negative Long-Werte.
Das Startdatum einschließlich des siebten Tags liegt in den Jahren 0001–9999.
Jeder Planeintrag benötigt eine JSON-Ganzzahl `personCount` von 1 bis
2147483647; Fehler beziehen sich auf den Arrayindex der Anfrage. Alte
Rezeptkennzeichnungen werden ignoriert. Die Datenbank bewahrt ihre Altwerte.

Der Rechenkern summiert exakte Brüche vor der Anzeige. Nur exakt `g` wird
auf ganze Gramm gerundet; andere Einheiten behalten drei Nachkommastellen.
Rezeptmengen bleiben unverändert. Planlesen verwendet REPEATABLE READ;
Schreibvorgänge sperren Referenzen geordnet und sind atomar versioniert.

`mvn test` führt alle Tests aus. PostgreSQL-Tests werden nur mit gesetztem
`POSTGRES_TEST_URL`, `POSTGRES_TEST_USER` und `POSTGRES_TEST_PASSWORD`
ausgeführt. Die URL muss eine eigens gestartete, ausschließlich für Tests
bestimmte leere PostgreSQL-Datenbank bezeichnen: Tests legen Daten und
Migrationstests temporäre Schemas an. Niemals Betriebsdaten verwenden.
Der Migrationstest migriert echte V1-Daten erst nach dem Einfügen nach V2,
prüft auch Alt-`false`, Planreferenzen, Constraints und einen Flyway-Neustart.

## Lauf vom 26. Dezember 2026

`mvn test` mit Maven 3.9.11, JDK 25 (Java-21-Ziel) und eigenem
PostgreSQL-16-Container: **99 Tests erfolgreich, keine übersprungen**.
Der Container und sein anonymes Volume wurden anschließend entfernt.
Geprüft wurden unter anderem befülltes V1→V2, frisches Schema, HTTP,
Rücklesen, Versions-/Referenzfehler, konkurrierende Schreibvorgänge und
Rundungsgrenzen. Nicht geprüft: Frontend-/Browser-Integration, Upgrade realer
Betriebsdaten, Backup/Wiederherstellung und Linux-Releasebetrieb. Altclients
ohne `personCount` benötigen das neue Frontend; Rollback erfordert einen
vorher abgestimmten Wiederherstellungsplan (siehe Architektur).
