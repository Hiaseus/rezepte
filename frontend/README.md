# Frontend

Vue 3 / TypeScript / Vite frontend. Direkte Abhängigkeiten und npm sind
versionsgenau in `package.json` festgelegt; `package-lock.json` hält auch
transitive Abhängigkeiten fest.

## Lokal entwickeln

Voraussetzungen: Node.js `>=20.19.0`, npm `11.9.0` und der API-Server unter
`http://localhost:8080`.

```sh
npm ci
npm run dev
```

Vite stellt die Oberfläche lokal bereit (standardmäßig
`http://localhost:5173`) und leitet `/api` an den API-Server weiter.
Produktionsprüfung und Komponententests:

```sh
npm run build
npm test
```

Der Rezeptassistent sendet Dezimalwerte als Zeichenketten. Importierte
Rezeptdaten bleiben zunächst ein bearbeitbarer, ungespeicherter Entwurf.
Eine veraltete Importantwort wird verworfen und ersetzt den vorhandenen
Entwurf nicht.
Auch beim Schließen des Imports werden ausstehende Antworten ignoriert.
Der URL-Import wertet JSON-LD im serverseitig abgerufenen Inhalt aus; eine
zusätzliche Browser-Erweiterung ist nicht erforderlich. Vor dem Speichern
bleiben Kontrolle und Korrektur im Rezeptassistenten erforderlich.

Die Rezeptübersicht zeigt nur die Namen; ein Klick öffnet Zutaten und
Zubereitung. Jede nichtleere Zeile des weiterhin editierbaren
Zubereitungstextes erscheint in Details, Prüfansicht und Wochenplan als
nummerierter Schritt. Der gespeicherte Text wird dafür nicht umgewandelt.

Planwerte und Einkaufsmengen werden vom API-Server geliefert und im Frontend
nicht mit JavaScript-Gleitkommazahlen nachberechnet.

Alle Rezepte sind planbar; die erfassende Person prüft die vegetarische
Eignung selbst. Neue Pläne beginnen mit drei Personen je Tag. Der Editor
akzeptiert je Tag ausschließlich ganze Dezimalziffern von 1 bis 2147483647
und sendet JSON-Ganzzahlen. Ein Startdatum ist nur gültig, wenn alle sieben
Tage in den Jahren 0001 bis 9999 liegen. Gespeicherte Werte werden nach Offset geladen.
Gramm-Anzeigen und Einkaufssummen formatiert der Server; Rundungsdifferenzen
zwischen Tageswerten und der erst nach dem Addieren gerundeten Summe sind möglich.
Frontend und Backend müssen gemeinsam gemäß Zielvertrag aktualisiert werden.

Der Assistent prüft die API-Grenzen vor dem Speichern: Namen bis 255,
Einheiten bis 40, Zubereitung bis 20000, Quellen-URL bis 2048 und
Quellenhinweis bis 5000 UTF-16-Codeeinheiten, 1 bis 200 Zutaten sowie positive
Dezimalzahlen mit je höchstens 12 Vor- und Nachkommastellen. Komma-Eingaben
werden als Dezimalpunkt gesendet. Überlange Eingaben bleiben zur Korrektur
erhalten. Andere Textfelder werden beim Speichern um äußere Leerzeichen
bereinigt und ihre Längen entsprechend geprüft. Einheiten werden dagegen
exakt wie eingegeben gesendet und anhand dieser unveränderten Werte geprüft:
Leerzeichen sind für Rundung und Zusammenfassung relevant. Rein leere
Einheiten sind weiterhin ungültig. Der angezeigte Entwurf bleibt unverändert.

Bei Rückkehr aus der Wochenplanung wird die Rezeptliste erneut geladen.
Validierungsfehler beim Bearbeiten eines Plans stehen an den jeweiligen
Feldern. In der Rezeptzusammenfassung sind nur absolute HTTP(S)-Quellen
verlinkt; andere Angaben werden unverändert als Text angezeigt.
