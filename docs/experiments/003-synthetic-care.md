# Experiment 003 – två syntetiska vårddatabaser

Status `experimental`. Kört 2026-12-19.

**Uppföljning 2026-12-22.** Nedan beskrivs den historiska aliaskörningen.
För aktuell kod krävs [förberedelse och verifiering av testpersoner](003-verified-test-persons.md#reproduktion)
före databasbygge. Den nya rapporten redovisar även det ändrade
återställningsprovet.

## Hypotes och avgränsning

Med en separat minnesdatabas per producent kan samma lokala id förekomma
i flera källor utan att diagnoser kopplas till fel vårdkontakt. En diagnos
utan kontaktlänk ska kunna visas. Hypotesen faller om en testfråga blandar
patient, producent eller källsystem, tappar den fristående diagnosen,
accepterar en felaktig referens eller ger ett annat grundläge efter omstart.

Detta är ett lokalt dataexperiment för [B0 och B1](../research/011-rivta-inventory.md).
[Kontraktsanalysen](../research/012-rivta-versions.md) motiverar det villkorade
källsystemet och [testdatastudien](../research/013-synthetic-care-data.md)
motiverar lokala alias. Ett saknat kontakt-id är tillåtet i testmodellen.
En explicit referens ska alltid kunna upplösas i den lokala databasen.
Den senare regeln behöver omprövas för ofullständiga externa utdrag.

## Körning

Från reporoten med Python 3.12 och standardbibliotekets SQLite-stöd.

```sh
python3 -B -m unittest discover -s experiments/003-synthetic-care -v
```

[Fixturen](../../experiments/003-synthetic-care/fixtures.py) bygger en ny
SQLite-databas i minnet vid varje anrop till `producer` och stänger den
vid utträde. [Testerna](../../experiments/003-synthetic-care/test_fixtures.py)
skapar och jämför egna förväntade svar. Körningen kräver varken en
databasserver, nät eller testnummer. Inga journalfiler sparas. SQLite
valdes här för att pröva transaktioner och främmande nycklar med
befintliga verktyg. En lista i minnet hade krävt egna integritetskontroller.

| Producent | Patienter | Kontakter | Diagnoser | Avsiktlig egenskap |
|---|---:|---:|---:|---|
| A | 3 | 3 | 2 | Två system återanvänder ett kontakt-id. En diagnos har ingen kontakt. En patient har inga kontakter. |
| B | 3 | 1 | 1 | Samma nycklar som i A med annat datum och annan syntetisk kod. |

## Resultat och slutsats

Två separata körningar med Python 3.12.3 och SQLite 3.45.1 gav vardera
**6 av 6 godkända tester**. Dessa observationer gäller just fixturen.

| Test | Observerat |
|---|---|
| Isolering | Rätt datum och testkod per producent. Ingen extra diagnos vid identiskt kontakt-id. Raden utan länk finns kvar. |
| Period och tomt svar | Första dagen ingår och slutdagen utesluts enligt lokal regel. En patient utan kontakter ger tom lista. |
| Källsystem | Båda frågorna avvisar kontakt-id utan angivet källsystem. Rätt system ger träff, det andra saknar länkad diagnos. |
| Avslag | Nekat eller saknat beslut ger inga SQL-satser i läsfunktionen. En tillåten kontroll ger en sats. Bara antalet registreras. |
| Referenser | Fel patient, fel system, okänd kontakt och okänd patient avvisas. Den tidigare insättningen i samma transaktion rullas tillbaka. |
| Återställning | Efter radering och ny uppbyggnad är den logiska SQL-dumpen identisk med utgångsläget vid jämförelse i minnet. |

Hypotesen höll för dessa små fall. Skyddet kommer från separata anslutningar,
sammansatta nycklar och uttryckliga sökvillkor. Processen kan själv öppna
båda databaserna. Det finns varken verifierad säkerhetsisolering mellan
vårdgivare, autentisering, verklig policy eller audit. Testets `allowed`
är ett kontrollerat indata. Inga verkliga, externa eller offentliga
personnummer används. Testet avser inte medicinsk riktighet.

Kontaktfrågan använder en dag per rad och ett halvöppet intervall.
Diagnosfrågan saknar tidsfilter. Detta är avsiktliga förenklingar som inte
täcker [TKB:s överlapp, alternativa tidpunkter och delsvar](../research/012-rivta-versions.md).
Nästa steg är att pröva dessa skillnader på ett gemensamt tidsfall.
Inga RIVTA-svar, externa anslutningar, nya API-kontrakt eller beständiga
teknikval följer av resultatet.
