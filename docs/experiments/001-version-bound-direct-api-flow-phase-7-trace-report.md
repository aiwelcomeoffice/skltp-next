# Experiment 001 – Fas 7, extern spårningskontext

Status `experimental`. Lokal syntetisk arbetskopia 2026-12-13 med basrevision
`fbae1bb`. Release, kontrakt och parametrar 1.0.0.

## Fråga och profil

Kan producenten hantera ogiltig eller otillåten spårningskontext utan att
påverka sitt åtkomstbeslut? [Scenario E001-OBS-003](001-version-bound-direct-api-flow.md#5-scenario--och-förväntansmatris)
underkänner fel föräldrarelation, osäker vidarebefordran eller ändrat beslut.

**Specificerat av W3C.** För version `00` har `traceparent` ett fast format.
Trace-id och parent-id ska vara 32 respektive 16 hexadecimala tecken med
gemener. Ett id med enbart nollor är ogiltigt. Se
[W3C Trace Context, Recommendation 2021-11-23, avsnitt 3.2 och 4](https://www.w3.org/TR/2021/REC-trace-context-1-20211123/)
(läst 2026-12-13) och [projektets profilunderlag](../research/004-rest-openapi-contract-profile.md).

**Lokal experimentregel.** [Producentens telemetri](../../experiments/001-version-bound-direct-api-flow/src/main/java/se/skltpnext/experiment001/telemetry/TelemetryRecorder.java)
accepterar en enda `traceparent` i version `00` med längd 55. OpenTelemetry
validerar innehållet med rotkontext som utgångspunkt. Inga externa
`tracestate`-poster är tillåtna. Att filtrera före extraktion hindrar dem
från att följa med in i producentens span. Det innebär också att eventuell
användbar leverantörsinformation går förlorad. Framtida formatversioner
ligger utanför försöket.

## Metod och verifierbarhet

- [Stimulus](../../experiments/001-version-bound-direct-api-flow/src/main/java/se/skltpnext/experiment001/scenario/ExtendedReadStimulus.java)
  använder discovery och ett nytt DPoP-bundet token per variant.
  [Konsumenten](../../experiments/001-version-bound-direct-api-flow/src/main/java/se/skltpnext/experiment001/consumer/Consumer.java)
  ändrar spårningsfälten efter SDK-injektion före direkt HTTPS. En vanlig
  läsning med samma token och nytt DPoP-bevis följer utan återställning.
- [Oraklet](../../experiments/001-version-bound-direct-api-flow/src/main/java/se/skltpnext/experiment001/evidence/TraceBoundaryOracle.java)
  återskapar förväntad indata från konsumentens exporterade span och
  jämför med kontrollsummor vid mottagandet. Det kontrollerar att omstarter
  har eget trace-id och saknar förälder, respektive att ett fortsatt spår
  har konsumentens span som förälder. Två syntetiska leverantörsposter har
  separata läckagemarkörer.
- Producenten injicerar sin kontext med OpenTelemetry i en tom uppsättning
  HTTP-fält i minnet. Endast `traceparent` får finnas och dess kontrollsumma
  ska motsvara producentens exporterade id:n och flaggor. Detta prövar vad
  SDK:n skulle skicka. Ingen ytterligare mottagare anropas.
- [Läsningskontrollerna](../../experiments/001-version-bound-direct-api-flow/src/main/java/se/skltpnext/experiment001/evidence/ExtendedReadChecks.java)
  jämför ordnade beslut om token, avsändarbindning, lokal policy och
  läsning med audit, mottagarlogg samt fyra kontraktskontroller.
  [Evidenskontrollen](../../experiments/001-version-bound-direct-api-flow/src/main/java/se/skltpnext/experiment001/evidence/ExtendedReadEvidence.java)
  skannar kanalerna och validerar sammanfattningen mot
  [resultatschemat](../../experiments/001-version-bound-direct-api-flow/src/main/resources/experiment-001/schemas/trace-report-phase-7.schema.json).
  En separat körning beräknar om resultatet från källorna och jämför byte
  för byte före stopp.

## Riktade tester

[Enhetstesterna](../../experiments/001-version-bound-direct-api-flow/src/test/java/se/skltpnext/experiment001/scenario/TraceBoundaryTest.java)
visade att W3C-propagatorn accepterar båda leverantörsposterna före lokal
filtrering. Dubbla eller ogiltiga föräldrar ärvde ingen omgivande kontext.
[Integrationstestet](../../experiments/001-version-bound-direct-api-flow/src/test/java/se/skltpnext/experiment001/scenario/TraceBoundaryIntegrationTest.java)
upptäckte ändrade föräldrarelationer, oväntade utgående fält, saknad
indataobservation, ändrad sammanfattning och en läckagemarkör i testkonsolen.
En separat kontroll med nekande lokal policy och giltig förälder med extern
`tracestate` gav HTTP 403 med `local-policy-deny`.

Två fel i mätningen rättades under utvecklingen. Den första körningen
rapporterade core-formatets äldre validator-id. För OBS-003 hämtas nu
versionen från laddad Kappa. Nästa körning antog flaggan `01` för alla
spår. Den pinnade SDK:n sätter även en bit för slumpmässigt trace-id vid
lokal omstart. Kontrollen jämför med de exporterade flaggorna och godtar
`03` endast vid ny rot. Core-formatet och tidsgränserna är oförändrade.

## Verifierad lokal evidens 2026-12-13

[Sammanfattningen](evidence/001-phase-7/trace-worktree-20261213.json)
för `phase7-trace-20261213` visar **4/4 godkända varianter**.
Alla åtta läsningar inklusive kontrollanropen gav HTTP 200 och `allow`.

| Variant | Mottagen avvikelse | Verifierat utfall | Kontrollanrop |
|---|---|---|---|
| `malformed` | Ogiltigt tecken i parent-id | Ny lokal rot | Godkänt |
| `all-zero` | Trace-id med enbart nollor | Ny lokal rot | Godkänt |
| `oversized` | 256 tecken i version `00` | Ny lokal rot | Godkänt |
| `disallowed-tracestate` | Giltig förälder, två externa poster | Förälder bevarad, båda posterna borta | Godkänt |

De tre rötterna hade olika trace-id:n. Endast producentens `traceparent`
fanns i utgående fält för samtliga åtta läsningar. Nio källkanaler
och sammanfattningen gav noll skanningsträffar. Läckagekontrollen täcker
de registrerade markörerna och de kodningar som skannern söker efter.
`dependencyMillis` avser tokenanrop, variant och kontrollanrop i ordning.
Varje anrop hade ett observerat försök med tidsgräns 300 ms.

Följ [körinstruktionerna](../../experiments/001-version-bound-direct-api-flow/README.md#fas-7--extern-spårningskontext)
med Temurin 25.0.5.1+2 och Maven 3.10.3. `./mvnw -B -ntp clean verify`
gav 76 godkända tester utan överhoppade fall, inklusive 66 core-kombinationer.
Samtliga 93 Java-filer klarade `javac --release 25 -Xlint:all -Werror`.
Den paketerade CLI:n klarade förkontroller, validering och readiness.
`run-trace-extended` och `validate-trace-extended` gav båda exit 0.
Stopp tog bort privat material. Omvalidering efter stopp gav väntat exit 2.
En extra körning av de delade läsningskontrollerna i 1.0.1
(`phase7-media-101-posttrace-20261213`) godkände åter 406 och 415, med
återhämtning och separat omvalidering.

**Slutsats.** Den lokala profilen klarade de fyra fallen utan att ändra
åtkomstbeslutet. Evidensen är från en arbetskopia med ändringar och omfattar
ingen distribuerad vidarebefordran. Den efterföljande
[OBS-004-rapporten](001-version-bound-direct-api-flow-phase-7-separation-report.md)
behandlar återanvända och externt valda giltiga trace-id:n.
