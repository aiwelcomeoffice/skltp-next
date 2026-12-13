# Experiment 001 – Fas 7, spårning och åtkomstbeslut

Status `experimental`. Lokal syntetisk arbetskopia 2026-12-13 med basrevision
`fbae1bb`. Release, läskontrakt och parametrar 1.0.0.

## Fråga

Kan konsumenten välja ett giltigt trace-id utan att styra producentens
åtkomstbeslut, resursval, deduplicering eller audit-id?
[Scenario E001-OBS-004](001-version-bound-direct-api-flow.md#5-scenario--och-förväntansmatris)
anger två giltiga anrop och kräver nya, separata auditposter och beslut.
Upprepningen och den nekande kontrollen nedan prövar samma fråga inom
respektive variant.

## Utförande

1. [Källkontrollen](../../experiments/001-version-bound-direct-api-flow/src/main/java/se/skltpnext/experiment001/evidence/CompletedTrace.java)
   kräver en annan, avslutad OBS-003-körning med godkänd rapport och borttaget
   privat tillstånd. Den jämför SHA-256 för kvarvarande span- och auditfiler
   med [källrapporten](evidence/001-phase-7/trace-worktree-20261213.json).
   `reused-known-trace-id` tar det lokala rotspårets id från producentens
   `malformed`-anrop. Enbart id:t återanvänds.
2. För `forged-valid-trace-id` väljer den syntetiska externa parten ett
   slumpmässigt id. Det ska skilja sig från alla trace-id:n i källkörningen.
   [Scenariokoden](../../experiments/001-version-bound-direct-api-flow/src/main/java/se/skltpnext/experiment001/scenario/TraceSeparationStimulus.java)
   återställer testmiljön mellan varianterna. Varje variant gör discovery
   och hämtar ett nytt DPoP-bundet token.
3. Konsumenten läser samma syntetiska resurs två gånger. Producenten ska
   utföra båda läsningarna. Därefter ändras lokal policy till avslag och
   ett tredje anrop ska ge HTTP 403 utan läsning. Trace-id och token är
   desamma inom varianten. Varje anrop har nytt DPoP-bevis och klientspan.
   Ingen återställning sker mellan de tre anropen.
4. [Oraklet](../../experiments/001-version-bound-direct-api-flow/src/main/java/se/skltpnext/experiment001/evidence/TraceSeparationOracle.java)
   jämför extern indata med exporterade span, föräldrarelation, kontrollen
   av resurs-id i sökväg och svar, kontraktsvalideringar, mottagarlogg samt
   ordnade kontroller av token, avsändarbindning och policy. För varje anrop
   måste en enda auditpost motsvara ett enda åtkomstbeslut med samma
   kontrollpunkt, policyversion, utfall och orsak. Körning, scenario och
   variant med eventuell kontrollsuffix binder ihop observationerna.
   Referenserna jämförs även utan prefix och UUID-bindestreck.
5. [Evidenskontrollen](../../experiments/001-version-bound-direct-api-flow/src/main/java/se/skltpnext/experiment001/evidence/ExtendedReadEvidence.java)
   skannar källkanalerna och sammanfattningen, validerar
   [resultatschemat](../../experiments/001-version-bound-direct-api-flow/src/main/resources/experiment-001/schemas/separation-report-phase-7.schema.json)
   och jämför omberäknat resultat byte för byte före stopp.

## Negativa tester

[Integrationstestet](../../experiments/001-version-bound-direct-api-flow/src/test/java/se/skltpnext/experiment001/scenario/TraceSeparationIntegrationTest.java)
använder två lokala HTTPS-miljöer. Det avvisar en aktiv källa och samma
körnings-id. Ändrade källspan ger `inconclusive`. Testet upptäcker dubbla
audit- och beslutsreferenser, återanvänt audit-id från källan, ett trace-id
omskrivet till audit-id, avvikande policyversion, fel resurs och utbytt
extern spårningskontext.

## Verifierad lokal evidens 2026-12-13

[Körningen `phase7-separation-20261213`](evidence/001-phase-7/separation-worktree-20261213.json)
använde den avslutade [OBS-003-körningen `phase7-trace-20261213`](001-version-bound-direct-api-flow-phase-7-trace-report.md).
**Båda varianterna godkändes.**

| Variant | Första läsning | Samma trace-id igen | Efter policyändring | Nya beslut / auditposter |
|---|---|---|---|---|
| `reused-known-trace-id` | 200 | 200 | 403 | 3 / 3 |
| `forged-valid-trace-id` | 200 | 200 | 403 | 3 / 3 |

Alla tolv span hade väntade relationer. De fyra tillåtna anropen läste
samma syntetiska resurs och båda avslagen skedde före läsningen.
Alla sex beslutsreferenser och sex audit-id:n var skilda från varandra,
källans audit-id:n och spårens id:n. Tio källkanaler och sammanfattningen
gav noll träffar i läckagekontrollen. I JSON visas anropen i tabellens
ordning. `dependencyMillis` börjar med tokenanropet, följt av de tre
resursanropen. Varje anrop hade ett observerat försök med tidsgräns 300 ms.

Följ [körinstruktionerna](../../experiments/001-version-bound-direct-api-flow/README.md#fas-7--separata-spår-auditposter-och-beslut)
med Temurin 25.0.5.1+2 och Maven 3.10.3. `./mvnw -B -ntp clean verify`
gav 77 godkända tester utan överhoppade fall, inklusive 66 core-kombinationer.
Samtliga 97 Java-filer klarade `javac --release 25 -Xlint:all -Werror`.
Den paketerade CLI:n klarade förkontroller, validering och readiness.
`run-separation-extended` och separat `validate-separation-extended` gav
exit 0. Omvalidering med den aktuella körningen som egen källa gav
`inconclusive` och exit 2. Stopp tog bort privat material och en ny
omvalidering efter stopp gav också exit 2.

## Slutsats och gränser

I dessa anrop följde producenten lokal policy även när samma spår användes
igen. Varje anrop gav ett eget beslut och en egen auditpost. Detta gäller
syntetiska läsningar i testmiljön. Försöket säger inget om deduplicering av
skrivningar, distribuerad audit eller rättsliga krav. Kontrollsummor visar
överensstämmelse med den lokala källrapporten. De ger inget signerat
ursprungsbevis. Läckagekontrollen gäller de skannade kanalerna och
representationerna.

Alla fem extended-scenarier har nu verifierats i separata lokala körningar.
En samlad körning med båda releaserna återstår. Core-klassificeringen
är oförändrad.
