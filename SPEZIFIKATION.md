# Spezifikation: Vegetarischer Wochen- und Einkaufsplan

**Stand: Aktualisierter Gesamtstand am 26. Dezember 2026 ausdrücklich
bestätigt.** Er umfasst variable Personenzahlen, den Wegfall der
Vegetarisch-Checkbox und die Rundung auf ganze Gramm einschließlich der
unten beschriebenen Regeln für Anzeige und Bestandsdaten. Die Änderungen
sind implementiert und unabhängig anhand automatisierter Tests geprüft.
Einzelne Betriebsprüfungen stehen noch aus.

**Änderungsauftrag URL-Import:** Die unten angehängten Entscheidungen wurden
nachträglich ausdrücklich bestätigt und ersetzen abweichende frühere Vorgaben.

**Änderung Rezeptdarstellung:** Die Rezeptübersicht zeigt nur Rezeptnamen.
Ein Klick öffnet Zutaten und Zubereitung in einer Detailansicht mit
Bearbeitungsmöglichkeit. Der Zubereitungstext bleibt im bisherigen Textfeld
editierbar; jede nichtleere Zeile wird in Detailansicht, Prüfansicht und
Wochenplan als nummerierter Schritt dargestellt. Bestehende Texte und die
Speicherung bleiben unverändert.

## Ziel und bestätigte Vorgaben

Zwei Nutzer planen gemeinsam vegetarische Hauptmahlzeiten und erhalten einen
zugehörigen Einkaufsplan. Pro Woche sind sieben Hauptmahlzeiten vorzusehen.
Die übliche Belegung sind zwei Erwachsene und ein Kind; die Anzahl der
Personen kann je Mahlzeit abweichen.

Rezepte sollen bereitgestellt werden können, beispielsweise aus dem Internet,
und auch manuell erfassbar sein. Die manuelle Erfassung wird Schritt für
Schritt geführt. Änderungen an Rezepten wirken sich auf gespeicherte
Wochenpläne aus.

Die Anwendung läuft lokal im Heimnetz; beide Nutzer teilen dieselben Daten.
Vorgegeben sind Spring Boot, Vue, Docker für Linux, PostgreSQL und Flyway.
PostgreSQL wird als paralleler Docker-Container bereitgestellt.

## MVP-Umfang und fachliche Annahmen

Die folgenden Konkretisierungen sind prüfbare Annahmen, soweit sie über die
bestätigten Vorgaben hinausgehen:

1. Ein Wochenplan beginnt an einem frei wählbaren Datum und enthält für sieben
   aufeinanderfolgende Kalendertage je ein vegetarisches Rezept. Ein Rezept
   darf mehrfach vorkommen.
2. Der Plan zeigt Rezeptname, skalierte Zutaten und Zubereitung; der
   Einkaufsplan summiert die Zutaten aller sieben Mahlzeiten.
3. Rezepte und Wochenpläne werden dauerhaft gespeichert und können erneut
   geöffnet werden. Rezepte können bearbeitet werden.
4. **Personenzahl:** Für jeden Tag wird eine positive ganze Personenzahl
   eingegeben; Vorgabe sind drei Personen. Jede Person zählt als eine volle
   Portion, auch das Kind. Isst das Kind nicht mit, können beispielsweise
   zwei Personen angegeben werden. Ein gesonderter Kinderfaktor ist im MVP
   nicht vorgesehen.
5. Vegetarisch bedeutet: keine Zutaten aus Fleisch, Fisch oder anderen
   getöteten Tieren, einschließlich Gelatine und tierischem Lab; Eier und
   Milchprodukte sind zulässig. Alle Rezepte werden als vegetarisch
   angenommen und sind ohne Vegetarisch-Checkbox planbar. Die erfassende
   Person ist für geeignete Rezepte und Produkte verantwortlich; eine
   automatische Prüfung findet nicht statt.
6. Ein vollständiges Rezept enthält Name, positive Rezeptportionenzahl,
   Zubereitung und mindestens eine Zutat mit Name, positiver Menge und Einheit.
   Die Zutatenmengen beziehen sich auf die Rezeptportionenzahl.
7. Für jeden Planeintrag werden Zutatenmengen mit dem Faktor
   `Personenzahl / Rezeptportionenzahl` skaliert. Der
   Einkaufsplan summiert die skalierten Mengen über alle sieben Einträge.
   Zutaten werden zusammengefasst, wenn
   ihre Namen nach Entfernen führender und abschließender Leerzeichen und
   ohne Beachtung der Groß-/Kleinschreibung gleich sind und ihre Einheiten
   übereinstimmen. Andere Schreibweisen oder Einheiten bleiben getrennt.
   Es erfolgen keine automatische Einheitenumrechnung und Synonymerkennung.

Die Auswahl der Rezepte und die konkrete Oberflächengestaltung bleiben der
Architekturplanung überlassen, soweit diese Kriterien erfüllt werden.

### Mengenberechnung

Für eine Zutat mit Rezeptmenge `M`, Rezeptportionenzahl `P > 0` und
Personenzahl `Q` des jeweiligen Tages beträgt die Menge pro geplanter
Mahlzeit `M × Q / P`. Bei Wiederholungen wird jede Mahlzeit mit ihrer
eigenen Personenzahl berechnet und zur Wochensumme addiert. Passende
Zutatenmengen der übrigen Mahlzeiten kommen hinzu.

Eindeutiges Beispiel: Das Rezept enthält 400 g Tomaten für vier Portionen.
Für eine Mahlzeit für drei Personen gilt `400 g / 4 × 3 = 300 g`.
Wird dasselbe Rezept einmal für drei und einmal für zwei Personen geplant,
trägt es `300 g + 200 g = 500 g` zum Einkaufsplan bei. Andere passende
Tomatenmengen aus weiteren Mahlzeiten werden zusätzlich addiert.

**Rundung:** Gramm-Mengen werden für die Anzeige kaufmännisch auf ganze
Gramm gerundet; `0,5 g` wird als `1 g` angezeigt. Positive Werte unter
`0,5 g`, die sonst zu `0 g` würden, erscheinen als `< 1 g`. Die
Einkaufssumme wird aus den ungerundeten Tagesmengen gebildet und erst danach
gerundet; angezeigte Tageswerte können deshalb von der angezeigten Summe
abweichen. Andere Einheiten behalten die bisherige Anzeige mit höchstens drei
Nachkommastellen und `< 0,001` für positive Werte, die sonst zu null würden.

**Bestätigte Regeln für Anzeige und Bestand:** Die Gramm-Rundung gilt für die Einheit `g`
in Tages- und Einkaufsansichten; andere Einheitenschreibweisen werden nicht
automatisch umgerechnet oder umbenannt. Ursprünglich erfasste Rezeptmengen
bleiben unverändert gespeichert. Bei bestehenden Planeinträgen wird als
Personenzahl drei übernommen. Bestehende Rezepte werden wie neue Rezepte
ohne Vegetarisch-Checkbox als vegetarisch angenommen; dabei werden keine
Rezepte oder Pläne gelöscht.

## MVP-User-Journey: Rezept erfassen

1. Ein Nutzer startet die manuelle Erfassung und gibt Name und positive
   Rezeptportionenzahl ein. Eine Vegetarisch-Checkbox ist nicht erforderlich.
2. Er fügt mindestens eine Zutat mit Name, positiver Menge und Einheit hinzu
   und erfasst die Zubereitung.
3. Die Anwendung führt durch diese Schritte, zeigt eine Zusammenfassung zur
   Prüfung und ermöglicht vor dem Speichern Korrekturen. Reihenfolge und
   Darstellung innerhalb dieses Ablaufs sind nicht vorgeschrieben.
4. Erst nach gültiger Eingabe wird das Rezept dauerhaft gespeichert und kann
   für Wochenpläne verwendet werden. Fehler werden an den betroffenen Eingaben
   verständlich angezeigt; Eingaben bleiben zur Korrektur verfügbar.

Die geführte Erfassung ist eine Formunterstützung; eine automatische
Inhaltsstoffprüfung oder ein KI-Assistent wird nicht vorausgesetzt.

## Internetquellen und Nutzungsbedingungen

**Benutzervorgabe:** Technischer Rezeptimport ist für den MVP gewünscht. Der
Nutzer gibt einen Link zu einem öffentlich zugänglichen Rezept an. Der MVP
soll das Rezept über diesen Link abrufen beziehungsweise importieren, soweit
technische und nutzerseitige Bedingungen dies erlauben. Die manuelle
Rezepterfassung bleibt ebenfalls Bestandteil des MVP.

Öffentliche Zugänglichkeit bedeutet **keine pauschale Nutzungsfreigabe** und
rechtfertigt keine automatische Übertragung als grundsätzlich erlaubt. Der
Nutzer prüft, ob die jeweilige Nutzung und Übernahme erlaubt ist. Die
Anwendung garantiert weder Rechteklärung noch die Richtigkeit externer
Inhalte. Wie und wann diese Prüfung im Nutzerablauf berücksichtigt wird, ist
nicht festgelegt.

Die folgenden Punkte sind offene Architekturfragen und werden nicht als
geklärt vorausgesetzt: Rechte der Zielseiten; Bedingungen von Anbietern,
Robots-Regeln und Nutzungsbedingungen; Verhalten bei Abruf- oder Importfehlern;
Parsing der Rezeptdaten; erforderlicher Lizenzhinweis beziehungsweise
Quellenangabe; sowie ob und wie Nutzer importierte Inhalte manuell korrigieren
können. Es ist keine bestimmte Importtechnik, Schnittstelle oder
Quellenabdeckung festgelegt. Für manuelle Erfassung und lokale Planung ist
kein Internetzugang erforderlich; ein technischer Import setzt erreichbare
Netzwerkverbindung und die genannten Bedingungen voraus.

## Datenmodell und Wirkung von Rezeptänderungen

Als fachliche Datenmodell-Implikation verweist jeder gespeicherte Planeintrag
auf ein dauerhaft gespeichertes Rezept; er ist kein unveränderlicher
Rezeptsnapshot. Beim erneuten Anzeigen eines gespeicherten Plans und seines
Einkaufsplans werden die aktuell erfolgreich gespeicherten Rezeptdaten
verwendet und die Mengen erneut berechnet. Dadurch ändern sich auch frühere
Wochenpläne; eine historische Rekonstruktion ist nicht vorgesehen.

Ungültige Änderungen dürfen den gespeicherten Rezeptstand nicht ersetzen.
Das Löschen von Rezepten und seine Folgen für vorhandene Pläne gehören nicht
zum MVP. Die konkrete Modellierung, Konsistenz bei gleichzeitigem Zugriff
und Berechnung beziehungsweise Speicherung abgeleiteter Daten klärt die
Architekturplanung unter Einhaltung der sichtbaren Wirkung.

## Akzeptanzkriterien

1. Bei gültigem Startdatum und mindestens einem vollständig erfassten Rezept
   entsteht ein Plan für genau sieben aufeinanderfolgende Tage ab diesem Datum
   mit genau einem verfügbaren Rezept und einer positiven ganzen Personenzahl
   je Tag. Drei Personen sind vorgegeben; Wiederholungen sind zulässig.
2. Jeder Tag zeigt Rezeptname, Zubereitung und Zutatenmengen für seine
   eingestellte Personenzahl. Auch ein mitessendes Kind zählt als volle
   Portion.
3. Der Einkaufsplan umfasst alle sieben
   Zuordnungen und summiert gemäß den Namens- und Einheitenregeln. Ein Rezept
   für vier Portionen mit 400 g Tomaten wird für eine Mahlzeit für drei
   Personen mit `400 g / 4 × 3 = 300 g` und für zwei Personen mit
   `400 g / 4 × 2 = 200 g` berechnet. Wird es jeweils einmal für drei und
   zwei Personen geplant, trägt es `500 g` zum Einkaufsplan bei. Andere
   passende Tomatenmengen werden hinzugerechnet; unterschiedliche Einheiten
   bleiben getrennt. Gramm-Anzeigen folgen der oben beschriebenen
   Rundungsregel und die Summe wird erst nach dem Addieren gerundet.
4. Die geführte Erfassung bietet die Schritte und Korrekturmöglichkeit der
   User-Journey. Ein gültiges Rezept ist nach dem Speichern und erneutem
   Öffnen verfügbar und planbar.
5. Bei fehlendem Namen, fehlender Zubereitung, fehlenden Zutaten, nicht
   positiver Portionszahl oder fehlendem Zutatennamen, fehlender Einheit
   beziehungsweise nicht positiver Menge wird nicht gespeichert; betroffene
   Eingaben werden verständlich benannt. Eine Vegetarisch-Checkbox ist für
   Erfassung und Planung nicht erforderlich.
6. Gespeicherte Rezepte und Wochenpläne sind nach erneutem Öffnen abrufbar.
   Ändert ein Nutzer ein gültiges Rezept, zeigt ein anschließend erneut
   geöffneter bereits gespeicherter Plan mit diesem Rezept dessen aktuellen
   Namen, Zutaten und Zubereitung; sein Einkaufsplan verwendet die aktuellen
   Mengen und die aktuelle Portionenzahl. Beide Nutzer sehen denselben
   gespeicherten Stand.
7. Ohne gültiges Startdatum oder verwendbares Rezept wird kein vollständiger
   Wochenplan vorgetäuscht; der Grund wird erklärt. Fehler beim Speichern oder
   Abrufen werden verständlich angezeigt; ein Erfolg wird nicht behauptet.
   Bei ungültiger Rezeptänderung bleibt der bisher gespeicherte Stand erhalten.
   Eine fehlende, nicht ganze oder nicht positive Personenzahl verhindert das
   Speichern des Plans und wird verständlich am betroffenen Tag angezeigt.
8. Die Anwendung ist lokal im Heimnetz für beide Nutzer erreichbar und
   verwendet gemeinsame Daten. Sie verwendet Spring Boot und Vue und ist
   mittels Docker unter Linux betreibbar. PostgreSQL läuft als paralleler
   Container. Flyway richtet ein leeres Schema ein und verwaltet spätere
   Schemaänderungen.
9. Die manuelle Erfassung und lokale Planung funktionieren ohne
   Internetzugang. Bei Eingabe eines Links zu einem öffentlich zugänglichen
   Rezept versucht der MVP, das Rezept abzurufen beziehungsweise zu
   importieren, sofern technische und nutzerseitige Bedingungen dies
   erlauben. Bei nicht möglichem Abruf oder Import wird kein erfolgreicher
   Import vorgetäuscht. Konkrete Fehlerbehandlung und die übrigen
   Importdetails sind offene Architekturfragen.
10. Öffentliche Zugänglichkeit wird nicht als pauschale Nutzungsfreigabe
    behandelt. Der Nutzer prüft die erlaubte Nutzung des verlinkten Rezepts;
    die Anwendung garantiert keine Rechteklärung.
11. **Nachträgliche Benutzervorgabe:** Die Anwendung soll für einen lokalen
    Test auf einem Entwicklungsrechner vorbereitet werden. Eine nachvollziehbare
    Anleitung beschreibt Voraussetzungen, Start, Aufruf, eine Prüfung des
    grundlegenden Ablaufs und das Beenden. Testdaten sind von gegebenenfalls
    vorhandenen Betriebsdaten getrennt.

## Ausschlüsse des MVP

Keine Nährwert- oder Kalorienoptimierung, Allergieprüfung, automatische
Vorratsberücksichtigung, Preise, Ladenanbindung oder Bestellungen; keine
automatische Einheitenumrechnung oder Synonymerkennung; keine mobilen nativen
Apps, automatische Inhaltsstoff- oder Herkunftsprüfung, automatisierte
Rechteprüfung, Rezeptlöschung oder historische Rezeptsnapshots. Der
technische Rezeptimport ist im MVP gewünscht, aber auf Abruf/Import unter den
jeweils erlaubenden technischen und nutzerseitigen Bedingungen beschränkt.
Eine bestimmte Anbieterintegration oder pauschale Nutzungsfreigabe ist nicht
festgelegt.

## Offene Fragen und Architekturplanung

- **Technischer Rezeptimport:** Der Import über einen vom Nutzer angegebenen
  Link ist gewünscht, soweit technische und nutzerseitige Bedingungen es
  erlauben. Architekturfragen: Rechte der Zielseiten; Anbieter-, Robots- und
  Nutzungsbedingungen; Fehlerbehandlung; Parsing; Lizenzhinweis/
  Quellenangabe; mögliche manuelle Korrektur importierter Inhalte. Diese
  Entscheidungen bestimmen Importumfang, Nutzerablauf und Tests. Öffentliche
  Zugänglichkeit ist keine pauschale Nutzungsfreigabe; der Nutzer prüft die
  erlaubte Nutzung.
- Die gewählten Personenzahlen müssen je Planeintrag gespeichert und beim
  erneuten Öffnen verwendet werden; Migration und Umgang mit bestehenden
  Daten sind in der Architektur auszuarbeiten.
- Ob getrennte Benutzerkonten erforderlich sind, ist nicht entschieden.
  Gemeinsame Daten sind bestätigt; Authentifizierung, Zugriffs- und
  Sicherheitskonzept für das Heimnetz sind in der Architektur zu klären.
- Bereitstellung von Zugangsdaten und ausreichenden Flyway-Berechtigungen
  sowie Betrieb und dauerhafte Speicherung des PostgreSQL-Containers sind
  architektonisch zu klären; Geheimnisse gehören nicht in die Spezifikation.
- Konfliktbehandlung bei parallelen Änderungen und weitere technische Details
  sind zur Architekturplanung übergeben, ohne eine bestimmte Lösung
  vorzugeben. Wesentliche fachliche Abweichungen sind zurückzufragen.

## Abstimmung und Übergabe

**Status: Der aktualisierte Gesamtstand ist ausdrücklich bestätigt.**
Architektur, API, Bestandsdaten und Implementierung wurden auf die neuen Regeln
abgestimmt. Die frühere Zustimmung zum technischen Import bleibt für dessen
unveränderten Umfang bestehen.

Die Architekturübergabe kann wie folgt erfolgen:

**Label:** Architektur ausarbeiten  
**Agent:** ArchitectureAgent  
**Prompt:** Lies die abgestimmte Spezifikationsdatei unter
`C:\Users\laubem\Desktop\AgenticAI\SPEZIFIKATION.md` und arbeite darauf
aufbauend Architektur und umsetzbare Aufgaben aus. Kläre offene wesentliche
Entscheidungen und koordiniere Umsetzung und Prüfung.

## Änderungsaufträge beginnen mit dem SpecificationAgent

**Stand: vom Benutzer bestätigt und in den gemeinsamen Arbeitsanweisungen
umgesetzt.**

**Ziel und Kontext:** Im bestehenden GitHub-Copilot-Workspace sollen neue
Änderungsaufträge zuerst durch den SpecificationAgent geklärt werden, mit
Ausnahme reiner Dokumentations- und Teständerungen. Dies betrifft den
Arbeitsablauf, nicht die Funktion oder Daten der Rezept-App.

**Umfang und Entscheidungen:**

- Ein zusammenhängender Änderungsauftrag umfasst beispielsweise Änderungen an
  Anwendung, Konfiguration oder Agentenanweisungen. Einzelne Bearbeitungsschritte
  desselben Auftrags lösen keinen neuen Start aus. Reine Dokumentations- und
  Teständerungen sind nach Entscheidung des Benutzers ausgenommen.
- Ein ausdrücklicher Änderungswunsch gilt zugleich als Wunsch, dafür die
  Spezifikationsphase zu beginnen. Wirkung: Der SpecificationAgent muss nicht
  zusätzlich um Erlaubnis für den Beginn bitten; die Zustimmung zur
  ausgearbeiteten Spezifikation bleibt erforderlich.
- Nur lesende Untersuchungen und reine Auskünfte sind keine Änderungen.
  Findet sich dabei Änderungsbedarf, beginnt vor dessen Umsetzung ein
  Änderungsauftrag beim SpecificationAgent. Wirkung: Analysen ohne
  Dateibearbeitung bleiben unmittelbar möglich.
- Wenn der SpecificationAgent technisch nicht verfügbar ist, wird der Benutzer
  gefragt, ob ohne ihn fortgefahren werden soll. Eine nicht erfolgte Delegation
  darf nicht als erfolgt dargestellt werden.
- Die Regel gilt als gemeinsame Arbeitsanweisung für diesen Workspace, nicht
  als Garantie einer technisch erzwungenen Sperre. Höherrangige Vorgaben und
  konkrete Benutzeranweisungen bleiben zu beachten; ein Konflikt wird sichtbar
  gemacht und nicht stillschweigend aufgelöst.

**Überprüfbare Akzeptanzkriterien:**

1. Die gemeinsame Workspace-Anweisung verlangt für neue Änderungsaufträge
   außer reinen Dokumentations- und Teständerungen als ersten zuständigen
   Agenten den SpecificationAgent und unterscheidet einen Auftrag von seinen
   einzelnen Bearbeitungsschritten.
2. Ein direkter Auftrag zur Korrektur von Anwendungscode startet beim
   SpecificationAgent; reine Dokumentations- oder Teständerungen sind
   ausgenommen. Vor einer abgestimmten Spezifikation beginnt keine Architektur-
   oder Umsetzungsarbeit für einen verpflichtend zu spezifizierenden Auftrag.
3. Eine reine Auskunft oder lesende Untersuchung erfordert keinen solchen
   Start. Wird daraus eine Änderung beauftragt, gilt Kriterium 1 vor deren
   Umsetzung.
4. Bei technisch nicht verfügbarem SpecificationAgent fragt die Anweisung nach
   der Entscheidung des Benutzers über eine Fortsetzung ohne Agent und
   untersagt, eine erfolgte Delegation zu behaupten.
5. Die bestehenden Rollen, Eskalationswege und Regeln zur ausdrücklichen
   Zustimmung bleiben konsistent; widersprechende Anweisungen werden bei der
   späteren Umsetzung angepasst. Die Prüfung umfasst insbesondere einen
   direkten Änderungswunsch, einen laufenden Auftrag und einen Ausfall.

**Betroffene Dateien:** `.github/copilot-instructions.md` und
`.github/agents/SpecificationAgent.agent.md`.

**Benutzerentscheidungen:** Reine Dokumentations- und Teständerungen sind
ausgenommen. Bei technischer Nichtverfügbarkeit wird nach einer Fortsetzung
ohne Agent gefragt. Der Benutzer hat dem Gesamtvorschlag einschließlich des
automatischen Spezifikationsbeginns bei Änderungswünschen zugestimmt.

## Erreichbarkeit unter `http://rezepte`

**Abstimmungsstand: vom Benutzer bestätigt.** Die technische Umsetzung und
praktische Prüfung sind abhängig von der verfügbaren Namensauflösung und den
Datenbankzugängen.

Der bestehende MVP-Kontext bestätigt bereits den Heimnetz-Betrieb und gemeinsame
Daten. Der produktive Compose-Betrieb veröffentlicht derzeit einen frei
konfigurierbaren Anwendungsport unter der privaten Host-IP. Lokal und testweise
wird teilweise ausschließlich Loopback verwendet. Frontend-API-Aufrufe und
Browsererweiterungen sind derzeit auf Pfade beziehungsweise Ursprünge unter
`/` bzw. `http://localhost` beziehungsweise `http://127.0.0.1` ausgelegt.

### Technische Unterscheidungen

1. **`localhost`** bezeichnet den Loopback des jeweiligen Geräts. Eine URL wie
   `http://localhost/rezepte` ist nur auf dem Host selbst erreichbar.
2. **Zugriff von anderen Geräten** erfordert auf dem Host eine gebundene,
   erreichbare Adresse und eine Firewallfreigabe. Der gewählte Name muss auf
   jedem verwendeten Gerät zu dieser Adresse aufgelöst werden.
3. **`http://rezepte`** verwendet Port 80 und den Pfad `/`. Ein kurzer Name
   ohne `.local` wird nicht allein durch mDNS auf allen Geräten gewährleistet.

### Benutzerentscheidungen und technischer Rahmen

- Die Anwendung soll auch von anderen Geräten im vertrauenswürdigen Heimnetz
  erreichbar sein. Der Benutzer akzeptiert dort HTTP ohne Anmeldung und damit
  Lese- und Änderungszugriff für erreichbare Geräte.
- Der Benutzer hat nach Klärung ausdrücklich `http://rezepte` gewählt; dies
  ersetzt seinen vorherigen Wunsch nach Port `1234` und Pfad `/rezepte`.
  Die Adresse verwendet HTTP-Port `80` und den Pfad `/`.
- Die Namensauflösung soll möglichst automatisch eingerichtet werden, ohne
  dass der Benutzer eine Server-IP ermitteln muss. Ob der kurze Name auf allen
  Geräten ohne Router- oder DNS-Konfiguration verfügbar ist, muss technisch
  geprüft werden; eine Garantie dafür wurde nicht zugesagt.
- Die konkrete Bindung und die Bereitstellung des Namens sind technische
  Architekturentscheidungen. Die Anwendung darf nicht absichtlich im Internet
  freigegeben werden; eine geeignete Firewallbegrenzung ist zu dokumentieren.
- Die Spring-Boot-Profile `DEV` und `PRD` konfigurieren die jeweiligen
  Datenbankverbindungen. Zugangsdaten bleiben außerhalb des Quellcodes.
  `DEV` bleibt lokal isoliert; `PRD` stellt die App im Heimnetz bereit. Es
  soll jeweils nur ein Profil betrieben werden.
- Die vorhandenen DEV-Daten sollen einmalig in eine separate PRD-Datenbank
  übernommen werden. Die DEV-Daten bleiben erhalten; ein bestehender
  PRD-Datenbestand darf dabei nicht ungefragt überschrieben werden.

### Prüfbare Akzeptanzkriterien

1. Die Oberfläche wird auf dem Host unter `http://rezepte` erfolgreich geladen,
   sofern die benötigte Namensauflösung eingerichtet werden kann.
2. Der Anwendungssocket ist für HTTP-Port `80` so konfiguriert, dass der Zugriff
   vom Host und aus dem vorgesehenen vertrauenswürdigen Heimnetz möglich ist.
3. Die Oberfläche ist unter `http://rezepte` von einem anderen Gerät im gleichen
   Netz erreichbar, sofern dessen Namensauflösung dies unterstützt; kann dies
   nicht praktisch überprüft oder eingerichtet werden, ist die Einschränkung
   ausdrücklich zu nennen und keine automatische Funktion zu behaupten.
4. Unter demselben bestätigten Heimnetz-Modell bleibt PostgreSQL nicht direkt
   aus dem Heimnetz erreichbar; nur der Anwendungssocket wird veröffentlicht.
5. Frontend-Ressourcen und API-Aufrufe funktionieren unter dem bestätigten
   Hostnamen ohne falsche Weiterleitung, Mischung von localhost und
   LAN-Adresse oder 404 für statische Ressourcen.
6. Ursprünglich war der Erhalt des Browser-Imports vorgesehen; diese Vorgabe
   wurde durch die später bestätigte Entfernung des Browser-Importwegs ersetzt.
7. Bei nicht erreichbarer Adresse oder falscher Bindung wird das Problem
   verständlich dokumentiert; ein erfolgreicher Start wird nicht allein aus
   PostgreSQL-Gesundheit abgeleitet.
8. Der unveränderte Isolations-Scope für Testdaten bleibt erhalten:
   `compose.test.yml` und Testdaten stehen weiterhin unter Loopback und werden
   nicht versehentlich mit dem Heimnetz-Bindungsscope vermischt.
9. `DEV` und `PRD` verwenden getrennte Datenbanken und profilspezifische
   Spring-Boot-Konfiguration; Anmeldedaten stehen nicht im Quellcode. Die
   Betriebsanleitung erklärt Auswahl und exklusiven Betrieb der Profile.
10. Die einmalige Übernahme erhält die DEV-Quelldaten, schützt vorhandene
    PRD-Daten vor ungefragtem Überschreiben und wird auf Vollständigkeit
    geprüft. Wenn der Zugriff nicht möglich ist, bleibt die Übernahme offen.

### Betroffene Dateien und Konfiguration

Voraussichtlich betroffen, aber erst nach der Bestätigung umzusetzen:

- `SPEZIFIKATION.md`: Abstimmungsstand und bestätigte URL-/Bindungsentscheidung.
- `compose.yml`: `APP_BIND`, `APP_PORT` und gegebenenfalls Proxy-Konfiguration.
- `compose.test.yml` und Spring-Boot-Konfiguration: Aktivierung und getrennte
  Datenbankkonfiguration der Profile `DEV` und `PRD`.
- `.env.production` (nicht versioniert): konkrete Bindungsadresse und Port.
- `backend/src/main/resources/application.yml`: nur bei Pfad als
  Servlet-Kontextpfad, mit entsprechendem API-Präfix.
- `frontend/vite.config.ts`: Entwicklungs- und gegebenenfalls Basis-Pfad-Proxy.
- `frontend/src/api.ts`: API-Basis-Pfad, falls `/rezepte` nicht transparent
  als Reverse-Proxy-Präfix verfügbar ist.
- `frontend/src/App.vue` und Browser-Import-/Hash-Behandlung: nur bei
  URL- oder Pfadänderungen, die bestehende Pfad-/Hash-Bereinigung beeinflussen.
- `frontend/index.html`, Vite-Build-Konfiguration und statische Asset-Pfade:
  wenn der Produktions-Basis-Pfad explizit gesetzt werden muss.
- `frontend/README.md` und `README.md`: lokale URL, Heimnetz-URL, Bindung,
  Port, Firewall und Startanleitung.
- `browser-extension/manifest.json` und `browser-extension/popup.js`: erlaubte
  und per Popup verwendete App-Ursprünge bzw. Pfade.
- `Dockerfile` und gegebenenfalls eine neue Proxy-Konfiguration: nur bei
  zusätzlichem Reverse Proxy oder geändertem Produktions-Basis-Pfad.
- `dokumentation/ARCHITEKTUR.md`: endgültiger Routing-, Bindungs- und
  Sicherheitsentwurf.
- `scripts/check_compose.py` sowie betroffene Compose- und Frontendtests:
  Bindungs-, Port-, Präfix- und Erreichbarkeitsprüfungen.

## Änderung: Zutaten beim URL-Import und Browserwege

**Abstimmungsstand: vom Benutzer bestätigt.** Die folgenden Entscheidungen
ersetzen entgegenstehende frühere Vorgaben zum Browserimport.

### Ziel und beobachteter Kontext

Beim URL-Import sollen mehr Zutaten richtig als bearbeitbare Felder erkannt
werden. Gemeldet sind insbesondere Mengen ohne explizite Einheit und Angaben
mit Einheiten und Zusätzen. Eine erneute Vorschau ergab zwölf Zutaten, davon
sieben mit unvollständigen strukturierten Angaben. Die Beispiele unten sind
frei erfunden und keine Inhalte der Rezeptseite.

Der bisherige Parser wertete `schema.org/Recipe`-JSON-LD aus und erkannte
grundsätzlich nur eine Zahl, gefolgt von einer bekannten Einheit und einem
Namen. Andere Zeilen bleiben mit leeren strukturierten Feldern als Rohtext
erhalten; sie sind damit nicht zwingend vollständig verloren. Bei höchstens
200 Zutaten und 1000 Zeichen pro Rohangabe gelten bestehende Grenzen.
Unklare Zahlformate und nicht exakt darstellbare Brüche werden nicht erraten.
Für die Speicherung sind bisher positive Menge, Name und Einheit Pflicht;
Namen und Einheiten beeinflussen die Zusammenfassung im Einkaufsplan.

Der bisherige „Side-by-Side-Browser“ war kein eingebetteter Browser: Ein Link
öffnete die Quelle in einem neuen Tab und übernahm den Link in die manuelle
Erfassung. Die separate Chrome-/Edge-Erweiterung las nach Nutzeraktion JSON-LD
der aktiven Seite und übergab es dem Parser, ohne die Quelle serverseitig
erneut abzurufen.

Es gab zwei Rechte-Checkboxen: im URL-Import der App und im Popup der
Erweiterung. Beide bestätigten die Prüfung der erlaubten Übernahme, nicht
eine Browser-Zugriffsberechtigung. Der Server verlangte bei beiden
Importendpunkten `rightsConfirmed: true`. Der Benutzer meint die
Rechtebestätigung in der App und möchte beide Browseralternativen entfernen.

### Bestätigte Entscheidungen

- Der manuelle Nebeneinander-Link und die Browser-Erweiterung samt
  Browser-Importweg entfallen; die manuelle Rezepterfassung bleibt.
- Die Rechte-Checkbox und die blockierende serverseitige Bestätigungspflicht
  beim URL-Import sowie der Rechtehinweis entfallen; eine Zustimmung wird nicht
  fingiert. Ältere URL-Clients dürfen ihr bisheriges zusätzliches
  `rightsConfirmed`-Feld weiter senden, ohne dass es erforderlich ist. Auf
  ausdrückliche Nachfrage sollen TLS-, Zieladress-, Robots- sowie Größen- und
  Zeitprüfungen erhalten bleiben.
- Der URL-Import nutzt weiterhin JSON-LD und soll die gemeldeten
  Zutatenformate zuverlässig erkennen: Zahlen mit bekannten Einheiten sowie
  zählbare Zutaten ohne ausdrückliche Einheit. Für Letztere wurde `Stück`
  als Einheit gewählt. Zusätze bleiben im editierbaren Namen beziehungsweise
  als Rohangabe erhalten; unklare Mengen werden nicht erfunden.
- Die Vorschau bleibt ungespeichert und korrigierbar. URL-, TLS-, Robots- und
  Parser-Schutz sowie bestehende Größenlimits bleiben aktiv. Eine Prüfung
  wertet die gemeldete Seite ohne dauerhafte Speicherung aus; Tests verwenden
  neutrale Beispiele. Bestehende gespeicherte Rezepte bleiben unverändert.

### Anforderungen und Akzeptanzkriterien

Die folgenden Punkte gelten zusammen mit den bestätigten Entscheidungen:

1. Aus unterstütztem JSON-LD werden weitere eindeutig interpretierbare
   Zutatenzeilen als Menge, Einheit und Name in den ungespeicherten Entwurf
   übernommen. Unterstützte Formen und Grenzen werden mit neutralen Testfällen
   überprüft.
2. Bei fehlender Einheit ergibt `2 Paprika` Menge `2`,
   Einheit `Stück`, Name `Paprika`. Wirkung: Die bisher notwendige Einheit
   wird ergänzt; bestehende Einheiten und Namen werden nicht umbenannt.
   `Stück` und andere Schreibweisen können im Einkaufsplan getrennt bleiben.
3. Ein Zusatz wie `250 g Mehl, fein gemahlen` ergibt Menge
   `250`, Einheit `g`, Name `Mehl, fein gemahlen`; der Zusatz bleibt somit
   sichtbar und editierbar, kann aber die Zusammenfassung mit `Mehl`
   verhindern.
4. Reihenfolge und jede innerhalb der bestehenden Grenzen eingelesene
   nichtleere Zutatenzeile bleiben in der Vorschau erhalten. Rohangaben
   bleiben zur Kontrolle sichtbar; uneindeutige oder nicht unterstützte
   Angaben führen zu einem Prüfhinweis statt zu erfundenen Werten.
   Grenzfälle wie leere Einträge, zu viele Zutaten oder zu langer Rohtext
   werden ausdrücklich geprüft und nicht als vollständig ausgegeben behauptet.
5. Die Vorschau bleibt bearbeitbar und ungespeichert; Speichern erfolgt erst
   nach Nutzeraktion und gültiger Pflichtfeldprüfung. Bereits gespeicherte
   Rezepte werden nicht automatisch verändert.
6. Tests für den URL-Import decken neutrale Beispiele für einfache
   Mengen mit und ohne Einheit, Zusätze, Mehrdeutigkeiten und Grenzfälle ab,
   außerdem bisher unterstützte Fälle und die Korrektur im Assistenten.
7. Mit dem Wegfall der Rechte-Checkbox dürfen keine nicht abgegebenen
   Bestätigungen als Nutzerzustimmung ausgegeben werden. Ein Rechtehinweis
   wird nicht angezeigt; das bisherige API-Feld bleibt optional kompatibel.
8. URL-/Netzwerk-, TLS-, Robots- und Parser-Schutzgrenzen bleiben erhalten,
   sofern nicht ausdrücklich anders vereinbart. Abruf-, Format- und
   Parserfehler werden verständlich gemeldet; fehlende JSON-LD-Daten ergeben
   keine vorgetäuschte erfolgreiche Übernahme.

### Ursprünglich offene Fragen

1. Betrifft „Checkbox für den Zugriff“ die Rechtebestätigung in der App, im
   Erweiterungs-Popup oder beide? Soll nur die sichtbare Checkbox weg oder
   auch die serverseitige Bestätigungspflicht? Soll ein nicht blockierender
   Rechtehinweis bleiben? Ein reines Verstecken bei unverändert erforderlichem
   `true` würde keine echte Bestätigung darstellen.
2. Soll nur der manuelle Link-/Nebeneinander-Fallback entfallen, auch die
   Browsererweiterung samt zugehörigem Importweg oder keiner von beiden?
   Die normale manuelle Rezepterfassung bleibt davon grundsätzlich getrennt.
   Der Wegfall der Erweiterung entfernt auch ihren alternativen Browserimport;
   API- und Kompatibilitätsumfang wären dafür noch festzulegen.
3. Ist `Stück` als Vorgabeeinheit bei eindeutigen zählbaren Zutaten erwünscht?
   Wie sollen Zusätze behandelt werden: im Namen erhalten, separat oder
   anders? Eine separate Speicherung kann Datenmodell und Einkaufsplan
   beeinflussen; die Behandlung im Namen beeinflusst die Zusammenfassung.
4. Welche konkreten neutralisierten Muster sollen unterstützt werden:
   Dezimalzahlen, Brüche/gemischte Zahlen, Bereiche, Mengen ohne Leerzeichen,
   Klammerzusätze, alternative Zutaten, welche Sprachen und Einheiten?
   Bei mehrdeutigen Angaben offenlassen oder eine Regel wählen? Welche
   neutralen Testfälle bilden die gemeldeten Ausfälle zuverlässig ab?
5. Ist ausschließlich das bereits unterstützte JSON-LD Ziel oder sollen
   zusätzlich sichtbare Seitentexte beziehungsweise anbieterspezifische
   Formate ausgewertet werden? Das verändert Umfang, Fehlerrisiko und Tests.
   Bei unbekannten Quelldaten ist ein Erfolg auf der gemeldeten Seite nicht
   allein aus künstlichen Beispielen nachweisbar.
6. Falls API-Pflicht oder Browserweg entfällt: Müssen ältere Clients und
   installierte Erweiterungen weiter funktionieren? Eine Vertragsänderung
   kann sonst bestehende Clients beeinträchtigen.

Bestehender technischer Rahmen aus dem bestätigten Bestand: Spring Boot,
Vue, Docker/Linux und PostgreSQL im Heimnetz. Änderungen an Betriebsumgebung,
Erreichbarkeit oder Bestandsdaten sind für diesen Entwurf nicht beauftragt.
Die Entscheidungen stehen im Abschnitt „Bestätigte Entscheidungen“; die
obigen Fragen sind als historische Klärung zu verstehen.

### Betroffene Bereiche

- `backend/src/main/java/de/wochenplan/imports/RecipeJsonLdParser.java` und
  `backend/src/test/java/de/wochenplan/imports/RecipeJsonLdParserTest.java`:
  Erkennung, Rohangaben, Grenzen und Parserprüfungen.
- `frontend/src/RecipeWizard.vue`, `frontend/src/RecipeWizard.test.ts` und
  `frontend/src/ImportBoundary.test.ts`: Importablauf und Korrektur.
- Für den vereinfachten URL-Import: `frontend/src/api.ts`,
  `backend/src/main/java/de/wochenplan/imports/ImportPreviewService.java`,
  `ImportPreviewController.java`, zugehörige Service- und HTTP-Tests sowie
  `API-VERTRAG.md`.
- Der Browser-Importweg und die zugehörigen Erweiterungsdateien entfallen.
- `frontend/README.md` und `dokumentation/ARCHITEKTUR.md` beschreiben den
  geänderten Importablauf und Vertrag.

