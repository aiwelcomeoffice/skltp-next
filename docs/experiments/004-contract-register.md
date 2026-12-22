# Experiment 004 – spårbart kontraktsregister

Status `experimental`. Kört 2026-12-22. [Utvecklingsplanens steg 2](../../DEVELOPMENT-PLAN.md#2-gör-alla-kontrakt-spårbara).

## Fråga och utfall

Går det att följa varje rad i den [daterade inventeringen](../research/011-rivta-inventory.md)
även när namn eller namespace sammanfaller? Hypotesen faller om en rad
försvinner, en ändring undgår kontroll eller ett delat test saknar belägg.

**504 av 504 rader är spårbara** i [registret](../../experiments/004-contract-register/rows.csv).
68 har granskningsflaggor som blockerar profilkoppling. Övriga 436
behöver fortfarande granskas mot utgivna versioner och tjänsteprofiler.
[Granskningsfilen](../../experiments/004-contract-register/review.json)
innehåller nästa kontroll per flagga, fyra oprövade profilkandidater
och två fynd utanför uttaget. Inga kontraktsbeteenden har verifierats
här. Antalet relevanta versioner och profiler är okänt.

## Källor och avgränsning

Alla följande källor kontrollerades 2026-12-22.

- **Observerat i TPDB.** [Domäner](https://integrationer.tjansteplattform.se/tpdb/tpdbapi.php/api/v1/domains)
  och [kontrakt](https://integrationer.tjansteplattform.se/tpdb/tpdbapi.php/api/v1/contracts)
  i v1 gav 82 domänetiketter, 504 unika kontrakts-id:n och 501 olika
  namespace. Utgivningsdatum för själva uttaget är okänt. Samtliga
  domänantal och SHA-256 över de fyra jämförelsefälten stämde med
  [kontrollen från 2026-12-19](../research/checks/tpdb.py).
  Kontrollen omfattar inte id:n eller synonymfältet. Vi kan därför
  bara belägga id-kopplingarna från den nya avläsningen.
- **Specificerat av Inera.** Tabellerna för [NPÖ](https://www.inera.se/tjanster/stod-i-teknisk-anslutning/tjanstekontrakt/aktuella-tjanstekontrakt-nationell-patientoversikt/)
  och [1177 journal](https://www.inera.se/tjanster/stod-i-teknisk-anslutning/tjanstekontrakt/aktuella-tjanstekontrakt-1177-journal/)
  anger vårdkontakter 3.0 och diagnoser 2.0 för nyanslutning.
  [Utveckling](https://rivta.se/development.html) och
  [ärendehanteringen](https://rivta.se/begaran/) beskriver livscykel
  och publicering. För jämförelsen kontrollerades även målen för
  [logistiktaggen 3.0.13](https://api.bitbucket.org/2.0/repositories/rivta-domains/riv.clinicalprocess.logistics.logistics/refs/tags/3.0.13)
  och [beskrivningstaggen 3.0.5](https://api.bitbucket.org/2.0/repositories/rivta-domains/riv.clinicalprocess.healthcond.description/refs/tags/3.0.5).
  Fulla revisions-id:n finns i granskningsfilen. [Versionsstudien](../research/012-rivta-versions.md)
  redovisar andra taggar, tjänstespecifika skillnader och återstående villkor.
- **Öppna luckor.** Interaktionsmapparna [ProcessBiobankSample](https://bitbucket.org/rivta-domains/riv-application.sbr.biobank.sample/src/HEAD/schemas/interactions/)
  och [GetDispensedDrugs](https://bitbucket.org/rivta-domains/riv.clinicalprocess.activityprescription.logistics/src/HEAD/schemas/interactions/)
  fanns på respektive standardgren vid kontroll via Bitbucket API 2.0.
  Inget av namnen hade exakt träff i uttaget. Nationell status,
  fastställd release och möjliga alias återstår att utreda.
  Konto- eller avtalsberoende kontroller mot DomDB och TAK är blockerade
  enligt [inventeringens avgränsning](../research/011-rivta-inventory.md).

**Projektets tolkning.** TPDB ger jämförelsepunkter. Att en rad går
att hitta avgör varken dess giltighet, tjänsteprofil eller testresultat.
Ingen tydlig licens för återpublicering av hela TPDB-uttaget identifierades.
Vi behåller egna referenser och granskningar. Råsvaret, synonymfältet och
kontraktspaketen sparas inte.

## Hur en rad följs

- `tpdb-<id>` pekar på fältet `id` i kontraktsuttaget. `domain_id` pekar
  på domänen via `serviceDomainId`. En ändrad sortering i API:t påverkar
  inte nyckeln. En ny id-tilldelning kräver ny granskning.
- `name_sha256` kan jämföras med ett känt originalnamn, även ett tomt.
  `row_sha256` omfattar domän, originalnamn, major och exakt namespace
  i baslinjens ordning med tabbar, UTF-8 och avslutande LF. Dessa fält
  kontrolleras i minnet. Visa originalnamn och namespace för en enskild
  rad med den separata källkontrollen. Om källan ändras eller försvinner
  kan originaltexten inte återskapas ur kontrollsumman.
- `rows_sha256` täcker även käll-id:n, omgång och flaggor i numerisk
  id-ordning, med samma fältavgränsning i CSV-kolumnernas ordning utan
  rubrik. En ny avläsning ska jämföras separat innan baslinjen ändras.
- `profiles` länkar rad, full version, tjänst, roll och källunderlag.
  Följ `tests` till `sökväg::test_metod` eller sök på referensen för att
  hitta dess profiler. Kontrollen läser Python-källan utan att köra testet.
  Status `linked` kräver minst en befintlig metod. För delning mellan
  olika rader krävs `equivalence` med exakt radmängd, motiv och lokalt
  underlag. Granskaren måste bedöma beläggets innehåll. Varken länkar
  eller registertester räknas som godkända beteenden.

## Körning

Från reporoten med Python 3.12 och standardbiblioteket, utan nät eller
testpersoner. Första kommandot visar antal per omgång.

```sh
python3 -B experiments/004-contract-register/register.py
python3 -B experiments/004-contract-register/register.py --name GetCareContacts
python3 -B experiments/004-contract-register/register.py --row tpdb-454
python3 -B -m unittest discover -s experiments/004-contract-register -v
```

[Separat källkontroll](../../experiments/004-contract-register/compare.py)
kräver nät. Den hämtar bara de offentliga indexen. Med `--export` och
en ny filsökväg kan man spara jämförelsens lokala referenser separat.
Den historiska kontrollen måste passera innan export.

```sh
python3 -B experiments/004-contract-register/compare.py --row tpdb-49
```

## Verifierad lokal evidens

En ny export var byte för byte identisk med registret. Två lokala
körningar med Python 3.12.3 gav vardera **11 av 11 godkända
[registertester](../../experiments/004-contract-register/test_register.py)**.
En borttagen rad, upprepat id, ändrat namespace med oförändrade flaggor,
obelagd sammanslagning och saknad testreferens upptäcktes.

| Granskningssignal | Rader | Exempel |
|---|---:|---|
| Annat mönster än projektets jämförelsesträng | 49 | `tpdb-454` har major 1 och namespace som slutar på 2. |
| Flera namespace för samma domän, namn och major | 18 | Både `tpdb-39` och `tpdb-454` behöver granskas. |
| Samma namespace på flera rader | 6 | Tre separata par med id 95/235, 236/260 och 237/259. |
| Omgång Q | 9 | `tpdb-230` har en annan domänstavning än `tpdb-49`. |
| Tomt namn | 1 | `tpdb-212` behåller det tomma fältets kontrollsumma. |

Signalerna överlappar. Avvikelser från ett lokalt mönster kan vara
avsiktliga. Nästa prov gäller tidsurval för de två B1-interaktionerna
i [Experiment 003](003-verified-test-persons.md).
