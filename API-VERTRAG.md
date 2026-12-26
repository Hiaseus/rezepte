# MVP-Schnittstellenvertrag

**Status:** Schnittstellenvertrag für die implementierten bestätigten
Änderungen. Bereits laufende ältere Instanzen entsprechen diesem Vertrag
nicht und benötigen ein abgestimmtes Upgrade.
Grundlage: `SPEZIFIKATION.md` und `dokumentation/ARCHITEKTUR.md`.
Sämtliche Pfade unten sind relativ zu `/api`. JSON, Datumsformat ISO
`YYYY-MM-DD`; IDs und Rezept-Dezimalwerte sind Zeichenketten. Versionen und
Personenzahlen sind JSON-Ganzzahlen. Listen liefern jeweils ein JSON-Array.

## Rezept

`GET /recipes`, `GET /recipes/{id}` liefern vollständige Objekte:

```json
{"id":"1","version":0,"name":"Beispiel","portions":"4","instructions":"Kochen","sourceUrl":"","sourceNote":"","ingredients":[{"name":"Tomaten","amount":"400","unit":"g"}]}
```

`POST /recipes` nimmt dieselben Felder ohne `id` und `version`; `PUT
/recipes/{id}` zusätzlich die gelesene `version`. Antwort ist das gespeicherte
vollständige Rezept. Zutatenreihenfolge bleibt erhalten. Quellfelder sind
optional; fehlende Werte werden als leere Zeichenkette ausgegeben.
`vegetarian` ist kein fachliches Rezeptfeld und wird in Antworten nicht
ausgegeben. Zur Verträglichkeit mit bisherigen Zusatzfeldern wird ein etwa
mitgesendetes `vegetarian` ignoriert, auch `false`; es bewirkt keine
Kennzeichnung, Validierung oder Einschränkung. Alle gültigen Rezepte,
einschließlich früherer `false`-Rezepte, sind planbar. Eignung prüft die
erfassende Person; die Anwendung prüft sie nicht automatisch.

## Plan

`POST /plans` nimmt beispielsweise:

```json
{"startDate":"2026-12-26","entries":[{"offset":0,"recipeId":"1","personCount":3},{"offset":1,"recipeId":"1","personCount":2},{"offset":2,"recipeId":"2","personCount":3},{"offset":3,"recipeId":"2","personCount":3},{"offset":4,"recipeId":"2","personCount":3},{"offset":5,"recipeId":"2","personCount":3},{"offset":6,"recipeId":"2","personCount":3}]}
```

Genau sieben Einträge mit je einem Offset 0–6, in beliebiger Reihenfolge;
Wiederholungen von `recipeId` sind zulässig. `personCount` ist je Eintrag
verpflichtend: JSON-Ganzzahl von 1 bis 2147483647; keine Zeichenkette,
Dezimalzahl einschließlich `3.0`, kein `null`, Boolean oder fehlender Wert.
Die Drei ist eine Formularvorgabe, kein API-Fallback. `PUT /plans/{id}`
enthält zusätzlich die gelesene `version` und ersetzt den vollständigen Plan.
`GET /plans` liefert ein Array aus
`{"id":"1","version":0,"startDate":"2026-12-26"}`.

`GET /plans/{id}` und erfolgreiche Schreiboperationen liefern eine vollständige
Ansicht. Das folgende Fragment zeigt zwei von **immer sieben** Tagen in
Offset-Reihenfolge; die Einkaufsliste enthält Beiträge aller sieben Tage:

```json
{"id":"1","version":0,"startDate":"2026-12-26","days":[
  {"offset":0,"date":"2026-12-26","recipeId":"1","personCount":3,"recipeName":"Beispiel","instructions":"Kochen","ingredients":[{"name":"Tomaten","amount":"300","unit":"g"}]},
  {"offset":1,"date":"2026-12-27","recipeId":"1","personCount":2,"recipeName":"Beispiel","instructions":"Kochen","ingredients":[{"name":"Tomaten","amount":"200","unit":"g"}]}
],"shoppingList":[{"name":"Tomaten","amount":"500","unit":"g"}]}
```

Die `500` gelten, wenn die fünf ausgelassenen Tage keine passenden Tomaten
beisteuern. `personCount` ist die gespeicherte Zahl des jeweiligen Eintrags;
Rezeptdaten stammen beim Lesen aus dem aktuellen Rezept. `amount` in Tages-
und Einkaufssicht ist ein **Anzeige**string, keine wiederverwendbare rohe
Rechenzahl. Nur für exakt `unit == "g"` wird kaufmännisch auf ganze Gramm
gerundet; positive Mengen unter `0.5 g` erscheinen als `< 1`, `0.5 g` als
`1`. Für andere Einheiten bleibt es bei höchstens drei Nachkommastellen und
`< 0,001`, wenn ein positiver Wert sonst null wäre. Zahlen verwenden sonst
wie bisher Punkt als Dezimaltrennzeichen ohne unnötige Endnullen. Die UI
zeigt die Einheit separat; keine Einheitenkonvertierung oder Umbenennung. Die
Summe wird vor der Rundung exakt über alle Tagesmengen gebildet. Tageswerte
und Summe können sichtbar voneinander abweichen. Rezept-GET gibt weiterhin
die unveränderten gespeicherten Zutatenmengen aus.

Ungültige Personenzahlen ergeben HTTP 400 mit
`fields["entries[i].personCount"]`; `i` ist der **Arrayindex der Anfrage**,
nicht der Offset. Beispiel: `{"code":"VALIDATION","message":"Bitte die markierten Eingaben korrigieren.","fields":{"entries[1].personCount":"Bitte eine positive ganze Personenzahl angeben."}}`.
Alle Eingaben werden vor Änderung validiert; auch fehlende Rezeptreferenzen,
ungültige Updates und Versionskonflikte dürfen den bisherigen Plan nicht
teilweise ersetzen.

## Import

`POST /imports/preview` nimmt `{"url":"https://example.org/rezept"}`. Das frühere Feld `rightsConfirmed` wird bei älteren Clients weiterhin akzeptiert, aber nicht benötigt oder ausgewertet. Erfolg: `{"name":"","portions":"","instructions":"","sourceUrl":"...","sourceNote":"","ingredients":[{"name":"","amount":"","unit":"","raw":"..."}],"warnings":["..."]}`. Der Entwurf ist ungespeichert; unklare Zutatenwerte bleiben leer und `raw` enthält den Originaltext. Eine automatische Vegetarisch-Prüfung findet nicht statt. Netzwerk- und Robots-Schutz gemäß Architektur sind zwingend; im Zweifel Fehlermeldung statt unsicheren Abrufs. Der separate Browser-Importendpunkt entfällt.

## Fehler

Alle Fehler: `{"code":"VALIDATION","message":"Verständlicher Hinweis","fields":{"name":"Bitte Namen angeben"}}`; `fields` darf leer sein. HTTP 400 ungültige Daten/Importfehler, 404 fehlende ID, 409 Konflikt, 500 interner Fehler. Importcodes unterscheiden mindestens URL/Ziel, Robots, Netzwerk und Parser. Keine Stacktraces oder Geheimnisse.

## Technische Abstimmung

Backend: `backend/`, Maven, Java 21, Spring Boot, Paket `de.wochenplan`.
Frontend: `frontend/`, Vue 3/TypeScript/Vite, Anfragen relativ zu `/api`.
Der Rechenkern liegt eigenständig in `de.wochenplan.calc`; seine von B und C
gemeinsam verwendete Schnittstelle:

* `Calculator.Ingredient(String name, String amount, String unit)`
* `Calculator.Meal(String recipeId, String portions, int personCount, List<Ingredient> ingredients)`; `personCount > 0`, unabhängig für jede Mahlzeit, vom Aufrufer validiert und vom Rechenkern ebenfalls geprüft.
* `Calculator.Result(List<List<Calculator.DisplayIngredient>> days, List<Calculator.DisplayIngredient> shoppingList)`
* `Calculator.DisplayIngredient(String name, String amount, String unit)`
* `Calculator.calculate(List<Meal>)` statisch, Reihenfolge bleibt erhalten.

Keine Dezimalwerte in JavaScript-Gleitkomma umrechnen. Servervalidierung ist
maßgeblich. Technische Größenlimits sind bei Implementierung zu dokumentieren.

## Einführung und Kompatibilität

V2-Migration, Backend und Frontend bilden ein gemeinsames Release; alte
Clients ohne `personCount` scheitern bei Plan-POST/PUT mit HTTP 400 und dürfen
nicht stillschweigend drei erhalten. Frühere Rezeptclients erwarten das
entfernte Antwortfeld und müssen aktualisiert werden. Die Datenbankmigration,
Erhaltung alter Kennzeichnungswerte, Stilllegung alter Schreiber und
Backup-/Rollback-Voraussetzungen sind in `dokumentation/ARCHITEKTUR.md`
festgelegt.
