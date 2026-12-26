# Architekturentwurf: Vegetarischer Wochen- und Einkaufsplan

Stand: 26. Dezember 2026  
Grundlage: `../SPEZIFIKATION.md`, ausdrücklich bestätigter Gesamtstand.
Status: Die bestätigten Änderungen sind in Backend und Frontend implementiert.
Der Schnittstellenvertrag steht in `../API-VERTRAG.md`; die unabhängige
Prüfung der Änderungen ist erfolgt. Der bestehende laufende Compose-Teststack wurde
nicht aktualisiert und verwendet weiterhin die vorherige Version.

Am 26. Dezember 2026 liefen 95 Backendtests einschließlich HTTP-,
PostgreSQL- und Konkurrenztests mit einer eigens gestarteten, danach
entfernten Testdatenbank erfolgreich. Die damalige Prüfung verwendete Java 25 mit
Java-21-Ziel; der Docker-Build kompilierte mit Java 21. Der lokale
Compose-Teststack beantwortete einen HTTP-Aufruf und migrierte das Schema.
Ein Browser-Rauchtest der wesentlichen Abläufe gelang außerdem mit einem
frisch gebauten Image und einer separaten, anschließend entfernten
Testdatenbank. Für die neuen Änderungen meldeten die Entwicklungstests
99 erfolgreiche Backendtests einschließlich PostgreSQL-Migration sowie
63 erfolgreiche Frontendtests nach unabhängiger Nachprüfung von zwei weiteren
Randfällen.
Ein neuer Browser-Rauchtest mit getrennten
Containern prüfte variable Personenzahlen, Grammanzeige, Planbearbeitung und
Rezeptänderung; einzelne Betriebsprüfungen bleiben offen.

## 1. Zielbild und Grenzen

Eine gemeinsame Webanwendung im privaten Heimnetz: Vue im Browser kommuniziert
über dieselbe Origin mit einer modular aufgebauten Spring-Boot-Anwendung.
Diese hält Rezepte und Wochenpläne in PostgreSQL; Flyway verwaltet das Schema.
Die Anwendung wird mit Docker Compose unter Linux betrieben. Der URL-Import
ruft externe Seiten serverseitig ab. Manuelle Erfassung und Planung benötigen
kein Internet.

Bewusst kein Microservice-System, keine externe KI und kein zusätzliches
Suchsystem: Für zwei Nutzer wären Betriebs- und Konsistenzaufwand unnötig.
Es gibt keine Rezeptlöschung, historischen Snapshots, Einheitenumrechnung,
Synonymerkennung oder automatische Prüfung der vegetarischen Eignung.

## 2. Komponenten und Betrieb

Die Diagramme zeigen den implementierten Stand, nicht ein künftiges Zielbild:

* [Systemübersicht und Betrieb (PlantUML)](./systemuebersicht.puml)
* [Bausteine und Abhängigkeiten (PlantUML)](./bausteinsicht.puml)

```text
Browser A/B -- Heimnetz HTTP --> Spring Boot (Vue-Assets + /api)
                                    |                   |
                                    v                   v
                              PostgreSQL          öffentliche Rezeptseite
                              persistentes        nur beim Importversuch
                              Docker-Volume
```

* Vue 3 mit TypeScript und Vite; Spring Boot 3.5.8 mit Java-21-Ziel,
  Maven 3.9.9, REST, Validierung und Flyway. Der Compose-Betrieb verwendet
  PostgreSQL 16.8; Frontend-Abhängigkeiten sind in der Lockdatei festgelegt.
* Multi-Stage-Image baut das Frontend und liefert dessen statische Dateien
  aus Spring Boot aus. Separater PostgreSQL-Container, beide im internen
  Compose-Netz; nur der Anwendungssocket wird für das Heimnetz veröffentlicht.
  PostgreSQL erhält ein benanntes Volume, Healthcheck und persistente Daten.
* Für `http://rezepte/` bleibt die Anwendung unter `/`; Compose veröffentlicht
  den App-Port standardmäßig auf Port 80 einer ausdrücklich konfigurierten
  Host-Adresse. Die Auflösung von `rezepte` auf diese private Adresse ist
  Aufgabe des Heimnetz-DNS; Docker Compose kann keine netzweite Auflösung
  garantieren. Der isolierte Teststack bleibt auf Loopback.
* Compose aktiviert die Spring-Boot-Profile `DEV` beziehungsweise `PRD` mit
  getrennten Datenbankvariablen und -volumes. Ein gemeinsamer App-Containername
  verhindert gleichzeitige Starts der beiden Compose-App-Dienste auf derselben
  Docker-Engine; ältere oder manuell gestartete Instanzen müssen vorher selbst
  gestoppt werden. Eine DEV-zu-PRD-Übernahme ist kein automatischer Startschritt:
  Sie benötigt ein konsistentes Backup, eine nachweislich leere Zieldatenbank
  und eine anschließende Prüfung. Die DEV-Quelldaten bleiben erhalten.
* Flyway migriert beim Start vor der Freigabe der API. Der konfigurierte
  Datenbanknutzer benötigt die erforderlichen Rechte auf seinem Schema
  einschließlich Flyway-Historientabelle und zukünftiger Migrationen. Eine
  fehlgeschlagene Migration verhindert den erfolgreichen Anwendungsstart.
  Compose stellt bei frischer lokaler Installation eine Datenbank bereit;
  alternativ können Betreiber eine bestehende PostgreSQL-Instanz konfigurieren.
* Zugangsdaten werden zur Laufzeit über eine nicht versionierte,
  zugriffsbeschränkte Umgebungsdatei oder Docker-Secrets bereitgestellt;
  ein versioniertes Beispiel enthält nur Platzhalter. Keine Geheimnisse im
  Image, Repository, Fehlertext oder Log.
* Kein individuelles Benutzerkonto im MVP: Gemeinsame Daten und Zugang für
  alle Geräte im ausdrücklich vertrauenswürdigen Heimnetz. Port per Firewall
  auf dieses Netz begrenzen; keine Portweiterleitung ins Internet. HTTP im
  Heimnetz bietet weder Vertraulichkeit noch Identitätsprüfung. Bei nicht
  vertrauenswürdigem Netz sind Authentifizierung und TLS vor Freigabe nötig
  und nicht durch diese Architektur zugesichert.
* Betreiberanleitung: Start/Upgrade, Datenvolume, konsistentes PostgreSQL-
  Backup und Wiederherstellung einschließlich Wiederherstellungsprobe sowie
  Umgang mit Konfiguration und Migrationen. Images nicht zur Laufzeit aus dem
  Internet nachladen müssen; initiales Bauen und Beschaffen der Images darf
  Internet benötigen.

### Schichten und Bausteine

Die Anwendung ist ein modularer Monolith mit einer pragmatischen
Schichtenstruktur. Die Pfeile in der Bausteinsicht zeigen tatsächliche Aufruf-
und Typabhängigkeiten; sie stellen keine strikt durchgesetzte Schichtenregel dar.

1. **Präsentation:** Vue-Komponenten für Rezepte und Wochenplanung verwenden
   den [API-Client](../frontend/src/api.ts). Spring Boot liefert die gebauten
   Vue-Dateien aus; im Browser ruft der Client die REST-API derselben Origin auf.
2. **REST und Eingabeprüfung:** Die Controller für
   [Rezepte](../backend/src/main/java/de/wochenplan/api/RecipeController.java)
   und [Pläne](../backend/src/main/java/de/wochenplan/api/PlanController.java)
   nehmen JSON-Anfragen entgegen. `Input` prüft und übersetzt Eingaben; `Views`
   stellt Antworttypen bereit. Weitere fachliche Prüfungen erfolgen im Service.
3. **Anwendungslogik:** [RecipeService](../backend/src/main/java/de/wochenplan/service/RecipeService.java)
   und [PlanService](../backend/src/main/java/de/wochenplan/service/PlanService.java)
   koordinieren Speichern, Laden und Transaktionen. Der PlanService verwendet
   den zustandslosen [Calculator](../backend/src/main/java/de/wochenplan/calc/Calculator.java)
   für Tagesmengen und Einkaufsliste.
4. **Fachmodell und Persistenz:** `Recipe` und `WeekPlan` sind zugleich
   JPA-Entities. Die Services verwenden den JPA-`EntityManager` direkt; ein JPA-
   Provider setzt die Zugriffe auf PostgreSQL um. Es gibt keine eigene
   Repository-Schicht. Flyway verwaltet die Datenbankmigrationen beim Start.
5. **Rezeptimport:** Der Bereich
   [`imports`](../backend/src/main/java/de/wochenplan/imports/) bündelt einen
   eigenen REST-Controller, Importservice, Webseitenabruf und JSON-LD-Parser.
   Er liefert nur einen Entwurf an das Frontend und speichert kein Rezept.

Die Trennung ist bewusst nicht als Clean Architecture oder strikt entkoppelte
Domänenschicht zu verstehen: Services verwenden die API-Typen `Input` und
`Views`, und die Entities enthalten JPA-Annotationen. Eingabe- und
Antworttypen verwenden ihrerseits Domänentypen; `Views` verwendet außerdem
Anzeigetypen des Calculators. Die Berechnung ist dagegen
ein eigenständiger, zustandsloser Baustein. Eine spätere Entkopplung wäre eine
Architekturänderung, nicht bereits vorhandenes Verhalten.

### Lokaler Anwendungstest

Für ein direkt auf dem Entwicklungsrechner gestartetes Backend stellt
`compose.local.yml` ausschließlich PostgreSQL bereit. Der Datenbankport wird
nur an `127.0.0.1` veröffentlicht (standardmäßig 5432, über `DB_PORT` änderbar).
Ein eigenes Projekt und Volume trennen diese Daten von Betrieb und
vollständigem Compose-Test. Zugangsdaten kommen aus `.env.local`; das lokale
Backend erhält dieselben Werte und `DB_HOST=127.0.0.1` separat. Die Anleitung
in `README.md` beschreibt Start, Verbindungsprüfung und Beenden.

Für den lokalen Test wird der Compose-Weg mit Linux-Containern vorbereitet;
er soll auch auf einem Windows-Entwicklungsrechner mit geeigneter
Docker-Umgebung nutzbar sein. Eine separate lokale Konfiguration bindet den
Anwendungsport nur an `127.0.0.1` und verwendet ein eigenes Compose-Projekt
mit eigenem PostgreSQL-Volume und separater Konfiguration. Betriebsdaten und
deren Volumes werden nicht verwendet oder beim Beenden entfernt. Der Zugriff
im Heimnetz bleibt eine gesonderte Betriebskonfiguration.

Die Projektanleitung beschreibt Voraussetzungen, Konfiguration ohne echte
Zugangsdaten im Repository, konkrete Start- und Stoppbefehle, Browser-URL
und Umgang mit Testdaten. Als manueller Rauchtest werden ein Rezept angelegt,
ein Sieben-Tage-Plan gespeichert und die Einkaufsliste sowie das erneute
Öffnen geprüft. Fehlende Voraussetzungen und Portkonflikte sollen erkennbar
sein. Ein automatisierter Testlauf wird getrennt von diesem manuellen
Anwendungstest dokumentiert. `compose.test.yml` und `README.md` bereiten die
Isolation und den Rauchtest vor. Ein Browser-Rauchtest wurde mit separat
gestarteten Containern ausgeführt; ein vollständiger Durchlauf der Anleitung
mit der Compose-Testkonfiguration ist weiterhin offen.

## 3. Domäne, Persistenz und Konsistenz

* `Recipe`: ID, Name, positive Portionenzahl als Dezimalzahl, Zubereitung,
  optionale Quellen-URL und vom Nutzer erfasster Quellen-/Lizenzhinweis,
  Version. Die bisherige Kennzeichnung entfällt fachlich und in der API.
* `Ingredient`: ID, Rezept-ID, Reihenfolge, Name, positive Dezimalmenge,
  Einheit. Mindestens eine Zutat pro gültigem Rezept; Zutaten gehören zum
  Rezept und werden mit diesem transaktional ersetzt.
* `WeekPlan`: ID, Startdatum, Version. `PlanEntry`: Plan-ID, Tagesoffset 0–6,
  Rezept-ID und positive ganzzahlige `person_count` (1 bis 2147483647,
  technische PostgreSQL-`integer`-Grenze). Eindeutigkeit `(plan_id, offset)`;
  Fremdschlüssel schützen Referenzen. Der Dienst validiert vor atomarem
  Speichern exakt sieben Offsets, Personenzahlen und existierende Rezepte.
  Wiederholungen und unterschiedliche Pläne mit gleichem Datum sind möglich.
* Nur gültige vollständige Rezepte werden gespeichert. Alle bestehenden und
  neuen Rezepte gelten ohne Kennzeichnung als vegetarisch und sind planbar.
  Die erfassende Person verantwortet die Eignung; eine automatische
  Inhaltsprüfung findet nicht statt.
* Rezeptreferenzen statt Snapshots: Beim Öffnen berechnet der Server Tage und
  Einkaufsliste aus den aktuell gespeicherten Rezepten. Ein gemeinsamer
  Lesevorgang in einer `REPEATABLE READ`-Transaktion liefert eine konsistente
  Antwort; abgeleitete Mengen werden nicht dauerhaft gespeichert.
* Optimistische Versionen bei Änderungen von Rezepten und Plänen; veraltete
  Schreibstände erhalten HTTP 409, bleiben im Formular erhalten und müssen
  nach Neuladen bewusst erneut bearbeitet werden. Kein stilles Überschreiben.
  Rezeptänderungen und Planzuordnungen behalten die bestehenden geordneten
  Rezept-Zeilensperren zur Konsistenz der Schreibantwort; die bisherige
  Vegetarisch-Konfliktprüfung entfällt. Eine fehlerhafte Änderung bleibt
  vollständig ohne Wirkung.
* Leere Texte, nicht positive Mengen oder Portionen, ungültige Datumswerte und
  fehlende Zutaten werden serverseitig validiert. Datenbank-Constraints
  sichern zusätzlich Wertebereiche und Referenzen; fachliche Vollständigkeit
  bleibt Aufgabe des Dienstes. Serverseitig sind unter anderem 1–200 Zutaten,
  255 Zeichen für Namen, 40 für Einheiten, 20.000 für Zubereitung sowie
  höchstens je 12 Vor- und Nachkommastellen für positive Dezimalwerte zulässig.
  Die Oberfläche prüft diese Grenzen und die Pflichtfelder vor dem Speichern
  anhand der gesendeten Werte. Äußere Leerzeichen werden bei den meisten
  Textfeldern entfernt; Einheiten werden exakt wie eingegeben übermittelt.

### Flyway-Migration und Einführung

`backend/src/main/resources/db/migration/V1__recipes_and_plans.sql` bleibt
unverändert, einschließlich Checksumme. Eine neue
`V2__person_count_and_legacy_vegetarian.sql` führt in einer Flyway-Transaktion
aus:

1. `ALTER TABLE plan_entries ADD COLUMN person_count integer NOT NULL DEFAULT 3`
   und eine `CHECK (person_count > 0)`-Constraint. Damit erhält **jeder**
   vorhandene Eintrag drei Personen, ohne Planversionen zu ändern.
2. `ALTER TABLE plan_entries ALTER COLUMN person_count DROP DEFAULT`: Nur der
   neue Editor setzt bei Neuanlage drei vor; fehlende API-Werte sind Fehler.
3. `ALTER TABLE recipes ALTER COLUMN vegetarian SET DEFAULT true`. Die
   bestehende NOT-NULL-Spalte und alle bisherigen `true`/`false`-Werte bleiben
   unverändert als inertes Altmerkmal erhalten, um keine Bestandsinformation
   zu löschen. Die neue Anwendung liest und schreibt sie nicht mehr; neue
   Zeilen erhalten technisch `true` durch die Datenbank. Auch alte `false`-
   Rezepte gelten fachlich als vegetarisch. Keine Datenbereinigung und kein
   Umschreiben von Rezeptmengen, Versionen oder IDs.

Vor Upgrade konsistentes Backup und Wiederherstellungsmöglichkeit prüfen;
alte Instanzen und schreibende Clients stoppen, Migration und Anwendung als
zusammengehöriges Release einspielen, dann nur neues Frontend verwenden und
aktualisieren lassen. V1 allein und ein frisches V1→V2-Schema ebenso wie
Upgrade eines befüllten V1-Schemas testen. Alte Clients ohne `personCount`
erhalten für Plan-POST/PUT HTTP 400; bei altem Frontend passen außerdem die
Rezeptantworten nicht mehr. Die alte Serverversion ist nach V2 nicht
schreibkompatibel (kein Datenbank-Default für neue Planeinträge). Rollback
des Releases erfordert daher ein vorab geprüftes konsistentes Backup bzw.
einen gesonderten, explizit geplanten Rückweg; nicht einfach die alte Version
starten. Daten, die seit dem Backup entstanden sind, wären bei einer
Wiederherstellung gesondert zu behandeln. Migration erst nach Stilllegung
aller alten Schreiber und erfolgreichem Backup ausführen.

Technische Alternativen: Eine Entfernung oder Überschreibung der alten
Kennzeichnung wäre einfacher, würde aber Bestandsinformation vernichten.
Ein dauerhafter Datenbank-Default `3` oder ein API-Fallback würde fehlende
Neueingaben verdecken. Eine separate Tabelle für Personenzahlen wäre bei
genau einem Wert pro Planeintrag unnötig komplex. `integer` setzt die
explizite technische Obergrenze statt unbegrenzt großer Benutzereingaben.

## 4. Berechnung und Anzeige

Für jeden einzelnen Eintrag und jede seiner Zutaten gilt exakt
`Rezeptmenge × personCount / Rezeptportionen`. Alle sieben Einträge werden
einzeln verarbeitet: Ein vierportioniges Rezept mit 400 g Tomaten ergibt für
drei Personen 300 g, für zwei Personen 200 g und zusammen 500 g; passende
Mengen anderer Rezepte kommen hinzu.

Mengen und Portionen werden als endliche Dezimalzahlen angenommen und für die
Berechnung intern als rationale Zahlen mit ganzzahligem Zähler/Nenner
behandelt. Nur die exakt gespeicherte Einheit `g` erhält in Tages- und
Einkaufsanzeige kaufmännische Rundung (`HALF_UP`) auf ganze Gramm: `0.5` wird
`1`, ein positiver Wert unter `0.5` wird `< 1`. Für alle anderen exakten
Einheitenschreibweisen bleibt die Rundung auf höchstens drei Nachkommastellen
und `< 0,001` für positive auf null gerundete Werte. Zahlenzeichenketten
verwenden sonst wie bisher den Punkt und keine unnötigen Endnullen. Die
Wochenbeträge werden exakt aus ungerundeten Tagesbeträgen summiert und erst
danach formatiert; die unabhängig gerundeten Tagesanzeigen können von der
angezeigten Summe abweichen. Ein Hinweis erklärt das. Ursprüngliche
Rezeptmengen und ihre Rezeptanzeige werden nicht gerundet oder überschrieben.

Zusammenfassungsschlüssel: Zutatenname nach Entfernen führender und
abschließender Unicode-Leerzeichen; Namen werden mit Javas
`String.CASE_INSENSITIVE_ORDER` ohne Beachtung der Groß-/Kleinschreibung
verglichen. Die Einheit wird exakt und ohne Umrechnung oder
Groß-/Kleinschreibungsänderung verglichen. Die Anzeige verwendet den
bereinigten Namen des ersten Vorkommens und die gespeicherte Einheit. Keine
Synonyme, Pluralvereinheitlichung oder sonstige Normalisierung. Das konkrete
Unicode-Vergleichsverhalten wird durch Tests festgehalten; es gibt bewusst
keine sprachabhängige Sortierlogik.

## 5. Bedienung und API-Vertrag

Die Rezeptliste zeigt alle Rezepte ohne Verfügbarkeitskennzeichnung.
Manuelle Erfassung: (1) Name und Portionen,
(2) Zutaten, (3) Zubereitung und optionale Quellenangabe, (4) prüfbare
Zusammenfassung mit Rücknavigation und Korrektur. Ein Entwurf bleibt bei
Validierungs-, Netzwerk- und Versionsfehlern im geöffneten Formular erhalten.
Erst ein bestätigter erfolgreicher Speichervorgang zeigt Erfolg. Die
Bearbeitung nutzt dieselben Regeln.

Wochenplan: gültiges Startdatum und je eine Rezeptzuordnung und positive
Personenzahl für sieben Tage; bei neuen Plänen wird je Tag drei vorgegeben.
Erstellen und Bearbeiten prüfen jeden Tag separat; fehlende oder ungültige
Werte verhindern das Speichern und bleiben zur Korrektur erhalten. Beim Öffnen
und Bearbeiten werden die gespeicherten Werte übernommen. Jeder Tag zeigt
seine Personenzahl, das Rezept und die skalierten Zutaten. Ohne verwendbares
Rezept oder gültiges Datum erklärt die Oberfläche das Hindernis.

REST unter `/api`, JSON, ISO-Datum `YYYY-MM-DD`; Dezimalwerte als
Dezimalstrings, IDs als undurchsichtige Zeichenketten:

| Methode und Pfad | Vertrag |
|---|---|
| `GET /recipes`, `GET /recipes/{id}` | Liste bzw. vollständiges Rezept inklusive Version |
| `POST /recipes`, `PUT /recipes/{id}` | Vollständiges Rezept validieren und atomar anlegen/ersetzen; PUT enthält gelesene Version |
| `GET /plans`, `GET /plans/{id}` | Liste bzw. konsistente vollständige Darstellung mit sieben skalierten Tagen und Einkaufsliste |
| `POST /plans`, `PUT /plans/{id}` | Startdatum und sieben `{offset, recipeId, personCount}` validieren und atomar speichern; PUT mit Version |
| `POST /imports/preview` | `{url}`; geschützten Abruf versuchen, ungespeicherten Entwurf und Warnungen oder einen verständlichen Fehler zurückgeben |

`400` für ungültige Anfragen mit feldbezogenen Fehlern, `404` bei fehlendem
Objekt, `409` bei Version oder fachlichem Konflikt, `5xx` bei internem Fehler.
Das Importergebnis verwendet strukturierte Fehlercodes für Bedingungen,
Netzwerk, Robots und Parser; die Oberfläche übersetzt sie verständlich.
Keine Roh-Stacktraces oder Zugangsdaten in Antworten. API-Typen und Fehlerform
werden vor paralleler UI-/Backend-Arbeit gemeinsam versioniert festgelegt.

## 6. Öffentlicher Rezept-Link: konkreter MVP-Import

1. Nutzer gibt eine HTTP(S)-URL ein. Antworten auf zwischenzeitlich geänderte
   Links werden verworfen; der Entwurf bleibt ungespeichert.
2. Der Server prüft pro Ziel und pro Weiterleitung das Robots-Protokoll
   anhand des zutreffenden User-Agents; ausdrückliches Verbot oder nicht
   zuverlässig abrufbare/auswertbare Robots-Datei beendet den Import mit
   verständlicher Meldung.
   Weiterleitungen werden begrenzt und einzeln erneut geprüft.
3. Für zulässiges HTML extrahiert ein begrenzter Parser bevorzugt
   `schema.org/Recipe` aus JSON-LD. Weitere Webseitenformate, JavaScript-
   Rendering, Anmeldung, Paywalls und Vollständigkeit beliebiger Quellen
   werden nicht zugesagt. Mengen/Einheiten, die sich nicht eindeutig
   extrahieren lassen, bleiben als zu prüfende Rohangabe im Entwurf. Bei
   erkannten zählbaren Zutaten ohne Einheit wird `Stück` verwendet.
4. Die Oberfläche übernimmt erkannte Felder und die Quell-URL in den
   gewöhnlichen Erfassungsassistenten, zeigt fehlende/mehrdeutige Felder und
   ermöglicht vollständige manuelle Nachkorrektur sowie Quellen-/Lizenzhinweis.
   Die Eignung als vegetarisches Rezept verantwortet der Nutzer; es gibt
   keine Kennzeichnung oder automatische Prüfung. Erst nach Prüfung,
   Vervollständigung und erfolgreichem
   regulärem Speichern ist das Rezept importiert und planbar. Bei Fehlern
   bleiben URL und vorhandene Eingaben erhalten; manuelle Erfassung ist möglich.

**Netzwerkbegrenzung:** Ausschließlich HTTP(S), nur Ports 80/443, keine URL-
Credentials. Jede DNS-Antwort und jedes Weiterleitungsziel wird gegen private,
Loopback-, Link-Local-, Multicast-, reservierte und sonst nicht öffentliche
IPv4-/IPv6-Adressen geprüft; bei gemischten oder nicht eindeutig öffentlichen
Antworten ablehnen. Die Verbindung muss tatsächlich zu einer validierten
Adresse gehen, um DNS-Rebinding zu verhindern, bei HTTPS weiterhin mit
korrektem Hostnamen, SNI und Zertifikatsprüfung. Dieselben Regeln gelten für
Robots und Rezeptseite. Keine Cookies, internen Zugangsdaten oder automatischen
System-Proxys an die Quelle übertragen. Begrenzte Weiterleitungen, Zeit,
Antwortgröße, Inhaltstypen, Parser-Tiefe und gleichzeitige Abrufe verhindern
Blockierung; konkrete Limits werden implementiert und getestet. Keine externen
JSON-LD-Kontexte, Bilder oder sonstige eingebettete Ressourcen nachladen.
Ungeeignete HTML-/Netzwerkbibliotheken, die diese Garantien nicht zulassen,
werden nicht für Abrufe verwendet.

Alternative Freitext-Scraping für beliebige Seiten wäre breiter, aber
fehleranfälliger und rechtlich/technisch schwer kalkulierbar; JSON-LD plus
manuelle Korrektur begrenzt den Umfang nachvollziehbar.

## 7. Vorgesehene Änderungsaufgaben und Dateigrenzen

Die folgenden Aufgaben sind Plan, keine bestätigte Umsetzung. Gemeinsame
Schnittstellen zuerst anhand von `API-VERTRAG.md` abstimmen. Ein Aufgabenpaket
besitzt jeweils die genannten Dateien; Teständerungen desselben Bereichs
gehören dazu. Keine Änderungen am Importnetzwerk oder an Betriebsdaten.

| Reihenfolge | Bereich und Grenzen | Abhängigkeit / prüfbares Ergebnis |
|---|---|---|
| 1 | Backend-Schema/Domäne/API: neue V2, `domain/WeekPlan.java`, `domain/Recipe.java`, `api/Input.java`, `api/Views.java`, `service/PlanService.java`, `service/RecipeService.java`; zugehörige API-/Persistenztests | Migration, persistierte Personenzahl, Pflichtvalidierung, veränderte Rezept-API und Entfernung der Vegetarisch-Sperre; V1 bleibt unverändert |
| 2 | Rechenkern: `calc/Calculator.java`, `calc/CalculatorTest.java` | Zielsignatur laut API-Vertrag; exakte Rechnung und einheitsspezifische Ausgabe. Integration in `PlanService` durch Paket 1 nach gemeinsamer Schnittstellenfestlegung |
| 3 | Frontend: `src/types.ts`, `PlannerView.vue`, `RecipeWizard.vue`, `App.vue`, ggf. `style.css`, betroffene `*.test.ts`; `api.ts` nur falls notwendig | Zielvertrag; Tagespersonenzahlen, Rücklesen und Fehlerzuordnung; keine Vegetarisch-Checkbox oder Filter. |
| 4 | Integration, `README.md`-Rauchtestanleitung und unabhängige Abschlussprüfung | Pakete 1–3; Upgrade- und Leerschema-Tests, Frontend-/Backend-Suiten und lokaler Anwendungstest; keine Betriebsdaten verwenden |

`Input` meldet `entries[i].personCount`, wobei `i` der Index des gesendeten
Arrays ist, nicht der Offset. Das Frontend sendet nach Offset sortiert und
ordnet Fehler getrennt Rezept- und Personenfeld zu. Beim Laden wird anhand
des Offsets und nicht der Arrayposition zugeordnet. Schreibantworten und GET
bleiben transaktional konsistent; konkurrierende Planänderungen verwenden
weiterhin die Planversion. Eingaben bleiben bis zur erfolgreichen Prüfung als
Text erhalten; ausschließlich zulässige ganze Dezimalziffern im Bereich
1–2147483647 werden als JSON-Ganzzahl gesendet. Rezept-Dezimalwerte werden
weiterhin nicht durch JavaScript-Gleitkomma umgerechnet.

### Bisherige Aufgaben A–G

Historischer Kontext zum früheren Stand; für die bestätigten Änderungen gelten
die Aufgaben 1–4 oben. Die Ergebnisse von G sind nicht vollständig abgenommen.

Vor paralleler Vergabe werden dieser Entwurf und der exakte API-/Fehlervertrag
als gemeinsame Schnittstelle fixiert. Zuständigkeiten umfassen jeweils eigene
Tests; gemeinsame Dateien erhält genau ein Verantwortlicher.

| ID | Zuständigkeit / betroffener Bereich | Abhängigkeit | Ergebnis und Prüfung |
|---|---|---|---|
| A | Projektgerüst, API-Vertrag, Compose, Build und Betriebsdoku | keine | Linux-Container starten mit PostgreSQL; leeres Schema per Flyway; Volume und Offline-Neustart nach vorbereitetem Build nachgewiesen. Isolierten lokalen Test samt Anleitung und Rauchtest vorbereiten |
| B | Backend-Domäne, Migrationen, Rezept- und Plan-API | A-Vertrag und Schema-Abstimmung | Validierung, atomare Speicherung, Versionierung, Sperren und aktuelle Rezeptreferenzen; Integrations- und Konkurrenztests mit PostgreSQL |
| C | Reiner Mengen-/Aggregationskern | A-Vertrag | Exakte Bruchrechnung, Wiederholungen, Namens-/Einheitenregeln und Rundung durch isolierte Tests; Backend B bindet ihn ein |
| D | Importdienst und sichere HTTP-Grenze | A-Vertrag; B-Rezeptvertrag | Robots, zulässige URL-Ziele, begrenzter JSON-LD-Parser, Entwurf/Fehler; isolierte Netz- und Parser-Tests ohne externe Produktionsseiten |
| E | Vue-Rezeptassistent und Importvorschau | A-Vertrag | Schrittfolge, Prüfung, Korrektur, Fehler- und Entwurfserhalt; Komponententests mit API-Doubles |
| F | Vue-Planung, Tages- und Einkaufssicht | A-Vertrag | Sieben Tage, Mehrfachauswahl, gemeinsame Anzeige, Fehlerbehandlung; Komponententests mit API-Doubles |
| G | Integration und unabhängige Abschlussprüfung | A–F abgeschlossen | TestAgent prüft `SPEZIFIKATION.md`, alle Akzeptanzkriterien, den dokumentierten lokalen Test, Betriebs- und Fehlerfälle; relevante Fehler beheben und betroffene Prüfungen wiederholen |

B–F können nach Vertragsfestlegung parallel laufen, sofern Dateigrenzen und
Verantwortlichkeiten vorab verbindlich geklärt sind. C liefert ein reines
Modul mit definierter Java-Schnittstelle; Integration in B erfolgt danach.
D liefert ausschließlich Importvorschau; E speichert über die Rezept-API.
A koordiniert zentrale Build-/Compose-Dateien und Flyway-Rechte, B besitzt
Migrationen, E und F jeweils getrennte Vue-Bereiche; gemeinsam benötigte
Komponenten und Typen werden vorab einem Verantwortlichen zugeordnet.
Abschlussprüfung G erfolgt unabhängig nach Integration, nicht parallel zur
unfertigen Implementierung.

## 8. Abnahmematrix und Risiken

### Konkret vorgesehene Prüfungen für die Änderung

* **Migration:** In separater PostgreSQL-Testdatenbank mit Flyway zunächst
  gezielt nur V1 anwenden, mehrere Rezepte mit `vegetarian=true` und `false`,
  exakten Mengenstrings und verknüpfte Pläne mit Wiederholungen anlegen.
  Erst danach V2 migrieren. IDs, Anzahl und Inhalte einschließlich alter
  Kennzeichnungswerte und Zutatenmengen sowie Versionen vergleichen; für
  sämtliche Einträge `person_count=3` nachweisen. Alt-`false` über die neue
  API lesen, bearbeiten und verplanen. Frische Datenbank V1→V2 und erneuten
  Flyway-Start prüfen; direkte DB-Inserts mit fehlendem, null oder nicht
  positivem `person_count` müssen scheitern.
* **Eingabe/HTTP:** POST und PUT mit verschiedenen Tageswerten, wiederholtem
  Rezept und ungeordneten Offsets; Antwort und erneuter GET enthalten die
  richtigen Zahlen je Offset. Fehlend, null, Text, Boolean, 0, negativ, `3.0`,
  2147483648 und größere Zahlen je für betroffene Arrayindizes mit HTTP 400
  testen; 1 und 2147483647 akzeptieren. Mehrere fehlerhafte Felder und die
  Fehlerzuordnung überprüfen. Fehlerhafte PUTs lassen Plan, Personenzahlen und
  Version unverändert; veraltete Version ergibt 409. Rezept ohne
  `vegetarian` und mit ignoriertem `false` anlegen/ändern; Antworten enthalten
  es nicht. Fehlende Rezept-ID und parallele Rezept-/Planänderungen testen.
* **Rechenkern:** 400 g/4 für 3 und 2 Personen ergibt 300 g, 200 g und
  insgesamt 500 g; passende Beiträge anderer Rezepte addieren, andere
  Einheiten getrennt halten. Für `g`: knapp unter `0.5` → `< 1`, `0.5` → `1`,
  knapp darüber → `1`, `1.5` → `2`; etwa zweimal `0.4 g` zeigt zweimal
  `< 1 g`, Summe aber `1 g`. Nichtterminierende Brüche exakt summieren.
  Für `G`, `kg` und ` g` bleibt die bisherige Dreistellenregel, inklusive
  `0.0004` → `< 0,001` und `0.0005` → `0.001`; Namen-/Einheitenschlüssel
  und gespeicherte Mengenstrings bleiben unverändert.
* **Vue:** Sieben unabhängige Eingaben initial mit drei; neue und geöffnete
  Pläne mit unterschiedlichen Werten speichern und nach erneutem Öffnen
  bearbeiten. Leere, gebrochene, negative, null und zu große Werte am
  jeweiligen Personenfeld anzeigen; gleichzeitige Rezept- und Personenfehler
  nicht überschreiben. Bei Netzwerk- und Versionsfehlern Eingaben erhalten.
  Keine Checkbox/Filter/Kennzeichnung;
  Tageswerte und Rundungshinweis korrekt anzeigen.
* **System/Rauchtest:** Auf isoliertem lokalen Teststack Rezept mit 400 g/4
  erstellen, für drei und zwei Personen plus fünf beliebige Tage planen,
  Ergebnis und Einkaufsbeitrag prüfen; speichern, erneut öffnen, Personenzahl
  ändern, erneut öffnen; Rezeptmenge und -portionen ändern und Neuberechnung
  bestehender Tage mit gespeicherten Personenzahlen prüfen. Grundablauf und
  Anleitung aktualisieren, anschließend Teststack sauber beenden.

### Übergreifende Akzeptanzkriterien

* AK 1–3: sieben Tage, individuelle Werte und Mehrfachverwendung;
  400 g/4 × 3 = 300 g und × 2 = 200 g, zusammen 500 g plus weitere Zutaten;
  abweichende Einheiten, Leerzeichen und Großschreibung, exakte Brüche,
  `0.5 g → 1 g`, positive kleinere Werte → `< 1 g`, erst nach Summieren
  gerundete Wochensumme und unveränderte Rundung anderer Einheiten.
* AK 4–5: kompletter Assistent, Rücknavigation, jedes Pflichtfeld und jede
  positive Zahl; keine Vegetarisch-Checkbox oder Planungsbeschränkung.
* AK 6–7: Plan speichern, Rezept ändern, Plan erneut lesen; aktueller Stand
  für beide Browser, Konflikt bei gleichzeitigem Editieren, ungültige
  Änderung, Abruf-/Speicherfehler und fehlende Planvoraussetzungen; fehlende,
  nicht ganze, nicht positive oder zu große Personenzahlen je Tag zurückweisen.
* AK 8–10: Linux-Compose auf leerer Datenbank, Flyway-Upgrade,
  Neustart/Volume, Netzwerkzugang aus zwei Clients, lokale Bedienung ohne
  Internet nach vorbereitetem Build; Importerfolg mit kontrollierter
  Testquelle, Teilimport, manuelle Korrektur, Robots-Fehler,
  Fehlermeldungen, Weiterleitungen, Timeout und private Zieladressen.
* AK 11: Lokalen Test anhand der Anleitung auf einem geeigneten
  Entwicklungsrechner starten, Browser-Rauchtest ausführen, Anwendung beenden
  und Trennung der Testdaten von Betriebsdaten überprüfen.

Wesentliche Risiken: JSON-LD wird nicht überall angeboten; manche Seiten
verbieten automatischen Zugriff oder Robots ist nicht erreichbar. Eine
Nutzerbestätigung ist keine rechtliche Garantie. Unverschlüsseltes,
authentifizierungsloses HTTP setzt ein wirklich vertrauenswürdiges Heimnetz
voraus. Der sichere öffentliche Abruf einschließlich DNS-Rebinding ist
implementierungs- und testintensiv und darf nicht durch einfache URL-
Stringprüfung ersetzt werden. Netzwerkisolation, Backups, Rücksicherung und
Zugriffsrechte hängen vom Betreiber ab. Rundungsdifferenzen sind sichtbar
zu erläutern; frühere `vegetarian=false`-Rezepte werden ohne Prüfung planbar,
wofür die Nutzer selbst verantwortlich sind. Alte Clients sind inkompatibel;
die Migration muss vor Produktivbetrieb mit einem Backup und realen V1-Daten
erprobt werden. Schutzmaßnahmen und Betriebsdateien sind implementiert;
Netzgrenze, echter Compose-Betrieb, Backups und Wiederherstellung sind noch
nicht vollständig End-to-End nachgewiesen.
