# Utvecklingsplan för en lokal syntetisk testmiljö

Status `proposal`. Uppdaterad 2026-12-22.
[Framtidsmål och gränser](FUTURE-GOALS.md) gäller för alla steg.
[CURRENT-WORK.md](CURRENT-WORK.md) anger nästa avgränsade uppgift.
Flytta fram planen med verifierade resultat och behåll rapporterna länkade
från [PROJECT-STATE.md](PROJECT-STATE.md).

## Utgångsläge

| Underlag | Vad vi kan återanvända | Vad vi behöver bygga |
|---|---|---|
| [Experiment 001](experiments/001-version-bound-direct-api-flow/README.md) | Lokala HTTPS-anrop, discovery, OAuth, kontraktskontroller, fel och telemetri | Köra samma slags kontroller på egna vård-API:er |
| [Experiment 002](docs/experiments/002-as-error-comparison.md) | Separata processer, avbrott och återkallelse | Pröva felklassificering vid gammal IAM-metadata och saknad auditpost vid felaktig signatur |
| [Experiment 003](docs/experiments/003-synthetic-care.md) | Två minnesdatabaser, sex kontrollfall, tre verifierade patientalias | Tidsurval, åtkomstbeslut och delsvar |
| [Kontraktsregister](docs/experiments/004-contract-register.md) | 82 domänetiketter, 504 spårbara rader och fyra profilkandidater | Utred flaggor, kartlägg övriga versioner och verifiera beteenden |

De lokala försöken ger ännu ingen fullständig kontraktstäckning.

Första steget ryms i den befintliga utvecklingsmiljön med Python 3.12
och SQLite. Följ [körguiden](experiments/001-version-bound-direct-api-flow/README.md#prerequisites)
för pinnad JDK och Maven Wrapper när Java-experimenten behövs. Börja med
minnesdatabaser och lokala processer. Varken containrar eller en extern
databasserver är en förutsättning för planen.

## 1. Verifiera testpersoner

**Verifierat för tre patienter 2026-12-22.** [Två lokala körningar](docs/experiments/003-verified-test-persons.md)
gav 17 av 17 godkända tester vardera. Vid nya personroller och årskullar
måste motsvarande källkontroll och bindning göras för dem.

**Första leverans.** Knyt tre patientalias i Experiment 003 till tre olika
verifierade testpersoner. Samma person ska kunna förekomma hos båda
producenterna utan att deras lokala nycklar eller journaler blandas ihop.

1. Granska Skatteverkets aktuella öppna distribution mot
   [källstudien](docs/research/013-synthetic-care-data.md) och
   [kontrollprogrammet](docs/research/checks/test_numbers.py). Programmet
   gör en nätbaserad mängdkontroll. Det kontrollerar i dag ingen persons
   medlemskap åt ett test.
2. Skilj förberedelsen från körningen. Versionssätt ett manifest med
   utgivare, distribution, resurs-id, URL, läsdatum, SHA-256 per råfil,
   typ, urvalsregel och fast referensdag. Förbered endast nödvändiga
   publika filer i en separat lokal katalog utanför Git. Dokumentera hur
   en ny utvecklare upprepar förberedelsen. Lås och kontrollera även
   byggberoenden innan den nätfria körningen.
3. Kontrollera filerna mot manifestet före databasbygge. Kontrollera exakt
   listmedlemskap, typ, format, kontrollsiffra, datum och ålder vid
   händelsen. Hantera dubbletter en gång och uteslut motstridiga poster,
   inklusive de oklara posterna i [studien](docs/research/013-synthetic-care-data.md).
   Välj i fast ordning utan återläggning per person. Tillåt återanvändning
   enbart för en uttryckligen gemensam person i scenariot.
4. Bind varje personroll före inläsning. Behåll kopplingen i minnet,
   använd alias internt och använd nummer endast vid en lokal testgräns där
   formatet krävs. Kasta koppling och databaser även vid fel. En
   personoberoende operation behöver ingen påhittad patient.
5. Testa saknad fil, fel hash, fel typ, tomt urval, saknad bindning,
   dubbel tilldelning och nummer utanför tillåtet urval. Använd borttagen
   post i ett kontrollerat delurval för det sista fallet. Stoppa före
   journalåtkomst, utan reservnummer, nätanrop eller utskrift av värdet.

**Klart när** två helt lokala körningar ger samma urval och sakresultat,
de sex tidigare kontrollerna passerar med verifierade bindningar och
negativa fall stoppar som avsett. Granska loggar, fel, spår och rapporter
för läckage. Publicera bara källrevision, regelversion, fall-id, antal
och utfall. Vid källändring krävs ny granskning och jämförelse av urvalet.

## 2. Gör alla kontrakt spårbara

**Radregistret verifierat 2026-12-22.** [Experiment 004](docs/experiments/004-contract-register.md)
stämde av hela uttaget. 68 rader har granskningsflaggor. Kvar är
versionsgranskning och beteendetester per profil.

Skapa ett maskinläsbart register i repot. Utgå från
[domänfördelningen](docs/research/011-domain-batches.csv) och
[uttagets kontrollsumma](docs/research/checks/tpdb.py). CSV-filen innehåller
antal per domän. För att få enskilda rader behöver vi återskapa eller
stämma av uttaget. Bevara ändringar som en ny daterad jämförelse.
Spara egna referenser och analyser. Länka till material med oklara
rättigheter.

| Nivå | Vad som ska kunna följas |
|---|---|
| Källrad | Stabil lokal nyckel, källa, datum, domän, originalnamn, namespace, major, omgång och eventuell konflikt eller dubblett |
| Kontraktsversion | Utgivare, interaktion, full version, tjänsteprofil, roll, tagg/revision, belägg, villkor, avvikelser och kända förluster |
| Lokalt test | Verksamhetsregel, scenario-id, dataversion, förväntat utfall, lokal operation, testkommando och länk till senaste evidens |

Behåll kopplingar i båda riktningarna. En källrad kan kräva flera
profiltester. Flera rader kan dela test först efter belagd likvärdighet.
Kontrollera även publicerade releaser, tjänstetabeller och fynd utanför
TPDB, exempelvis de två [identifierade luckorna](docs/research/011-rivta-inventory.md).
Låt aldrig ett kortnamn eller högsta versionsnummer avgöra kopplingen.

**Klart när** varje ursprunglig rad går att följa eller har en uttrycklig
blockering med orsak och nästa kontroll. Testa att en tappad rad, ändrat
namespace, obelagd sammanslagning eller saknad testreferens upptäcks.
Källor som kräver avtal markeras som blockerade och övrigt arbete fortsätter.

## 3. Pröva första vårdflödet från början till slut

| Del | Leverans | Godkänt lokalt resultat |
|---|---|---|
| 3a. Tidsurval | Utöka Experiment 003 med [kontakter 3.0 och diagnoser 2.0](docs/research/012-rivta-versions.md) som jämförelse för NPÖ och 1177 journal | En öppen kontakt överlappar perioden. En diagnos med tidpunkter på var sin sida utelämnas. Enbart signering i perioden ger träff. Pröva gränsdatum, tidszon, tomt svar och delsvar. |
| 3b. Åtkomst | Simulera organisation, enhet, personal, invånare, ombud, system, vårdrelation, spärr och samtycke | Skilda beslut per producent. Nekad eller okänd behörighet ger noll journalläsningar. Audit kan granskas separat utan personuppgifter. |
| 3c. API | Beskriv först kontaktläsning och därefter diagnosläsning i egna versionssatta OpenAPI-kontrakt med autentisering, fel och kompatibilitetsprov | Validera konsument och producent var för sig. Bevara fristående diagnoser och skilj tomt, ofullständigt, nekat och misslyckat svar. |
| 3d. Två producenter | Kör lokal konsument, katalog, tillitsmetadata, tokenutgivare och två producenter över loopback | Från känd organisation och API når konsumenten rätt producent direkt. Vid en långsam eller otillgänglig källa märks resultatet ofullständigt. Inga felkopplingar eller tysta omförsök. |

Pröva separat hur konsumenten hittar relevanta organisationer när bara
patienten är känd. Börja med en lokal, förutbestämd lista som kontrollfall.
Redovisa den begränsningen tills upptäckt av okända producenter har testats.
Behåll tidigare experimentorakel och evidens oförändrade.

## 4. Utöka till hela inventeringen

Ta en interaktion eller ett sammanhängande par i taget. Använd samma
arbetsgång för samtliga omgångar. Fördelningen nedan avser första
granskning per domän enligt [inventeringen](docs/research/011-rivta-inventory.md).

| Omgång | Domäner | Rader | Första lokala kontroll |
|---|---:|---:|---|
| B0 | 17 | 130 | Identitet, organisation, spärr, samtycke och audit före och efter avslag |
| B1 | 2 | 10 | Kontakter och diagnoser med överlappande lokala id:n |
| B2 | 2 | 3 | Journal och planer med rättelser och dolda versioner |
| B3 | 3 | 18 | Observationer, provsvar, remisser och bilder med enhet och svarsstatus |
| B4 | 6 | 16 | Läkemedel, vaccinationer, varningar, mödravård och register med separata ändamål |
| B5 | 11 | 84 | Invånartjänster med ombud och inaktuella bokningstider |
| B6 | 15 | 95 | Skrivningar och kvittenser med dubblett, avbrott efter lagring, okänt utfall och återställning |
| L | 20 | 139 | Äldre flöden, register och migreringsbehov i fristående jämförelsefall |
| Q | 6 | 9 | Utred namn, ägare och version innan beteendet simuleras |
| **Summa** | **82** | **504** | **Utgångsläge 2026-12-19** |

Börja utreda L och Q redan när registret byggs. Behåll ursprungsraden
när arbetet flyttas till en annan omgång. Tillämpa B6:s kontroller på
alla skrivningar, även i tidigare omgångar. Simulera mottagare, lagring
och sidoeffekter lokalt, inklusive exempelvis meddelanden och betalningar.

### Arbetsgång per kontraktsversion och profil

1. Kontrollera källor och villkor. Beskriv aktör, uppgiftsägare,
   behörighet, obligatoriska och villkorade fält, kodverk och tidsregler.
   Dokumentera informationsförlust och antaganden.
2. Skriv förväntade svar och tillståndsändringar oberoende av koden.
   Skapa minsta syntetiska data med fast klocka och verifierade personer.
3. Implementera lokal konsument och producent eller en separat
   jämförelse vid kanten. Motivera vilken del av behovet som får ett
   eget REST/OpenAPI-kontrakt. Validera kontrakt och jämför versioner.
4. Pröva lyckat fall, felaktig indata, nekad åtkomst och beroendefel.
   Pröva tomma svar, delsvar, motstridiga källor, versionsfel och
   skrivfel där de är relevanta. Motivera varje undantag.
5. Verifiera observerbara beslut, antal anrop, lagrat slutläge och
   frånvaro av läckage. Stoppa, städa och kör om från tomt läge.
   Länka evidens till registret och uppdatera båda minnesfilerna.

## 5. Kör och mät hela miljön

Bygg körstödet stegvis från första fallet. Dokumentera förberedelse,
start, ett valt test, helsvit, stopp och återställning i repot.
Kör lokalt med utgående trafik blockerad utanför loopback. Pröva att en
extern destination nekas före anslutning och att ett avbrutet test går
att städa. Simulera fördröjning, bortfall, omstart, gammal metadata och
återkallelse på samma värd. Inga externa testmiljöer krävs.

Rapportera två separata mått för varje daterad inventering och omgång.

- **Inventeringsgrad** är antal utredda källrader delat med samtliga källrader.
  Visa dubbletter, nya fynd och olösta konflikter separat.
- **Testtäckning** är antal lokalt verifierade kombinationer av kontrakt,
  version och profil delat med alla identifierade kombinationer.
  Redovisa godkända, underkända, ej körda, blockerade och osäkra utfall.
  En kombination kräver att alla tillämpliga fall passerat på aktuell
  revision. Ett statiskt exempelsvar räcker aldrig.

Kalla en avgränsad inventering **komplett lokalt testad** först när båda
måtten är 100 procent, alla källrader har belagd koppling, inga luckor
eller blockeringar kvarstår och två rena helkörningar ger samma sakresultat.
Om antalet versioner ännu är okänt, visa antal och luckor utan procentsats.
Vid ändrad källa eller implementation ska berörda resultat prövas på nytt.
Omfattningen av alla nationellt aktiva kontrakt är fortfarande okänd.
