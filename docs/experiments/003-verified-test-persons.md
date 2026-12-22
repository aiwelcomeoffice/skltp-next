# Experiment 003 – verifierade testpersoner

Status `experimental`. Kört 2026-12-22. [Planens första steg](../../DEVELOPMENT-PLAN.md#1-verifiera-testpersoner).

## Fråga och kriterier

Kan två lokala producenter använda samma tre verifierade testpersoner
utan att spara deras nummer i journalerna? Försöket faller om bindningarna
skiljer sig mellan körningar, en otillåten bindning når databasbygget,
ett nummer exponeras i kontrollerade utdata eller ett negativt fall
lämnar en öppen databas eller fylld kopplingstabell efter sig.

## Källa och urval

**Specificerat av Skatteverket.** [Testpersonnummer som öppen data](https://www.skatteverket.se/omoss/digitalasamarbeten/omvaraoppnadata/testpersonnummersomoppendata.4.5b35a6251761e6914202df9.html)
beskriver spärren mot verklig tilldelning. [Dataset 147](https://skatteverket.entryscape.net/store/9/metadata/147)
hänvisar till [CSV-distribution 150](https://skatteverket.entryscape.net/store/9/metadata/150),
utgiven 2017-02-07 och ändrad 2026-12-08. Distributionen anger CC0 1.0,
användning endast i test och länkar till [resurs 1940](https://skatteverket.entryscape.net/store/9/metadata/1940)
för 1990–1999. Källorna lästes 2026-12-22. [Manifestet](../../experiments/003-synthetic-care/source.json)
låser råfilens URL, SHA-256 och urvalsregel.

**Lokalt urval.** Filen innehöll 7 402 rader efter rubriken, samtliga
unika och godkända för format, kontrollsiffra, datum och årskull.
Årskullen räcker för detta prov och berör inte de motstridiga filerna
för 1925–1949 i [källstudien](../research/013-synthetic-care-data.md).
Inga samordningsnummer ingår. Referensdag är första kontaktdagen
2026-01-01. En kontakt får inte föregå födelsedagen. Diagnoserna har
ännu ingen egen tid. Inga ytterligare kliniska åldersregler prövas.

[Urvalet](../../experiments/003-synthetic-care/identities.py) tar de tre
första unika strängarna i stigande ordning. Varje producent verifierar
råfilen och bindningarnas medlemskap, fullständighet och entydighet innan
[databasen](../../experiments/003-synthetic-care/fixtures.py) öppnas.
Databasen får bara alias. Kopplingen töms och databasen stängs när
sammanhanget lämnas, även vid undantag. Det visar ingen fysisk
överskrivning av processminne.

## Reproduktion

Kör från reporoten med Python 3.12 och standardbibliotekets SQLite-stöd.
Förbered den öppna filen en gång med nätåtkomst.

```sh
python3 -B experiments/003-synthetic-care/prepare_people.py
```

[Förberedelsen](../../experiments/003-synthetic-care/prepare_people.py)
kontrollerar källan innan den sparas i
`~/.cache/skltp-next/testpersonnummer-1940.csv` utanför repot. Denna
oförändrade källfil är det enda materialet som behövs mellan körningar.
Befintlig fil verifieras utan nedladdning eller överskrivning. Vid ändrad
hash ska källan granskas innan ny fil eller nytt manifest används.
Om underlag saknas stoppas verifieringen med `blocked`.

Kör därefter två nya processer utan nät.

```sh
python3 -B experiments/003-synthetic-care/verify.py &&
python3 -B experiments/003-synthetic-care/verify.py
```

## Verifierad lokal evidens

Två körningar med Python 3.12.3 och SQLite 3.45.1 gav vardera
`PASS tests=17 unique=7402 socket_events=0 output_matches=0`.

| Kontroll | Resultat |
|---|---|
| [Sex tidigare fall](../../experiments/003-synthetic-care/test_fixtures.py) | Alla passerade med verifierade bindningar. Vid rollback används nu en tillfällig kontakt för en befintlig patient så att ingen fjärde patient skapas. |
| [Urval och städning](../../experiments/003-synthetic-care/test_identities.py) | Båda urvalen stämde med oberoende sortering av råfilen. Efter undantag var kopplingen tom och databasanslutningen stängd. Inga valda nummer i den kontrollerade SQL-dumpen. |
| Nio negativa testmetoder | Saknad eller ändrad fil, fel typ, tomt eller otillräckligt urval, saknad bindning, dubbel tilldelning, borttagen medlem, okänt alias och kontakt före födsel stoppades före SQLite-anslutning. |
| [Körkontroll](../../experiments/003-synthetic-care/verify.py) | Inga Python-händelser för socketanvändning och inga träffar på källans sammanhängande tolv eller tio siffror i fångade Python-utskrifter och testresultat. |

Separata kontroller med tom hemkatalog och ändrad fil stoppades före
sviten. Ett försök att skapa en socket och en avsiktlig utskrift till
minnesbufferten stoppades var för sig. Inget nummer skickades till terminalen.

Kontrollerna gäller Python-processen och angivna format. De täcker inte
alla kodningar, externa processer eller operativsystemets nätverk.
Källgranskningen bygger på den låsta filen. En ny utgåva upptäcks vid
separat granskning. Försöket visar lokal bindning för tre patientalias.
Åtkomstpolicy, övriga personroller och full kontraktstäckning återstår.
