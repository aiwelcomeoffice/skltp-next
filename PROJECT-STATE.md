# SKLTP Next – operativ state

Uppdaterad: 2026-12-22. Experimentstatus: `experimental`.
Kort ingång till kanoniskt underlag; rapporterna bevarar detaljer och historik.

## Mål och kunskapsstatus

[Framtidsmålet](FUTURE-GOALS.md) är att simulera hela kedjan för alla
inventerade kontrakt i repot på en utvecklarmaskin. Projektet saknar
extern miljö och avtal för verkliga API:er. Varje simulerad person ska
kunna verifieras mot Skatteverkets testdata. [Utvecklingsplanen](DEVELOPMENT-PLAN.md)
skiljer mellan inventerade rader och verifierade versioner och profiler.
Full lokal täckning är ett mål. Den har ännu inte uppmätts.

**SKLTP Next-hypotes:** en REST/OpenAPI-konsument kan efter discovery
(`organisation + API -> endpoint`), etablerad tillit och OAuth M2M anropa
producenten direkt. Producenten fattar eget authorizationbeslut; gemensamma
förmågor prövas främst som control plane utan obligatorisk central dataplane.

**Specificerat:** Experiment 001:s krav och orakel finns i
[specifikationen](docs/experiments/001-version-bound-direct-api-flow.md).
De är projektets experimentkrav, inte Inera-krav. **Tolkning** av T2 och
**SKLTP Next-förslag** i [researchgrunden](docs/research/001-inera-reference-architecture.md)
och [syntesen](docs/architecture/001-research-synthesis-and-first-experiment-hypothesis.md)
behåller sina osäkerheter. REST/OpenAPI-first är projektets designval.
**Verifierad experimentell evidens** nedan gäller lokal syntetisk harness;
den styrker inte hela målarkitekturen. Experimentets teknik- och profilval är
inte **långlivade arkitekturbeslut**; sådana dokumenteras i accepterade ADR:er.

## Experiment 001 – verifierad evidens

| Fas | Status | Kondenserat resultat och kanonisk evidens |
|---|---|---|
| 1 | `verified` | 4 kombinationer: release, discovery, direkt HTTPS/OAuth/DPoP-flöde och separata provider-/consumer-kontraktskontroller. Payload endast hos producent; Nimbus-, OAS/Kappa- och runtimegater passerade. [Rapport](docs/experiments/001-version-bound-direct-api-flow-phase-1-report.md). |
| 2 | `verified` | 16 nya kombinationer: jämförbar bearer-kontroll, tokenfel, DPoP-nekande och lokal policy deny; ordnade, separata säkerhetskontroller. Kopierad bearer tillåts avsiktligt i kontrollfallet. [Rapport](docs/experiments/001-version-bound-direct-api-flow-phase-2-report.md). |
| 3 | `verified` | 35 nya kombinationer: releasefel, endpointbyte, discoveryfel, separata metadatafamiljer/cacher, integritet, IAM-relationer, staleness, revokering och offboarding. [Slutrapport](docs/experiments/001-version-bound-direct-api-flow-phase-3-report.md), [release-delrapport](docs/experiments/001-version-bound-direct-api-flow-phase-3-release-report.md), [Fas 3b1](docs/experiments/001-version-bound-direct-api-flow-phase-3b1-report.md). |
| 4 | `verified` | 9 nya kombinationer: kontraktsavvikelser och token-/producentfel. Ett observerat applikationsförsök per testad slow-/503-variant; sena svar ändrar inte finaliserat resultat; positivt flöde efter varje negativ variant. [Slutrapport](docs/experiments/001-version-bound-direct-api-flow-phase-4-report.md). |
| 5 | `verified` | 2 nya kombinationer, nio självständiga stimuli och 171 kanalobservationer: läckagekontroll samt fyra separata beslutskategorier, audit-/tracereferenser och oberoende evidensvalidering. [Rapport](docs/experiments/001-version-bound-direct-api-flow-phase-5-report.md). |
| 6 | `verified` | Två rena oberoende körningar på `647d5c0`: 66/66 pass och 53 gröna tester vardera, 171 OBS-kanalobservationer och 0 canaryträffar per körning. 239 jämförda filer utan stabila skillnader. **Core `styrkt`, closeout avslutad.** [Rapport](docs/experiments/001-version-bound-direct-api-flow-phase-6-report.md). |
| 7 | `verified` lokalt | [Samlad körning](docs/experiments/001-version-bound-direct-api-flow-phase-7-report.md) gav 35/35 godkända varianter över fem scenarier med omvalidering före stopp. 623 kanalobservationer utan träff. Separat kontroll i 1.0.0 underkände 415 som väntat. [Resultat](docs/experiments/evidence/001-phase-7/phase7-extended-20261214.json). |

Senaste rena core-verifiering var **Fas 6 core closeout 2026-09-10**, run-id
`phase6-core-a-20260910` och `phase6-core-b-20260910`. Båda manifesten anger
`clean` på `647d5c06448e0d50ae337c1ad7476aa665cecdfc`; nya nycklar och separata
checkouter/processer, full validering före stop och borttaget privat state.
Experiment 001:s slutklassificering är **`styrkt` inom core-scope** enligt
befintliga kriterier. Extended-scenarier krävs inte för core-exit.
[Maskinell jämförelse](docs/experiments/evidence/001-phase-6/comparison.json) och
[båda fulla evidenspaketen med körningsprotokoll](docs/experiments/evidence/001-phase-6/core-closeout-evidence.tar.gz)
är bevarade i repot. Paketens äldre `not-classified` avser respektive Fas 1–5-run;
Fas 6-rapporten och jämförelsen innehåller den samlade klassificeringen.
Den historiska körningens orakel, parametrar och evidens är oförändrade; arbetskopians experimentkod har därefter ändrats för Fas 7.

## Experiment 002 – isolerat AS-avbrott

[Försöksplan och lokal evidens](docs/experiments/002-as-outage.md),
2026-12-14. I en separat producent-JVM gav samma ännu giltiga token 200
och sedan 403 efter lokal policyändring medan AS-processen var stoppad.
Ett nytt tokenanrop gav transportfel. Efter omstart fungerade nyutgivning
och läsning igen. Gäller ett kort avbrott med oförändrad signerad metadata.

I [återkallelsetestet](docs/experiments/002-as-revocation.md) 2026-12-14
gav samma token 200 under AS-avbrottet och 401 med `signing-key-revoked`
vid 1 000 ms logisk tid efter aktivering av IAM-revision 2. Avslaget
föregick policyprövning och läsning. Resultatet gäller lokalt levererad
metadata. Experiment 001:s historik och core-klassificering kvarstår.

Vid [dubbelt avbrott](docs/experiments/002-as-iam-cache.md) 2026-12-14
var AS stoppad och IAM-källan lokalt otillgänglig. Producenten tillät
läsning vid 30 000 ms från signerad utgivning och nekade vid 30 001 ms.
Audit angav `metadata.iam/deny/stale`. DPoP-anropet fick HTTP 401 med
en Bearer-utmaning.

[Jämförelsen av tre DPoP-anrop](docs/experiments/002-as-error-comparison.md)
2026-12-14 visade tre avslag före policy och läsning. Klienten fick
`401 invalid_token` även när IAM-underlaget var för gammalt. Producenten
registrerade tre olika orsaker i beslutsloggen. Vid felaktig tokensignatur
saknades motsvarande post i `audit/records`. [Källor och kompatibilitet](docs/research/010-dpop-iam-errors.md)
beskriver begränsningar och alternativ. Felhantering och kontrakt är oförändrade.

## RIVTA och Experiment 003 – syntetiska vårddata

2026-12-19. [Inventeringen](docs/research/011-rivta-inventory.md)
grupperar 504 TPDB-rader i 82 domänetiketter. Antalet aktiva nationella
kontrakt är okänt. [Versionsjämförelsen](docs/research/012-rivta-versions.md)
motiverar vårdkontakter 3.0 och diagnoser 2.0 som första jämförelse för
NPÖ och 1177 journal. [Testdatastudien](docs/research/013-synthetic-care-data.md)
visar överlapp och datumavvikelser i öppna testnummer.
[Experiment 003](docs/experiments/003-synthetic-care.md) gav 6/6 godkända
tester i två körningar med lokala alias och två separata minnesdatabaser.
Tidsurval, komplett åtkomstprövning och extern konformitet återstår.
Importordningen är ett förslag och databasvalet lokalt för provet.

2026-12-22. [Verifierade testpersoner i Experiment 003](docs/experiments/003-verified-test-persons.md)
gav 17/17 godkända tester i två lokala körningar. Tre patientalias binds
till skilda testpersonnummer från Skatteverkets låsta resurs 1940 före
databasbygge. Inga socketförsök eller nummerträffar observerades i de
kontrollerade kanalerna. Andra personroller och årskullar återstår.

## Experiment 004 – kontraktsregister

2026-12-22. [Avstämningen](docs/experiments/004-contract-register.md)
matchade baslinjen. Samtliga 504 rader i 82 domänetiketter är spårbara,
68 rader har granskningsflaggor och två namn följs utanför uttaget.
Två lokala körningar gav 11/11 godkända registertester vardera. De fyra
profilkandidaterna för kontakter och diagnoser saknar ännu kontraktstester.
Den totala beteendetäckningen är okänd.

## Förvaltning 2026-12-12

Beroenden, byggverktyg och JDK har uppdaterats; en DPoP-gate har korrigerats
så att oväntade fel inte räknas som bevis för avslag. Se
[förvaltningsrapporten](docs/operations/001-maintenance-2026-12-12.md) för
versionsunderlag, verifiering och begränsningar. DPoP-scenariots 18 varianter
är därefter verifierade i lokal arbetskopia enligt [Fas 7-rapporten](docs/experiments/001-version-bound-direct-api-flow-phase-7-dpop-report.md). Historiska evidenspaket och core-klassificeringen är oförändrade.

Den efterföljande [varningsstädningen](docs/operations/001-maintenance-2026-12-12.md#varningsstädning-2026-12-12)
anpassade experimentet till de stödda API:erna i den pinnade Nimbus-versionen
och åtgärdade övriga Java- och byggvarningar. Strikt Java-kompilering och
Maven-verifiering passerade med 69 godkända tester och inga varningar.

## Aktuell extern research

**Specificerat:** RAR:s Zero Trust-vägledning från oktober 2026 har en
gatewayorienterad skyddsmodell för externa regionala API:er och NCSC uppmanade
2026-12-03 till snabbare, säker övergång till postkvantkryptografi. Se
[Inera/rivta-uppdateringen](docs/research/006-inera-rivta-update-2026.md) och
[PQC-researchen](docs/research/007-post-quantum-transition.md). **Tolkning:**
varken ett obligatoriskt nationellt centralt hopp eller PQC-skydd hos experimentet
är därmed visat. Lokal/central placering och tillämpning måste analyseras;
produktionsprofil och migreringsstrategi är fortsatt öppna.

## Begränsningar och öppna frågor

- En ny lokal probe visar att JDK-klienten med standardinställningar kan göra
  två GET-anrop vid abrupt anslutningsstängning. Fas 4:s tidigare en-försöks-
  evidens gäller de testade slow-/503-fallen, inte alla transportfel. Se
  [retry-researchen](docs/research/008-jdk-httpclient-retry-scope.md). Den nya
  experimentkonfigurationen testas separat och ändrar inte Fas 6-historiken.

- I [kontrollen med 1.0.0](docs/experiments/evidence/001-phase-7/media-100-control-20261213.json)
  underkänns fortfarande 415. [Release 1.0.1](docs/experiments/evidence/001-phase-7/media-101-20261213.json)
  gäller endast `E001-CON-003`. Core, AUTHN, DPoP och OBS ligger kvar på 1.0.0.
  Medieregeln för kroppslös GET är lokal enligt [analysen](docs/research/009-bodyless-read-media-types.md).
- Flera arbetskopiekörningar i Fas 7 gav tidsmässigt `inconclusive`
  för ett Fas 4-feltest; efter en avgränsad deadlineändring passerade fem
  riktade körningar och full svit med oförändrat orakel och tidsgräns. Se
  [arbetsunderlaget](docs/experiments/001-version-bound-direct-api-flow-phase-7-progress.md).
  Detta ändrar inte den bevarade Fas 6-körningens evidens.
- Run A:s omedelbara andra stopp gav exit 70 före processhämtning; efterföljande
  kontroll och båda stoppen i B passerade. Evidens och privat cleanup var redan
  klara. Se Fas 6-rapporten för exakt räckvidd; ingen CLI-fix infördes.
- I Experiment 001 delar AS och producent JVM. Experiment 002 skiljer på
  processerna. Båda använder loopback, samma värd och testdubblar. Kvar att
  pröva är bland annat isolering mellan värdar, distribuerad konsistens,
  extern IdP/katalog, produktions-PKI, skalbarhet och driftsäkerhet.
  Fas 4:s unavailable är 503;
  sena läsoperationer visar inte exactly-once för distribuerade skrivningar.
- Läckageevidens gäller materialiserade syntetiska canaries och skannade
  kanaler, inte alla kodningar. Oskiljbar timing eller bristande evidens kan
  ge `inconclusive`; timeouts får inte höjas för ett grönt resultat.
- Nationella identifierare, scopes/claims, metadataformat, federationsansvar,
  permanent trust-/token-/DPoP-/mTLS-profil, cache-/revokeringsregler, rättslig
  audit och produktionsstack är fortsatt öppna. Se
  [planens avsnitt 12](docs/experiments/001-version-bound-direct-api-flow-implementation-plan.md#12-sådant-som-uttryckligen-lämnas-öppet).

## Exakt nästa arbete

[CURRENT-WORK.md](CURRENT-WORK.md) gäller tidsurval för vårdkontakter
och diagnoser enligt
[steg 3a](DEVELOPMENT-PLAN.md#3-pröva-första-vårdflödet-från-början-till-slut).
Förslaget om separat felsvar för gammal IAM-metadata och den saknade auditposten
kvarstår som öppna frågor i [Experiment 002](docs/experiments/002-as-error-comparison.md)
och [felanalysen](docs/research/010-dpop-iam-errors.md).
