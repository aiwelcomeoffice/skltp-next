# Från RIVTA till testbara vårdflöden

Status `research`. Senaste sakgranskning 2026-12-19.

## Vad ska vi importera först?

Börja med **vårdkontakter** och lägg till **diagnoser** när den första
läsningen fungerar. De två tjänsterna NPÖ och 1177 journal har gemensamma
versionskandidater för båda. Vi kan då upptäcka om två producenter blandar
ihop patienter eller om en diagnos försvinner för att en kontakt saknas.
[Versionsmatrisen](012-rivta-versions.md) visar belägg, avvikelser och
fältkontroller. [Testdatastudien](013-synthetic-care-data.md) visar hur
flödet kan provas utan en extern personuppgiftstjänst.

Här avser **import** tre skilda steg. Inventera först identifierare och
källhänvisningar. Översätt sedan ett granskat verksamhetsbehov i taget till
egna scenarier och syntetiska data. Pröva sist ett separat REST/OpenAPI-kontrakt
mot dessa scenarier. Bara det första steget har gjorts brett. Inga
originalpaket, journaler eller SOAP-implementationer har lagts i kärnan.
Se [projektets hypotes](../../AGENTS.md) och [T2-avgränsningen](001-inera-reference-architecture.md).

## Specificerat och observerat hos utgivarna

- **Inera** beskriver i [Utveckling](https://rivta.se/development.html)
  ansvaret för de nationella tjänstekontraktens livscykel. [Ärenden](https://rivta.se/begaran/)
  skiljer kvalitetssäkring av en releasekandidat från paketering, publicering
  och borttagning. [Aktuella tjänstekontrakt](https://www.inera.se/tjanster/stod-i-teknisk-anslutning/tjanstekontrakt/)
  ger separata ingångar per tjänst. De tre tjänstesidorna täcker delvis
  samma behov.
- **Inera, NTjP**, [Ineras informationstjänster](https://inera.atlassian.net/wiki/spaces/NTJPP/pages/3359539201)
  (2026-02-26), anger konto och minst v2 för DomDB och TAK. Inga
  sådana anrop gjordes. [Rivta.se:s kontraktsvy](https://rivta.se/tkview/#/contracts)
  är en webbapplikation. Som öppet jämförelseunderlag användes TPDB:s
  [domäner](https://integrationer.tjansteplattform.se/tpdb/tpdbapi.php/api/v1/domains)
  och [kontrakt](https://integrationer.tjansteplattform.se/tpdb/tpdbapi.php/api/v1/contracts)
  (v1), som även förekommer i vyns [klient](https://rivta.se/tkview/main.bundle.js).
- **rivta-domains**, [offentlig projektlista, Bitbucket API 2.0](https://api.bitbucket.org/2.0/repositories/rivta-domains?pagelen=100&fields=next,size,values.slug),
  innehöll 84 projekt inklusive `best-practice`, lokala projekt och
  tillämpningsspecifika varianter. I 21 projekt kunde interaktionsmappar på
  standardgrenen räknas upp innan API:t begränsade fortsatt läsning (HTTP 429).
  Exempelvis förekommer [ProcessBiobankSample](https://bitbucket.org/rivta-domains/riv-application.sbr.biobank.sample/src/HEAD/schemas/interactions/)
  och [GetDispensedDrugs](https://bitbucket.org/rivta-domains/riv.clinicalprocess.activityprescription.logistics/src/HEAD/schemas/interactions/)
  där men inte som namn i TPDB-uttaget. Deras nationella status är okänd.
  Den separata taggkontrollen i [research 012](012-rivta-versions.md)
  gjordes före begränsningen.

Källorna ovan lästes 2026-12-19. Där datum saknas är detta observationer
av löpande webbsidor eller API-svar utan verifierat utgivningsdatum.

## Egen mätning av indexet

[Domänlistan som CSV](011-domain-batches.csv) fördelar **alla 82
domänetiketter och 504 rader i TPDB-uttaget** efter första granskningsomgång.
Det ger 393 olika par av domän och namnfält (ett tomt namn ingår), 492
tripplar om även `major` räknas och 501 olika namespace-strängar.
Ingen av dessa summor anger antal aktiva nationella kontrakt.

- `se.apotekensservice:lf` har 18 rader men 15 unika namespace.
  Samma kortnamn kan dessutom förekomma i flera domäner.
- `GetObservations` förekommer med `major=1` och namespace som slutar på
  `:2`. Den avvikande etiketten `cliniralprocess:logistics:logistics`
  förekommer bredvid `clinicalprocess:logistics:logistics`. Behåll sådana
  avvikelser tills källorna har jämförts.
- `other_pattern` räknar 49 rader som avviker från den lokala jämförelsesträngen
  `urn:riv:{domain}:{name}Responder:{major}`. Där ingår också andra
  prefix som `urn:riv-application`. Detta är en signal för granskning,
  ingen standardvalidering. Felstavningen ovan kan tvärtom passera mönstret.

Reproducera från reporoten med Python 3.12 och nätåtkomst.

```sh
python3 docs/research/checks/tpdb.py
```

[Kontrollen](checks/tpdb.py) förenar via domän-id, jämför alla domänantal
och verifierar SHA-256 över sorterade tabseparerade fält
`domainName, name, major, namespace` (UTF-8, LF). Resultat 2026-12-19
var `82 504 501` och förväntad kontrollsumma. Vid ändring krävs ny
avstämning. Kontrollen upptäcker även namnbyten med oförändrade antal.
Indelningen i batcher är en manuell bedömning.

## Tolkning

En katalograd ger en sökträff. En tagg ger en teknisk jämförelsepunkt.
En tjänstesida anger ett användningssammanhang. Att välja högsta nummer,
räkna trafik utifrån antalet katalograder eller översätta en hel domän på
en gång skulle blanda dessa tre. Urvalet prioriterar gemensam användning,
tydligt testutfall och låg risk för sidoeffekter. Det kan omprövas för en
namngiven pilotkund. Varken efterfrågan eller trafikandel har mätts.

## SKLTP Next-förslag

### Importordning

Antalen nedan är **domäner / rader att granska**. En domän räknas en gång,
även om dess kontrakt provas i olika omgångar. Varje omgång delas upp i
enskilda läsningar eller sammanhängande par. Börja med B0 och B1. Senare
omgångar kan väljas utifrån det konkreta vårdflödet.

| Omgång | Omfattning | Börja med | Vad måste gå att visa innan utökning? |
|---|---:|---|---|
| B0. Identitet, organisation och åtkomst | 17 / 130 | Studera `GetPersonsForProfile`, `GetUnit`, `CheckBlocks`, `CheckConsent` och `StoreLog`. Använd lokala dubblar för två producenter och tre patienter. | Avslag före läsning, rätt uppgiftsägare och separat audit utan patientdata. Håll personal, invånare och anropande system isär. |
| B1. Kontakter och diagnoser | 2 / 10 | `GetCareContacts`, därefter `GetDiagnosis`. | Samma lokala id i två system, tomt svar, valfri kontaktlänk och nekad läsning kan särskiljas. |
| B2. Journal och plan | 2 / 3 | `GetCarePlans` och `GetActivities`. Utöka B1-domänerna med `GetCareDocumentation` och `GetFunctionalStatus` efter versionskontroll. | Skilj rättelse från ny post. En version som inte får visas ska inte läcka i historik, sökresultat eller loggar. |
| B3. Mätning och svar | 3 / 18 | `GetObservations`, `GetLaboratoryOrderOutcome`, sedan `GetRequestActivities`, `GetReferralOutcome` och `GetImagingOutcome`. | Pröva enhet, tid, svarsversion och rättelse. Ett uteblivet svar får inte bli ett normalt mätvärde. Håll remissstatus och utlåtande isär. |
| B4. Särskilda ändamål | 6 / 16 | Separera `GetVaccinationHistory`, `GetMedicationHistory`, `GetAlertInformation`, `GetMaternityMedicalHistory` och registeruttag. | Separat ändamål och kodgranskning per del. Okänd varningsstatus får inte bli ett besked om att varning saknas. Kräver sakkunnig före kliniska slutsatser. |
| B5. Invånartjänster | 11 / 84 | `GetAvailableTimeslots`, `GetListing`, formulär och erbjudanden. | Visad ledig tid kan ha försvunnit. Kontrollera aktör, ombud, giltighet och isolering. Flytta varje ändring, även `MakeBooking`, till B6. |
| B6. Skrivning och kvittenser | 15 / 95 | Välj en process, exempelvis bokning eller `ProcessRequest` med bekräftelse. Separera intyg, betalning och spärrändring. | Dubblett, avbrott efter lagring, omkastad ordning, återkallelse och okänt utfall måste hanteras före fler skrivningar. Inga blinda omförsök. |
| L. Separat migreringsstudie | 20 / 139 | Exempelvis engagemangsindex, register, äldre uttag och apoteksflöden. | Verifiera aktuell ägare och ersättare först. Pröva hur en konsument hittar alla relevanta producenter när bara patienten är känd. |
| Q. Avvakta identifiering | 6 / 9 | Kontrollera namn, ägare, prefix och möjlig aliasrelation, inklusive två varianter av `ProcessClaimSpecification`. | Ingen automatisk rättning, sammanslagning eller generering. Motivera varje manuell koppling. |

L och Q är sidospår. En skrivning i en tidig domän ligger alltid kvar bakom
B6:s kontroller. En identifierarkonflikt stoppar just den posten oavsett
batch. Att `GetAlertInformation` provas senare innebär att tidigare
experiment saknar underlag för en kliniskt komplett översikt.

### Arbetsgång för varje kandidat

1. Registrera utgivare, tjänst, roll, domän, interaktion, namespace,
   kontraktsversion, domäntagg, revision, URL, läsdatum, nyanslutningsstatus
   och rättigheter. Bevara motstridiga observationer var för sig.
2. Jämför tjänstekontraktsbeskrivning (TKB), schema med importer, kodverk,
   ändringsnoteringar, tjänstens tillägg och testsvit. Markera tvingande
   uppgift, villkor, förlust och oklarhet per fält. Oklara rättigheter
   innebär endast länk och egen analys.
3. Beskriv ett behov, uppgiftsägare, åtkomstgräns och positivt samt negativt
   test. Bind syntetiskt scenario till en granskad version. Håll eventuella
   översättningar vid kanten och publicera ingen extern anslutning.
4. Jämför ny och föregående version på samma data. Vid oförenlig ändring
   bevara tidigare underlag och stoppa främjande av kandidaten. Utred
   bakåtkompatibilitet och ny version innan användning i fler flöden.

Öppna frågor är full täckning mot utgivarens fastställda releaser,
publiceringsrätt, exakt tjänsteprofil och hur flerkällesökning ska fungera.
Nästa falsifierbara steg finns i [CURRENT-WORK](../../CURRENT-WORK.md).
