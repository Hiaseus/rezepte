# Arbeitsverlauf

Dieses Protokoll hält das Gespräch und die Entwicklung der Arbeit sinngemäß
fest. Es ist kein wörtliches Gesprächsprotokoll.

## 26. Dezember 2026

### Veröffentlichung

Der Benutzer möchte den aktuellen Stand unter dem Commit-Titel `MVP`
veröffentlichen. Generierte Python-Cachedateien und die leere Lockdatei im
Repository-Stamm gehören nicht zum Projektstand.

### Rezeptübersicht und Zubereitungsschritte

Auf Wunsch zeigt die Rezeptübersicht nur Namen; ein Klick öffnet Zutaten und
Zubereitung. Der Zubereitungstext bleibt im bisherigen Textfeld bearbeitbar,
nichtleere Zeilen werden in Detailansicht, Prüfansicht und Wochenplan als
nummerierte Schritte angezeigt. 31 gezielte Frontendtests und der Build
bestanden. Die aktualisierte Oberfläche wurde zusätzlich im Browser mit einem
vorhandenen Rezept geprüft und nutzt weiterhin die laufende temporäre
Datenbank; der bisherige Backend-Port liefert weiterhin die ältere Oberfläche.

### Lokaler Anwendungsstart

Spring Boot wurde direkt unter Windows auf Port 18080 mit einer separaten,
flüchtigen PostgreSQL-Datenbank gestartet. Die Oberfläche, die Rezept-API und
der URL-Import wurden geprüft; die gemeldete Seite ergab zwölf vollständig
erkannte Zutaten. Die neue Datenbank enthält keine bisherigen Rezepte und
ihre Daten gehen beim Stoppen des Datenbankcontainers verloren.

### Neuer Änderungsauftrag zum Rezeptimport

Ein gemeldetes Problem bei der Zutatenerkennung wurde untersucht; bei einer
Vorschau blieben sieben von zwölf Zutaten unvollständig erkannt. Der Benutzer
möchte den manuellen Browserweg und die Erweiterung entfernen, bei zählbaren
Zutaten ohne Einheit `Stück` einsetzen und Rechte-Checkbox sowie Rechtehinweis
entfernen. Auf Nachfrage sollen TLS-, Zieladress-, Robots- sowie Größen- und
Zeitprüfungen erhalten bleiben. Der Benutzer bestätigte den konkretisierten
Änderungsumfang in `SPEZIFIKATION.md`. Die Umstellung auf den URL-Import und
die Parserverbesserung wurden umgesetzt. 19 gezielte Frontendtests und 25
Backendtests bestanden; Frontend-Build und Docker-Image wurden erfolgreich
gebaut. In einer isolierten temporären Anwendung ergab die ungespeicherte
Vorschau der gemeldeten Seite zwölf vollständig erkannte Zutaten. TLS-,
Netzwerkziel-, Robots-, Größen- und Zeitprüfungen bleiben bestehen.
Der laufende ältere Container übernimmt die Änderungen nicht automatisch; ein
Neustart mit der bestehenden, durch die Organisationsrichtlinie geschützten
Umgebungskonfiguration war nicht möglich.

### Einstieg für Änderungsaufträge

Auf Wunsch wurde ein Vorschlag erarbeitet, wonach Änderungsaufträge beim
SpecificationAgent beginnen. Reine Dokumentations- und Teständerungen sind
laut Benutzer ausgenommen; bei technischer Nichtverfügbarkeit soll vor einer
Fortsetzung ohne Agent nachgefragt werden. Der Benutzer bestätigte den
Gesamtvorschlag; die gemeinsamen Arbeitsanweisungen und die Definition des
SpecificationAgent wurden entsprechend aktualisiert.

### Anwendung im Heimnetz

Der Benutzer wünscht die Erreichbarkeit auch für andere Geräte im Heimnetz.
Nach Klärung von `localhost` und dem Port entschied er sich statt
`localhost:1234/rezepte` für genau `http://rezepte`, nach Möglichkeit mit
automatischer Namensauflösung. Ob der kurze Name ohne Netzwerkkonfiguration auf
allen Geräten funktioniert, ist offen. HTTP ohne Anmeldung im
vertrauenswürdigen Netz wurde akzeptiert. Der Benutzer ergänzte anschließend
Spring-Boot-Profile `DEV` und `PRD` mit getrennten Datenbanken, exklusivem
Betrieb und einmaliger Übernahme der vorhandenen DEV-Daten nach PRD. Die
erweiterte Spezifikation wurde bestätigt; der kurze Name ist derzeit auf dem
Host nicht auflösbar.

Die Compose-Konfiguration aktiviert getrennte Spring-Boot-Profile und
verhindert mittels gemeinsamem App-Containernamen einen gleichzeitigen Start
dieser beiden Compose-App-Dienste auf derselben Docker-Engine. Für PRD ist Port
80 der Standard; die Browser-Erweiterung erkennt auch `http://rezepte`.
Profilauflösung, sieben Compose-Prüfungen und drei Erweiterungstests bestanden.
Auch ein Containerimage mit den Profilen wurde erfolgreich gebaut. Die
bisherige DEV-App läuft noch mit der alten Konfiguration und antwortet auf
Port 18080. Die Migration
und ein PRD-Start wurden nicht ausgeführt: Der Zugriff auf die bestehende
Umgebungsdatei wurde durch die Organisationsrichtlinie blockiert. Außerdem
fehlt ein auflösbarer Heimnetz-DNS-Eintrag; ein netzweiter Zugriff wurde nicht
nachgewiesen.

### Ausgangsidee

Der Benutzer möchte vier zusammenarbeitende Agenten einrichten: einen für
Spezifikationen, einen für Architektur, einen für die Umsetzung und einen für
Tests. Der SpecificationAgent soll an den ArchitectureAgent übergeben. Dieser
soll bei Bedarf mehrere DevelopmentAgents für unabhängige Aufgaben einsetzen
können; dafür kann ein günstiges Modell verwendet werden. Abschließend soll der
TestAgent die Spezifikation prüfen und weitere sinnvolle Tests erstellen.

### Gemeinsame Anweisungen

Zunächst wurde geklärt, dass GitHub Copilot in VS Code verwendet wird und die
Konfiguration nur für diesen Workspace gelten soll. Daraufhin wurde
`.github/copilot-instructions.md` mit gemeinsamen Rollen, Übergaben und
Arbeitsgrundsätzen angelegt.

### Agenten eingerichtet

Es wurden vier Agentendefinitionen unter `.github/agents/` angelegt:
SpecificationAgent, ArchitectureAgent, DevelopmentAgent und TestAgent. Ihre
Aufgaben, Übergaben und das Vorgehen bei nicht verfügbarer Delegation wurden
beschrieben. Ein bestimmtes günstiges Modell wurde nicht festgelegt. Die
Agentendateien wurden auf grundlegende Struktur und VS-Code-Diagnosen geprüft;
ein vollständiger praktischer Ablauf wurde nicht getestet.

Für Übergabe-Schaltflächen im Copilot-Harness muss laut der herangezogenen
VS-Code-Dokumentation die experimentelle Einstellung
`chat.agentHost.handoffs.enabled` aktiviert und ein neuer Chat gestartet werden.

### Rückfragen und Eskalation

Auf Wunsch des Benutzers wurde der Eskalationsweg ergänzt: DevelopmentAgent
und TestAgent wenden sich zuerst an den ArchitectureAgent; dieser gibt nicht
anderweitig klärbare fachliche Fragen an den SpecificationAgent. Der Benutzer
wird einbezogen, wenn eine Frage intern nicht verbindlich geklärt werden kann
oder seine Entscheidung beziehungsweise Zustimmung erforderlich ist.
Technische Grenzen bei der Rückfrage und mögliche manuelle Übergaben wurden
ebenfalls berücksichtigt. Der Ablauf wurde noch nicht praktisch getestet.

### Fortlaufende Dokumentation

Der Benutzer wünscht, den weiteren Gesprächs- und Arbeitsverlauf sinngemäß in
einer Markdown-Datei festzuhalten. Dieses Protokoll wurde dafür angelegt und
die gemeinsame Arbeitsanweisung entsprechend ergänzt. Auf seinen weiteren
Wunsch soll der Verlauf überwiegend grob zusammengefasst werden; Einzelheiten
werden nur festgehalten, wenn sie für das Verständnis sinnvoll sind.

### Geplante Anwendung

Als erste Idee wurden Spring Boot, Vue und ein Docker-Image für Linux sowie
der Zugriff mehrerer Personen im lokalen Netzwerk genannt. Diese Vorschläge
sind noch keine verbindlichen Vorgaben: Domäne und technische Entscheidungen
sollen erst in der ausdrücklich zu startenden Spezifikationsphase geklärt
werden. Die Agenten sollen ohne vorhabenspezifisches Wissen wiederverwendbar
sein. Die Datenbank wird bereitgestellt und von den Agenten nicht selbst

### Gemeinsame Spezifikationsgrundlage

Der SpecificationAgent soll die abgestimmten Anforderungen dauerhaft in einer
Spezifikationsdatei festhalten. Architektur, Entwicklung und abschließende Tests
verwenden diese Datei als gemeinsame Grundlage. Die Datenbank wird bereitgestellt und von den Agenten nicht selbst
erstellt.

### Spezifikationsphase begonnen

Auf ausdrücklichen Wunsch wurde die Spezifikationsphase gestartet und der
bisherige Workspace-Kontext gelesen. Domäne, Anwendungsziel und technische
Vorgaben werden mit dem Benutzer geklärt; frühere Technologieideen bleiben
bis zur Bestätigung offen. Die Architekturübergabe erfolgt erst nach Abstimmung
der Spezifikation.

Der Workspace und die Agentenanweisungen wurden erneut geprüft. Da das
fachliche Anwendungsziel weiterhin fehlt, wurde ein unabgestimmter
Spezifikationsentwurf mit offenen Fragen angelegt. Eine Architekturübergabe
steht bis zur Klärung und Zustimmung aus.

### MVP konkretisiert

Der Benutzer konkretisierte das Ziel eines vegetarischen Wochen- und
Einkaufsplans für zwei Nutzer und bestätigte den Technologierahmen
Spring Boot, Vue, Docker für Linux, PostgreSQL und Flyway. Die Spezifikation
wurde um einen prüfbaren MVP-Vorschlag, Datenannahmen, Ausschlüsse und
offene Entscheidungen ergänzt. Die Zustimmung und die Architekturübergabe
stehen noch aus.

### Entscheidungen ergänzt und Architekturübergabe vorbereitet

Der Benutzer legte sieben Hauptmahlzeiten für zwei Erwachsene und ein Kind,
geführte manuelle Rezepterfassung, gemeinsamen Betrieb im Heimnetz,
PostgreSQL als parallelen Container und die Wirkung von Rezeptänderungen auf
gespeicherte Pläne fest. Die Spezifikation wurde um überprüfbare Kriterien,
gekennzeichnete Portions- und Internetquellenannahmen sowie die
Datenmodell-Implikation ergänzt. Die Übergabe zur Architekturplanung ist
dokumentiert und kann nach der ausdrücklichen Gesamtzustimmung gestartet werden.

Nach kritischer Prüfung wurde der Gesamtstand einschließlich voller
Kinderportion, sieben aufeinanderfolgender Tage und manuellem Internetbezug
ohne automatischen Import als bestätigt festgehalten. Die Architekturphase kann
damit auf der aktualisierten Spezifikation starten.

### Spezifikation aktualisiert und Gesamtstand erneut bestätigt

Die Tomatenberechnung für drei Personen wurde mit nachvollziehbaren Beispielen
für wiederholte Rezeptverwendung ergänzt. Der technische Import eines vom
Nutzer angegebenen, öffentlich zugänglichen Rezept-Links wurde als geplanter
MVP-Umfang aufgenommen; Voraussetzungen, Nutzungsbedingungen und
Fehlerbehandlung bleiben als Architekturfragen gekennzeichnet.

Der Benutzer bestätigte am 26. Dezember 2026 ausdrücklich den aktualisierten
Gesamtstand einschließlich der korrigierten Wiederholungsberechnung und des
geplanten technischen Imports. SPEZIFIKATION.md hält diese Zustimmung fest.
Die Übergabe an den ArchitectureAgent ist mit konkretem Pfad und Prompt
vorbereitet, wird gemäß Benutzerwunsch aber nicht gestartet.

### Architekturphase gestartet

Auf ausdrücklichen Wunsch wurde die bestätigte Spezifikation als Grundlage
übernommen und ein Architekturentwurf mit Betriebs-, Import-, Daten- und
Berechnungskonzept sowie überprüfbaren Aufgaben und Abhängigkeiten erstellt.
Die Implementierung und eine unabhängige Abschlussprüfung wurden noch nicht
begonnen.

### Architekturdokumentation

Der ArchitectureAgent soll die Architekturdokumentation dauerhaft führen und
bei Bedarf verlinkte PlantUML-Dateien erstellen oder aktualisieren. Die
gemeinsamen Arbeitsanweisungen wurden entsprechend ergänzt. Architekturdokumente
sollen in `dokumentation/` erzeugt oder verschoben und bestehende Verweise
darauf aktualisiert werden.

### Lokaler Anwendungstest

Auf Wunsch des Benutzers wurden ein lokaler Anwendungstest und eine getrennte
Testdatenhaltung in Spezifikation und Architekturplanung aufgenommen. Eine
isolierte Compose-Konfiguration, Anleitung und ein Rauchtest sind für die
Umsetzung vorgesehen; sie wurden noch nicht implementiert oder ausgeführt.

### PostgreSQL für lokale Entwicklung

Eine eigenständige `compose.local.yml` stellt PostgreSQL für ein direkt lokal
gestartetes Backend bereit, mit Loopback-Port und eigenem Datenvolume.
Die README beschreibt Konfiguration, Start, Verbindungsprüfung und Beenden.
Die statische Compose-Prüfung wurde um Portfreigabe und Isolation erweitert.
Alle vier Prüfungen mit `python scripts/check_compose.py` sind erfolgreich.
Ein realer Containerstart wurde nicht ausgeführt.

Auf anschließenden Wunsch wurde die lokale Zugangskonfiguration mit einem
zufälligen Passwort erzeugt und PostgreSQL gestartet. Docker Compose meldete
den Container `wochenplan-local-db-db-1` als gesund. Die zusätzliche SQL-Prüfung
wurde durch die Organisationsrichtlinie für `.env.local` blockiert; sie wurde
nicht ausgeführt.

### Umsetzung und Integration

Nach Start der Umsetzung wurden Projektgerüst, Backend, Frontend, Import,
API-Vertrag und Compose-Konfigurationen erstellt. Die zunächst unzutreffende
Auskunft, die Implementierung habe nicht begonnen, wurde korrigiert.
Der lokale Teststack mit Anwendung und PostgreSQL antwortete auf HTTP;
Flyway migrierte das Schema. Die zusätzliche Datenbank für ein lokal
gestartetes Backend wurde gestoppt; ihr Volume bleibt erhalten.

Bei einer erneuten Prüfung bestanden 95 Backendtests einschließlich Tests
mit isoliertem PostgreSQL; die dafür temporär gestartete Testdatenbank wurde
anschließend entfernt. Der Frontend-Build und vier Compose-Prüfungen waren
erfolgreich. Drei von zwölf Frontendtests schlugen zunächst fehl; ihre
Ursachen wurden behoben. Die unabhängige Prüfung fand zusätzlich eine nicht
an den eingegebenen Import-Link gebundene Rechtebestätigung; auch diese wurde
korrigiert und mit Regressionstests abgedeckt. Bei der Nachprüfung wurde
zudem ein möglicher Entwurfsverlust beim Schließen eines laufenden Imports
gefunden und behoben. Die Grenzwerte der Rezeptfelder wurden in der Oberfläche
an die gesendeten API-Werte angepasst. Der Frontend-Testlauf umfasst zuletzt
43 erfolgreiche Tests; die unabhängige Nachprüfung der Importregression und
der zuletzt ergänzten Grenzwerte bestand mit 19 Tests.

Mit einem aktualisierten Docker-Image und separaten Testcontainern wurde der
Browserablauf für ein Rezept und einen Sieben-Tage-Plan geprüft. Nach einer
Rezeptänderung zeigte der erneut geöffnete Plan die aktualisierte Einkaufsliste;
der gespeicherte Plan blieb nach Anwendungsneustart per API abrufbar. Die
temporären Testcontainer und ihr Netzwerk wurden entfernt. Der bestehende
Compose-Teststack wurde nicht ersetzt und verwendet weiterhin sein vorheriges
Image. Die vollständige unabhängige Abnahme und weitere Betriebsprüfungen
bleiben offen, insbesondere Heimnetz-, Offline-, Import- und
Wiederherstellungsprüfungen.

### Neue fachliche Änderungswünsche

Der Benutzer wünscht Rundung auf ganze Gramm, den Verzicht auf die
Vegetarisch-Checkbox und eine variable Personenzahl, da das Kind nicht jedes
Gericht mitisst. Er wählte eine positive ganze Personenzahl je Mahlzeit mit
Vorgabe drei, kaufmännische Rundung nur für Gramm und die Anzeige `< 1 g`
für positive Mengen unter 0,5 g. Der Einkauf wird erst nach dem Addieren
gerundet; andere Einheiten behalten die bisherige Anzeige. Die Spezifikation
enthält den überarbeiteten Vorschlag; die Annahmen zu Bestand und Anzeige
sowie der aktualisierte Gesamtstand wurden ausdrücklich bestätigt. Architektur,
API und Implementierung müssen noch an die neuen Vorgaben angepasst werden.
Auf anschließenden Wunsch wurde die Architekturplanung für diese Änderungen
gestartet. Architektur und API-Zielvertrag wurden einschließlich Migration
und Rollback-Voraussetzungen ergänzt. Backend und Frontend wurden angepasst;
die Entwicklungstests meldeten 99 erfolgreiche Backend- und 48 erfolgreiche
Frontendtests. Ein isolierter Browser-Rauchtest prüfte unterschiedliche
Personenzahlen, Grammrundung, Planbearbeitung und die Neuberechnung nach
Rezeptänderung. Die dafür gestarteten Container und ihr Netzwerk wurden
entfernt; der bestehende Teststack blieb unverändert. Die unabhängige
Abschlussprüfung wurde durchgeführt.
Dabei wurden zwei zusätzliche Fehler bei bestehenden Einheiten und bei
Startdaten an der Jahresgrenze gefunden und behoben. Die unabhängige
Nachprüfung bestand mit 63 Frontendtests und erfolgreichem Frontend-Build.
Das finale Docker-Image wurde gebaut, ohne den laufenden Teststack zu ersetzen.
Die weiterhin offenen Betriebsprüfungen sind in der Architektur dokumentiert.

Während der Integration wurde die Architekturdokumentation nach
`dokumentation/ARCHITEKTUR.md` verschoben. Auf Bestätigung des Benutzers
wird der neue Speicherort übernommen.

### Architekturansichten

Der Benutzer interessiert sich für die allgemeine Architektur und, wo sinnvoll,
eine Bausteinsicht als PlantUML. Die Agentenanweisung sieht Diagramme bei
Verständnisgewinn vor; bisher sind keine PlantUML-Dateien entstanden.
Auf seinen weiteren Wunsch wurden die vorhandenen Schichten und ihre
tatsächlichen Abhängigkeiten dokumentiert sowie eine Systemübersicht und eine
Bausteinsicht als PlantUML-Quellen ergänzt. Die Darstellung unterscheidet die
pragmatische Implementierung von einer strikt entkoppelten Clean Architecture.
Diagrammbegrenzungen, Blockklammern und die neuen Dokumentationsziele wurden
geprüft. Ein PlantUML-Renderer war lokal nicht verfügbar; Syntax und Darstellung
wurden deshalb nicht gerendert geprüft.
Der Benutzer ergänzte anschließend das VS-Code-Plugin `sqjian.puml`. Dieses
benötigt für die lokale Vorschau ein separates PlantUML-Programm; ein solches
Programm und Graphviz wurden nicht im PATH gefunden. Ein tatsächlicher
Rendertest über das Plugin war damit nicht möglich. Anschließend wurden beide
Diagramme mit einer temporären lokalen PlantUML-JAR und dem eingebauten
Smetana-Layout erfolgreich als SVG gerendert. Die Plugin-Vorschau selbst
wurde nicht getestet.

### Lokaler Start

Die bereits laufende lokale Anwendung wurde geprüft. PostgreSQL und
Spring-Boot-Anwendung des Compose-Projekts `wochenplan-agent-verifikation`
sind erreichbar; die Anwendung antwortet auf `http://127.0.0.1:18987/`,
und die API liefert erfolgreich eine leere Planliste.

Beim Import der traditionellen Kaspressknödel scheiterte der tatsächliche
Abruf bereits beim TLS-Handshake: Java im Docker-Container vertraut der
vorgelegten Zertifikatskette nicht. Der zunächst angezeigte Fehlercode
`ROBOTS` hatte diesen Netzwerkfehler verdeckt; die Verifikation bleibt aktiv.
Zusätzlich wurde eine Parserlücke behoben, durch die eine gültige
`Sitemap:`-Zeile in `robots.txt` als ungültig behandelt worden wäre. Dieser
separate Fehler war nicht die Ursache des beobachteten TLS-Abbruchs. In der
lokalen Datenbank wurden keine Rezepte oder Planeinträge mit dieser Quelle
gefunden.
Der Benutzer bestätigte, dass kein Rezept übernommen werden soll; die
Importmöglichkeit soll für später erhalten bleiben. Es wurde kein Rezept
angelegt.

Auf Wunsch wurde im Rezeptassistenten eine manuelle Browser-Alternative
ergänzt: sichere HTTP(S)-Quellen lassen sich in einem neuen Tab öffnen, und
der Link wird in den ungespeicherten Entwurf übernommen. Externe Seiten werden
nicht eingebettet oder automatisch ausgelesen; die Eingabe erfolgt manuell.
Der Frontend-Fokustest bestand mit 17 Tests, der TypeScript-Check und
Produktionsbuild waren erfolgreich. Der lokale Compose-App-Container wurde
aktualisiert und antwortet weiterhin mit HTTP 200.

### Aktive Browserseite als Rezeptentwurf

Für den gewünschten Ein-Klick-Import wurde eine Chrome-/Edge-Erweiterung mit
`activeTab`-Zugriff ergänzt. Erst nach Klick und Rechtebestätigung liest sie
JSON-LD-Rezeptdaten der aktiven Seite, lässt sie vom vorhandenen begrenzten
Rezeptparser prüfen und öffnet die Vorschau als bearbeitbaren, ungespeicherten
Entwurf in der lokalen App. Der Browserweg ruft die Rezeptseite serverseitig
nicht ab; die TLS-Prüfung bleibt unverändert. API-Vertrag, Installationshinweis
und gezielte Parser-, Service-, App- sowie Datenformat-Tests wurden ergänzt.
Die gezielten Backendtests (12), alle Frontendtests (68), der Typecheck,
Produktionsbuild und Docker-Image-Build waren erfolgreich. Nach dem Image-Neubau
startete der Compose-App-Container, scheiterte aber bei der PostgreSQL-
Passwortauthentifizierung; die Datenbank meldete sich als gesund. Ursache ist
die Abweichung zwischen dem in der bestehenden Datenbank gespeicherten
Passwort und der aktuellen App-Konfiguration. Der Benutzer wählte ausdrücklich
die Löschung und Neuinitialisierung des Datenbank-Volumes. Diese wurde noch
nicht ausgeführt, weil der Compose-Zugriff auf `.env.local` durch die
Organisationsrichtlinie blockiert ist. Die Erweiterung muss im Browser manuell
als entpackte Erweiterung geladen werden; Ende-zu-Ende ist daher noch nicht
geprüft.

### URL-Import nach Änderung der Netzwerkumgebung

Nach Angabe des Benutzers wurde Zscaler ausgeschaltet. Der Container prüfte
daraufhin die Zertifikatskette der zuvor getesteten Rezeptseite erfolgreich;
eine URL-Importvorschau lieferte zwölf Zutaten und vier Prüfhinweise. Die
Vorschau wurde nicht als Rezept gespeichert. Die Zertifikatsprüfung blieb
aktiv; eine Änderung am Vertrauensspeicher wurde nicht vorgenommen.
