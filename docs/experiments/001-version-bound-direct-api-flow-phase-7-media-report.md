# Experiment 001 – Fas 7, medietyper

Status `experimental`. Lokal syntetisk arbetskopia 2026-12-13 med basrevision
`fbae1bb`. **E001-CON-003 gav två `pass` i release 1.0.1.** Utfallet för
1.0.0 finns kvar nedan som negativ kontroll.

## Rättning i release 1.0.1

Den 2026-12-13 prövades om samma anrop och samma scenarioorakel kunde
ge två godkända avslag genom att dokumentera producentens faktiska 415.
[Kontrakt 1.0.1](../../experiments/001-version-bound-direct-api-flow/src/main/resources/experiment-001/contracts/read-api-1.0.1.openapi.json)
behåller den kroppslösa läsoperationen. Den lokala regeln tillåter utelämnad
`Content-Type` eller `application/json`. Övriga värden ger 415. Detta val
gäller experimentets enkla headerfall enligt [medietypsanalysen](../research/009-bodyless-read-media-types.md).
Att införa en operation med request body hade ändrat vad scenariot prövar.

Det nya svaret använder `application/problem+json`, befintligt problemschema
och fasta värden för status 415 samt problemtypen
`urn:skltp-next:experiment-001:error:unsupported-media-type`.
[Kontraktstestet](../../experiments/001-version-bound-direct-api-flow/src/test/java/se/skltpnext/experiment001/contract/MediaContractTest.java)
jämför hela kontrakten efter att ha tagit bort tillägget och normaliserat
versionsnumret. Fel status i kroppen, fel problemtyp, fel medietyp och
odokumenterad HTTP-status ska fortfarande underkännas. Klienter som är
pinnade till 1.0.0 måste byta kontrakt för att känna igen felstatusen.

[Releaseindex 1.0.1](../../experiments/001-version-bound-direct-api-flow/src/main/resources/experiment-001/release/index-1.0.1.json)
byter bara kontraktsreferensen utöver eget versionsnummer. De övriga tolv
referenserna och parametrarna är oförändrade. Samma version följer med
från förberedda fixturer till signerad tjänstemetadata, discovery,
producentens och konsumentens validatorer, audit och evidens. Ett byte
av förberedd version efter start ska upptäckas av discovery och omvalidering.

| Separat CLI-körning | `wrong-content-type` | `unacceptable-accept` | Återhämtning | Exit vid körning och omvalidering |
|---|---|---|---|---|
| [1.0.1](evidence/001-phase-7/media-101-20261213.json) | 415 `pass` | 406 `pass` | 200 i båda fallen | 0 |
| [Kontroll 1.0.0](evidence/001-phase-7/media-100-control-20261213.json) | 415 `fail` | 406 `pass` | 200 i båda fallen | 1 |

Båda körningarna klarade release-, kontrakts- och verktygskontrollerna
och gav noll träffar i tio skannade källkanaler vardera. Vid försök att
köra core-sviten med 1.0.1 avvisade CLI:t kommandot med exit 64. Efter
stopp var privat state borttaget och båda omvalideringarna gav exit 2.
`./mvnw -B -ntp clean verify` passerade med 73 tester utan fel eller
överhopp, inklusive alla 66 core-kombinationer på 1.0.0. Alla 89 Java-filer
kompilerade med `javac --release 25 -Xlint:all -Werror`.

Följ [körinstruktionerna](../../experiments/001-version-bound-direct-api-flow/README.md#fas-7--medietyper).
Release 1.0.1 används enbart för den avgränsade omprövningen. Core,
AUTHN och DPoP ligger kvar på 1.0.0. Tidigare evidens och core-klassificering
är oförändrade.

## Ursprunglig fråga och utfall i 1.0.0

[Scenariooraklet i avsnitt 5](001-version-bound-direct-api-flow.md#5-scenario--och-förväntansmatris)
kräver att båda avvikelserna nekas med respektive **kontrakterad** status
före läsning. Acceptans, fel status eller odokumenterad status falsifierar
den fördjupade egenskapen. Detta är ett krav i SKLTP Next:s experiment.

| Variant | Enda avvikelse från normal GET | HTTP | Svar enligt OpenAPI hos producent och konsument | Läsningar vid avslag | Återhämtning | Utfall |
|---|---|---|---|---:|---|---|
| `wrong-content-type` | `Content-Type: text/plain` | 415 | Båda underkände | 0 | 200, en läsning | `fail` |
| `unacceptable-accept` | `Accept: text/plain` | 406 | Båda godkände | 0 | 200, en läsning | `pass` |

Det [oförändrade kontraktet 1.0.0](../../experiments/001-version-bound-direct-api-flow/src/main/resources/experiment-001/contracts/read-api-1.0.0.openapi.json)
täcker 406 med `application/problem+json`. Det saknar 415. Båda felsvaren
matchade sina lokala problemtyper och statusar. Konsumenten registrerade
415 som `undocumented-error`. Att räkna rätt statuskod som tillräcklig
skulle dölja avvikelsen.

## Avgränsning och implementation i 1.0.0

- [Medietypsanalysen](../research/009-bodyless-read-media-types.md) skiljer
  experimentregeln från HTTP och OpenAPI. Båda anropen är kroppslösa.
  En GET med innehåll skulle också ändra fixturens form.
- [Stimulus](../../experiments/001-version-bound-direct-api-flow/src/main/java/se/skltpnext/experiment001/scenario/ExtendedReadStimulus.java)
  använder discovery, ett nytt DPoP-bundet token per variant och direkt HTTPS.
  En normal läsning följer varje negativt anrop med samma token, ny proof och
  samma endpoint utan mellanliggande återställning.
- [Producenten](../../experiments/001-version-bound-direct-api-flow/src/main/java/se/skltpnext/experiment001/producer/ProducerDouble.java)
  bedömer medietypen från mottagna headers före läsningen. Den lokala regeln
  behövs separat från Kappa. I körningen godkände Kappa requesten med fel
  `Content-Type` och underkände den med oacceptabel `Accept` på båda sidor.
  För 415 bevaras validatorns avslag och den syntetiska producenten skickar
  felet så att också konsumenten kan bedöma det.
- [Oraklet](../../experiments/001-version-bound-direct-api-flow/src/main/java/se/skltpnext/experiment001/evidence/MediaTypeOracle.java)
  jämför skickade headers, HTTP-utfall, kontraktets svarslista, faktiska
  valideringar, beslut och mottagarlogg. Det kontrollerar även återhämtning.
  I [resultatet](evidence/001-phase-7/media-worktree-20261213.json) avser
  `dependencyMillis` tokenanrop, negativt anrop och återhämtning i denna ordning.
  De tre anropen hade var sitt observerat försök och 300 ms tidsgräns.
- [Evidenskontrollen](../../experiments/001-version-bound-direct-api-flow/src/main/java/se/skltpnext/experiment001/evidence/ExtendedReadEvidence.java)
  skannar tio källkanaler och kontrollerar sammanfattningen mot
  [resultatschemat](../../experiments/001-version-bound-direct-api-flow/src/main/resources/experiment-001/schemas/media-report-phase-7.schema.json)
  och canaryregistret före export. Omvalideringen beräknar sammanfattningen
  på nytt, jämför den byte för byte och skannar den igen.

## Reproduktion och verifiering av 1.0.0

Följ [körinstruktionerna](../../experiments/001-version-bound-direct-api-flow/README.md#fas-7--medietyper)
med Temurin 25.0.5.1+2 och Maven 3.10.3. Två lokala körningar gav samma variantutfall.
Den sparade slutkörningen `phase7-media-final-20261213` upprepade
`phase7-media-20261213` efter en avgränsning av mönstret för enkel medietyp
och en uppdelning av oraklets tidskontroll. Båda klarade miljö-, release-, kontrakts-, verktygs- och readinesskontrollerna.
`run-media-extended` och separat `validate-media-extended` gav båda exit 1
med utfallen ovan. De tio källkanalerna gav noll skanningsträffar.
Efter stopp saknades privat state och omvalideringen gav exit 2 som väntat.

`./mvnw -B -ntp clean verify` passerade med 70 tester, noll fel och
inga överhoppade tester. Alla 66 core-kombinationer ingick. Strikt kompilering
med `javac --release 25 -Xlint:all -Werror` passerade för 87 Java-filer. [Integrationstestet](../../experiments/001-version-bound-direct-api-flow/src/test/java/se/skltpnext/experiment001/scenario/MediaTypeIntegrationTest.java)
kontrollerar att ett odokumenterat 415 ger `fail`. Det prövar även ändrad
rapport, status och fixtur, otillåten läsning, utebliven återhämtning,
ändrad konsolkanal och borttagen kontraktsevidens.

## Slutsats och begränsningar för 1.0.0

Den fördjupade egenskapen är **falsifierad för 1.0.0**. Båda sidor upptäckte
kontraktsavvikelsen och inget negativt anrop ledde till läsning. Inget
[falsifieringsvillkor för core](001-version-bound-direct-api-flow.md#1-hypotes-och-falsifieringslogik)
reproducerades. Fas 6:s klassificering `styrkt` inom core-scope kvarstår.

Resultatet gäller två enkla headerfall på loopback. Listor, vikter och
full innehållsförhandling ingår inte. Skanningen avser registrerade
syntetiska värden, kända kodningar och de angivna kanalerna. Den sparade
sammanfattningen räcker för granskning av utfallen. Full omskanning kräver
ny körning. Det gemensamma äldre core-formatet har kvar etiketten
`kappa-2.0.5` som Fas 4 kontrollerar. Medietestet läser i stället
`kappa-2.1.1` ur det laddade bibliotekets Maven-metadata.

Den ursprungliga körningen lämnade frågan om en ny release öppen. Den
avgränsade omprövningen ovan behåller headerregeln. En eventuell framtida
produktionsprofil är fortfarande öppen. Nästa scenario är `E001-OBS-003`.
