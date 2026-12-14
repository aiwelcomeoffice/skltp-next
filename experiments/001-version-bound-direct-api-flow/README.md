# Experiment 001 – verifierad core och Fas 7

Status: `experimental`. Fas 1–5 är implementerade och verifierade inom den lokala modellen.
[Fas 5-rapporten](../../docs/experiments/001-version-bound-direct-api-flow-phase-5-report.md)
redovisar OBS-körningen, oberoende evidensvalidering och begränsningar.
[Fas 4-rapporten](../../docs/experiments/001-version-bound-direct-api-flow-phase-4-report.md)
redovisar slutverifieringen på commit `f613ac2`, resultat och begränsningar.
Historiken finns i [Fas 1](../../docs/experiments/001-version-bound-direct-api-flow-phase-1-report.md),
[Fas 2](../../docs/experiments/001-version-bound-direct-api-flow-phase-2-report.md),
[Fas 3 release](../../docs/experiments/001-version-bound-direct-api-flow-phase-3-release-report.md),
[Fas 3b1](../../docs/experiments/001-version-bound-direct-api-flow-phase-3b1-report.md)
och [hela Fas 3](../../docs/experiments/001-version-bound-direct-api-flow-phase-3-report.md).

Den syntetiska lokala harnessen har 66 core-kombinationer och 35 extended-varianter. Core omfattar
4 i Fas 1, 16 i Fas 2, 35 i Fas 3, 9 i Fas 4 och 2 i Fas 5.
Experiment 001 är **`styrkt` inom core-scope** efter två rena oberoende körningar.
Se [Fas 6-rapporten](../../docs/experiments/001-version-bound-direct-api-flow-phase-6-report.md).
[Fas 7-rapporten](../../docs/experiments/001-version-bound-direct-api-flow-phase-7-report.md) visar 35/35 godkända
varianter i [en samlad körning](#kör-hela-fas-7).
Fas 7:s `E001-AUTHN-001` och `E001-DPOP-001` är verifierade i lokal
arbetskopia. För `E001-CON-003` innehåller kontrakt 1.0.1 både 406 och 415.
Kontrakt 1.0.0 saknar 415 och används som negativ kontroll.
[E001-OBS-003](../../docs/experiments/001-version-bound-direct-api-flow-phase-7-trace-report.md)
klarade alla fyra varianterna i 1.0.0.
[E001-OBS-004](../../docs/experiments/001-version-bound-direct-api-flow-phase-7-separation-report.md)
klarade båda varianterna med sex separata beslut och auditposter i 1.0.0.
Se även [medietypsrapporten](../../docs/experiments/001-version-bound-direct-api-flow-phase-7-media-report.md)
och [Fas 7-underlaget](../../docs/experiments/001-version-bound-direct-api-flow-phase-7-progress.md).

Fas 5 omfattar endast `E001-OBS-001/baseline` (fem självständiga stimuli)
och `E001-OBS-002/baseline` (fyra självständiga stimuli). De två tillåtna
AUTHN-/DPoP-byggarna används som proveniens inom OBS och är inte registrerade
som genomförda extended-scenarier. Exakta observationer jämförs mot
[Fas 5-katalogen](src/main/resources/experiment-001/scenarios/catalog-phase-5-1.0.0.json).

| Fas 4-scenario | Antal varianter | Omfattning |
|---|---:|---|
| `E001-CON-002` | 5 | Fel kontraktsversion, invalid request/response, odokumenterat fel och intern Problem Details-detalj |
| `E001-DEP-001` | 4 | Token/producent: slow respektive unavailable |

Exakta Fas 4-orakel finns i
[scenarioförteckningen](src/main/resources/experiment-001/scenarios/catalog-phase-4-1.0.0.json).

| Fas 3-scenario | Antal varianter | Omfattning |
|---|---:|---|
| `E001-REL-001` | 3 | Saknad/tvetydig release-referens och ändrad digest |
| `E001-DIS-002` | 1 | Samma lookupnyckel, två verkliga HTTPS-producentrevisioner |
| `E001-DIS-003` | 2 | Saknad och tvetydig endpoint |
| `E001-META-001` | 22 | Fem integritets-/authorityfel per familj, sex IAM-relationer, revokerad AS-nyckel |
| `E001-META-002` | 3 | Separat stale-gräns för service, medlemskap och IAM |
| `E001-LIFE-001` | 4 | Inaktiv B, två A-offboardingfall och avpublicering |

Exakta variant-id:n och förväntade slutpunkter finns i
[scenariooraklet](src/main/resources/experiment-001/scenarios/catalog-phase-3-1.0.0.json).
Alla kommandon nedan körs från denna katalog. Genererad state ligger under
`target/experiment-001/` och ignoreras av Git.

Den lokala Workshop-miljön (`.workshop/` och `.workshop.lock`) ignoreras också.
Den är ett valfritt lokalt JDK-hjälpmedel; reproduktionsvägen kräver bara
pinnad JDK och Maven Wrapper. I container måste hela repot inklusive `.git`
vara tillgängligt för evidensens källrevisionskontroll.

## Prerequisites

- Linux x86-64 med lokal lagring för checkout och genererad runtime-state.
  Nät-/värddelade filsystem (till exempel Workshop `v9fs` eller Windows-mount)
  kan överskrida experimentets 300 ms-HTTP-gräns genom metadata-/telemetri-I/O.
  Använd då en checkout på lokal Linux-lagring, inte en högre timeout.
- Eclipse Temurin JDK exakt `25.0.5.1+2-LTS`.
- Internetåtkomst första gången Maven Wrapper och beroenden hämtas.
- Lediga loopback-portar; ingen Docker, extern IdP eller databas behövs.

Ange den lokala JDK-katalogen utan att använda `latest`:

```bash
export EXP001_JAVA_HOME=/absolute/path/to/temurin-25.0.5.1+2
export JAVA_HOME="$EXP001_JAVA_HOME"
EXP001_JAVA_FLAGS=(-Djdk.httpclient.redirects.retrylimit=1
                   -Djdk.httpclient.disableRetryConnect=true
                   -Djdk.httpclient.enableAllMethodRetry=false)
```

Flaggorna begränsar den pinnade experiment-JVM:ns automatiska HTTP-återförsök.
De måste anges vid JVM-start: nätverksmiljön och scenarioköraren nekar start om
de saknas. De är ett lokalt experimentvillkor, inte en produktionspolicy. Se
[research om JDK-klienten](../../docs/research/008-jdk-httpclient-retry-scope.md).

Wrappern pinnar Maven `3.10.3`, Maven Wrapper `3.3.4` samt båda
distributionschecksummerna i `.mvn/wrapper/maven-wrapper.properties`.

## Build och tester

Det kanoniska bygg- och testkommandot är:

```bash
./mvnw -B -ntp clean verify
```

Det kör Enforcer, enhets-, tool-conformance-, kontrakts-, HTTPS-trust- och
integrationstester för core och Fas 7 och skapar `target/experiment-001-cli.jar`.
Fas 5-integrationstestet kör alla 66 core-kombinationer och validerar ett
komplett evidenspaket.

Verifiera därefter runtime, plattform, wrapperkonfiguration, källträd och
loopback:

```bash
"$EXP001_JAVA_HOME/bin/java" "${EXP001_JAVA_FLAGS[@]}" -jar target/experiment-001-cli.jar verify-prerequisites
```

## Experiment 002 – isolerat AS-avbrott

De fyra avbrottstesterna använder samma Maven-modul, JDK och syntetiska
1.0.0-profil. De ingår i `verify` och kan köras separat. Ange `JAVA_HOME`
enligt förkraven och kör från modulkatalogen.

```bash
./mvnw -B -ntp -Dtest=AsOutageTest test
```

Varje test startar och stoppar egna HTTPS-processer över loopback.
Konsumenten körs i testets JVM. Ingen förberedd CLI-miljö behövs.
AS stoppas medan producenten kör vidare. Ett nytt tokenanrop ska ge
transportfel. Med ett redan utfärdat token ska läsningen fortfarande
lyckas under avbrottet.

- [E002-AS-001](../../docs/experiments/002-as-outage.md) ändrar lokal policy
  och startar sedan om AS på samma port. Läsningarna ger 200, 200, 403 och
  200. Kör enbart detta med
  `./mvnw -B -ntp -Dtest=AsOutageTest#producerDecidesWhileIssuerIsStopped test`.
- [E002-AS-002](../../docs/experiments/002-as-revocation.md) aktiverar
  en ny signerad IAM-revision hos producenten medan AS förblir stoppad.
  Läsningarna ger 200, 200 och 401. Det sista avslaget måste bero på
  `signing-key-revoked`. Kör enbart detta med
  `./mvnw -B -ntp -Dtest=AsOutageTest#revokedKeyWhileIssuerIsStopped test`.
- [E002-AS-003](../../docs/experiments/002-as-iam-cache.md) gör även
  IAM-källan otillgänglig. Producenten ska tillåta läsning vid 30 000 ms
  från signerad `issuedAt` och neka med `metadata.iam/deny/stale` vid
  30 001 ms. Testet flyttar fram metadataklockan lokalt. Kör enbart detta med
  `./mvnw -B -ntp -Dtest=AsOutageTest#iamCacheWhileIssuerIsStopped test`.
- [E002-AS-004](../../docs/experiments/002-as-error-comparison.md) jämför
  DPoP-anrop med felaktig tokensignatur, för gammal IAM-metadata och
  återkallad signeringsnyckel. `status: pass` gäller själva mätningen.
  Läs `comparison` för utmaningar, interna orsaker och audittäckning.
  Kör enbart jämförelsen med följande kommando.

```bash
./mvnw -B -ntp -Dtest=AsOutageTest#compareDpopErrorsWhileIssuerIsStopped test
```

Vid godkänd kontroll skriver testet sökvägen till
`target/experiment-002/outage-<uuid>.json`. Granska Maven-resultatet för
den aktuella körningen. Tidigare godkända filer kan ligga kvar vid fel.
JUnit städar den tillfälliga katalogen med privata fixtures, register och
råa observationer. `clean` tar också bort de genererade rapporterna i `target/`.

## Förbered och validera fixtures

```bash
export RUN_ID=phase5-verification
"$EXP001_JAVA_HOME/bin/java" "${EXP001_JAVA_FLAGS[@]}" -jar target/experiment-001-cli.jar prepare-fixtures \
  --run-id "$RUN_ID" --release 1.0.0 --parameters 1.0.0
"$EXP001_JAVA_HOME/bin/java" "${EXP001_JAVA_FLAGS[@]}" -jar target/experiment-001-cli.jar validate \
  --run-id "$RUN_ID"
```

`prepare-fixtures` skapar nya syntetiska JOSE-nycklar och en lokal TLS-CA.
Privata nycklar, lösenord, assertions, proofs och tokens stannar i den
ignorerade `target/experiment-001/runtime/$RUN_ID/private/`.

## Start och readiness

Starta harnessen i bakgrunden och fånga den säkra konsolkanalen:

```bash
"$EXP001_JAVA_HOME/bin/java" "${EXP001_JAVA_FLAGS[@]}" -jar target/experiment-001-cli.jar start-environment \
  --run-id "$RUN_ID" \
  > "target/experiment-001/runtime/$RUN_ID/console.log" 2>&1 &
```

Readiness är icke-interaktiv. Upprepa vid behov medan processen startar och
kräv därefter ett grönt slutresultat:

```bash
for attempt in 1 2 3 4 5; do
  "$EXP001_JAVA_HOME/bin/java" "${EXP001_JAVA_FLAGS[@]}" -jar target/experiment-001-cli.jar check-readiness \
    --run-id "$RUN_ID" && break
done
"$EXP001_JAVA_HOME/bin/java" "${EXP001_JAVA_FLAGS[@]}" -jar target/experiment-001-cli.jar check-readiness \
  --run-id "$RUN_ID"
```

## Kör hela Fas 1–5

Varje scenario återställer metadata, familje-/aktörscache, logisk klocka,
replaystate och policy samt tidigare evidens för just den kombinationen.
Båda producentrevisionerna förblir separata lyssnare. Kör sekventiellt:

```bash
"$EXP001_JAVA_HOME/bin/java" "${EXP001_JAVA_FLAGS[@]}" -jar target/experiment-001-cli.jar run-suite \
  --run-id "$RUN_ID" --through-phase 5
```

Kommandot kör exakt 66 kombinationer och avslutas med exit 0 endast om alla
fick `pass`. En enskild variant kan köras med:

```bash
"$EXP001_JAVA_HOME/bin/java" "${EXP001_JAVA_FLAGS[@]}" -jar target/experiment-001-cli.jar run-scenario \
  --run-id "$RUN_ID" --scenario E001-DIS-002 --variant baseline
```

Den pinnade producenttimeouten är 300 ms. En belastad host kan därför ge ett
explicit `inconclusive` trots ett sent, korrekt svar. Ändra inte timeouten
eller oraklet. Bevara först den felande körningens tillgängliga evidens
separat och verifiera hostläget innan en ny körning. Samla även underlag för
`fail` och `inconclusive`; endast ett komplett, godkänt paket med samtliga
66 resultat `pass` stöder statusen Fas 1–5 verifierade.

## Samla och validera evidens

Samla och validera innan privat runtime-state tas bort:

```bash
"$EXP001_JAVA_HOME/bin/java" "${EXP001_JAVA_FLAGS[@]}" -jar target/experiment-001-cli.jar collect-evidence \
  --run-id "$RUN_ID"
"$EXP001_JAVA_HOME/bin/java" "${EXP001_JAVA_FLAGS[@]}" -jar target/experiment-001-cli.jar validate-evidence \
  --run-id "$RUN_ID"
```

Det schema-validerade och läckageskannade paketet skapas i
`target/experiment-001/evidence/$RUN_ID/`. Manifestet omfattar de 66 implementerade kombinationerna,
alla resultat, checkpoint-evidens, extern felklassificering, direktflödesledger
och en tom säker harness-felkanal. `validate-evidence` verifierar manifest,
filchecksummer, läckageskanning och payload-call ledger. Fas 3 har separata
schema-validerade metadata-, discovery-, transition- och audithändelser samt
ett oberoende observationsorakel över de exporterade filerna. Det kontrollerar
också anropsordning, terminal checkpoint, cachegränser och saknad evidens.
`classification.json` skiljer `phaseFiveResult: verified` från
`experiment001: not-classified`.

Fas 4 har också schema-validerade observationer i `phase-4/observations.jsonl`
och ett oberoende orakel i `validation/phase-4.json`. Det jämför kontraktsresultat,
terminal checkpoint, klientförsök, mottagare, dependencyklass och sena avslut.
Varje HTTP-beroende har 300 ms timeout, högst ett försök och 350 ms budget.
Slow-testdubbeln fördröjer svaret 600 ms; unavailable ger en syntetisk 503.
Efter timeout är resultatfilen finaliserad innan `__drain` inväntar servern.
Checksumman måste förbli oförändrad, och reset dränerar handlers före nästa scenario.
Ett enda sidoeffektsfritt producentanrop kan ha utförts före timeouten.
Den inbyggda klassificeringen gäller Fas 4 i den lokala modellen; dess
`not-classified` ersätter inte Fas 6:s separata tvåkörningsbedömning. `run-suite --through-phase 3` finns kvar för enbart de 55 tidigare kombinationerna.

Fas 5 återställer samma fixtures mellan varje stimulus och isolerar dess
kanaler från tidigare scenarioresultat. `phase-5/<OBS-id>/<index>/capture.json`
anger källscenario/-variant, unik stimulusreferens och 19 stängda kanaler med
digest, träffantal och säkra canary-/fältklasser. Även avsiktligt tomma kanaler
är explicit öppnade/fångade och stängda; okända kanaler stoppar finalisering.
De fem OBS-001-stimulusen ger 95 kontroller, och OBS-002 ytterligare 76.
Faktiska externa felbytes samt separata konsolfångster för runner/server ingår.

`telemetry/observations.jsonl` och `audit/observations.jsonl` har skilda writers
och scheman. Audit använder ett eget id och en beslutreferens; telemetry
refererar separat till detta id och en exporterad OTel-span. Profilversion och
producentens faktiska policyversion kontrolleras, även `phase-2-local-deny-1.0.0`.
`validation/phase-5.json` beräknas om från exporterade bytes vid validering;
resultatfilens `pass` räcker inte. Tidigare Fas 3/4-orakel körs också om.

Sex unika syntetiska representanter skapas för varje stimulus. Faktiskt
materialiserade tokens, assertions, proofs, känsliga claims, payloadbytes och
privatnyckelrepresentationer registreras dessutom. Tidigt nekande kan innebära
att vissa klasser bara har sin representant. Scanner-conformance materialiserar
case-, URL-, base64- och base64url-former; slutsatsen gäller dessa former.
Canaryträffar ger `fail`: råbytes hålls i privat karantän och endast säkra
träffuppgifter/digests exporteras. Saknad täckning eller ogiltig evidens ger
`inconclusive`. Full omskanning kräver de privata per-stimulusregistren före stop.

`run-suite --through-phase 4` finns kvar för exakt Fas 1–4:s 64 kombinationer.
Fas 6 återanvänder `--through-phase 5` för exakt core-mängd och jämför två rena
körningar med verktygen nedan. `--class core` är inte implementerat; ingen
experimentkod ändrades för closeout. Enskilda pakets `not-classified` bevaras,
och den samlade core-klassificeringen ligger utanför deras manifest.

Metadataålder (`ageMillis`) räknas från signerad `issuedAt`; cacheålder
(`cacheAgeMillis`) från `fetchedAt`. Återhämtning av samma gamla revision
förlänger inte dess max-staleness. TTL/max-staleness är 30/60 s för service
respektive 15/30 s för membership och IAM. Den injicerade metadataklockan mäter
endpointbyte, offboarding och revokering vid den lokala gränsen 1 s. OAuth/DPoP
använder bibliotekens verkliga klocka, och gamla tokens kontrolleras separat
för fortsatt teknisk giltighet.

Läckagekontrollen behöver privata canaryvärden under valideringen; gör därför
full `validate-evidence` före stop. Paketets checksummor och exporterade
observationer kan granskas efter stop, men en ny full canaryskanning kan då
inte reproduceras utan en ny körning. Fångad serverkonsol ingår i paketet.

## Säker stop och cleanup

Stop är idempotent, verifierar att PID hör till experimentets CLI och tar bort
privat runtime-state men bevarar resultat och evidens:

```bash
"$EXP001_JAVA_HOME/bin/java" "${EXP001_JAVA_FLAGS[@]}" -jar target/experiment-001-cli.jar stop-environment \
  --run-id "$RUN_ID"
```

När evidensen inte längre ska bevaras tar följande idempotenta Maven-kommando
bort hela modulens genererade `target/`:

```bash
./mvnw -B -ntp clean
```

## Reproducera core closeout

Dessa kommandon körs **från reporoten**. Python 3.10+ krävs för de fristående
closeout-verktygen; inga Python-beroenden behöver installeras. Varje körning
kräver en ny, ren checkout utan `target/` och en ny extern outputkatalog.
Verktyget bygger och kör hela CLI-livscykeln, bevarar även negativa utfall och
validerar före stop. Privat state kopieras aldrig. Serverprocessens avslut
hämtas mellan de två stop-kontrollerna.

Reproducera den rapporterade källrevisionen med samma pinnade JDK:

```bash
export JAVA_HOME="$EXP001_JAVA_HOME"
export EXP001_CLOSEOUT_ROOT="$(mktemp -d /tmp/e001-core-closeout.XXXXXX)"
git clone --no-hardlinks "$PWD" "$EXP001_CLOSEOUT_ROOT/run-a"
git -C "$EXP001_CLOSEOUT_ROOT/run-a" checkout --detach 647d5c06448e0d50ae337c1ad7476aa665cecdfc
python3 experiments/001-version-bound-direct-api-flow/tools/core-closeout-run.py \
  "$EXP001_CLOSEOUT_ROOT/run-a" "$EXP001_CLOSEOUT_ROOT/evidence-a" core-a

git clone --no-hardlinks "$PWD" "$EXP001_CLOSEOUT_ROOT/run-b"
git -C "$EXP001_CLOSEOUT_ROOT/run-b" checkout --detach 647d5c06448e0d50ae337c1ad7476aa665cecdfc
python3 experiments/001-version-bound-direct-api-flow/tools/core-closeout-run.py \
  "$EXP001_CLOSEOUT_ROOT/run-b" "$EXP001_CLOSEOUT_ROOT/evidence-b" core-b

python3 experiments/001-version-bound-direct-api-flow/tools/core-closeout-compare.py \
  "$EXP001_CLOSEOUT_ROOT/evidence-a" "$EXP001_CLOSEOUT_ROOT/evidence-b" \
  "$EXP001_CLOSEOUT_ROOT/comparison"
python3 experiments/001-version-bound-direct-api-flow/tools/test-core-closeout.py \
  "$EXP001_CLOSEOUT_ROOT/evidence-a" "$EXP001_CLOSEOUT_ROOT/evidence-b"
```

Jämförelsen hämtar den obligatoriska variantmängden med `git show` från paketets
källrevision; denna commit måste därför finnas i det repo där kommandot körs.
Den verifierar paketens bytes igen och jämför stabila observationer. Exit 0
betyder `styrkt` enligt det positiva core-villkoret; avvikelse ger `inkonklusiv`
med exit 2, eller non-zero utan klassificering om nödvändiga filer inte går att
läsa. `falsifierad` kräver separat granskning av giltig, upprepad falsifiering
mot originalkriterierna. Körningsskriptets process-exit ersätter inte granskning
av `run-record.json`, svitresultat och den samlade jämförelsen.

För offline-granskning av de bevarade körningarna, också från reporoten:

```bash
(cd docs/experiments/evidence/001-phase-6 && sha256sum -c SHA256SUMS)
export EXP001_REVIEW_ROOT="$(mktemp -d /tmp/e001-core-review.XXXXXX)"
tar -xzf docs/experiments/evidence/001-phase-6/core-closeout-evidence.tar.gz \
  -C "$EXP001_REVIEW_ROOT"
(cd "$EXP001_REVIEW_ROOT/core-closeout" && sha256sum -c SHA256SUMS)
python3 experiments/001-version-bound-direct-api-flow/tools/core-closeout-compare.py \
  "$EXP001_REVIEW_ROOT/core-closeout/run-a" "$EXP001_REVIEW_ROOT/core-closeout/run-b" \
  "$EXP001_REVIEW_ROOT/recomputed"
```

Arkivet innehåller bygg-/CLI-loggar och Surefire-rapporter samt paketens alla
manifestposter. Den privata canaryskanningen kan inte upprepas offline efter
cleanup; dess fulla validering före stop är registrerad per körning. Ett nytt
end-to-end-bevis kräver därför nya rena körningar enligt ovan.

## Kör hela Fas 7

Bygg med [Maven Wrapper](#build-och-tester) och ange JDK och
`EXP001_JAVA_FLAGS` enligt [förkraven](#prerequisites). Kör i modulkatalogen.
Välj ett nytt svit-id på högst 53 tecken så att även `-separation` ryms.

```bash
export SUITE_ID="phase7-extended-$(date +%s)"
"$EXP001_JAVA_HOME/bin/java" "${EXP001_JAVA_FLAGS[@]}" -jar target/experiment-001-cli.jar run-suite \
  --class extended --run-id "$SUITE_ID"
```

Kommandot förbereder och validerar egna fixtures, startar en ny serverprocess,
kontrollerar readiness och kör respektive scenario med separat omvalidering
före stopp. Det behövs ingen förstartad miljö. Parametrarna är 1.0.0.
Suffixen i tabellen läggs till svit-id:t.

| Suffix | Scenario | Release | Förväntat utfall |
|---|---|---|---|
| `-authn` | E001-AUTHN-001 | 1.0.0 | 9 pass |
| `-dpop` | E001-DPOP-001 | 1.0.0 | 18 pass |
| `-media` | E001-CON-003 | 1.0.1 | 2 pass |
| `-trace` | E001-OBS-003 | 1.0.0 | 4 pass |
| `-separation` | E001-OBS-004 | 1.0.0 | 2 pass med föregående avslutade körning som källa |
| `-control` | Separat E001-CON-003 | 1.0.0 | 415 odokumenterad, 406 godkänd, båda återhämtningar godkända |

Läs `target/experiment-001/extended-evidence/$SUITE_ID/report.json`.
Rapporten uppdateras efter varje stopp. Underlagen ligger i respektive
scenarios evidenskatalog enligt nedan. Den sista mediekontrollens två
`fail`-rader för 415 avser körning och omvalidering av samma förväntade fel.
Svitens exit 0 kräver alla 35 pass och `negativeControl.status` lika med
`expected-failure`. Exit 1 anger fel, 2 otillräckligt underlag, 64 felaktiga
argument och 70 körfel, exempelvis ett återanvänt id. Ett delstegs `-1` betyder
att kommandot saknar avslutskod.

Vid SIGTERM till köraren kan ett påbörjat scenario slutföras och omvalideras
före stopp. Senaste delrapporten bevaras. Kontrollera `privateRemoved`
och om någon påbörjad miljö saknar slutrapport. Efter ett hårt avbrott
kan du behöva [stoppa miljön](#säker-stop-och-cleanup) med dess eget
`RUN_ID` inklusive suffix. Använd nytt svit-id vid omkörning. Kör aldrig
`clean` medan sviten pågår eller innan önskad evidens har sparats.

## Fas 7: klientassertionsvarianter

Status: `experimental`, verifierad i lokal arbetskopia. Kommandona nedan kör endast de nio
redan specificerade `E001-AUTHN-001`-varianterna och lämnar core-svitens
resultat och evidenskatalog oförändrade. Förbered, validera och starta först
en miljö med samma steg som ovan, inklusive fångad serverkonsol `console.log`.
Använd ett nytt `RUN_ID`; en befintlig AUTHN-evidenskatalog skrivs inte över.

```bash
"$EXP001_JAVA_HOME/bin/java" "${EXP001_JAVA_FLAGS[@]}" -jar target/experiment-001-cli.jar run-authn-extended \
  --run-id "$RUN_ID"
"$EXP001_JAVA_HOME/bin/java" "${EXP001_JAVA_FLAGS[@]}" -jar target/experiment-001-cli.jar validate-authn-extended \
  --run-id "$RUN_ID"
```

Varje variant fångar deklarerade händelsekanaler, konsoler, negativt HTTP-svar
och en säker observationssammanfattning. Källbytes och canaryregister fryses
under privat runtime-state och skannas före export till
`target/experiment-001/authn-evidence/$RUN_ID/`. Skanningsträffar behålls
privat och ger `fail`; saknad kanal, ogiltigt manifest eller fel checksumma ger
`inconclusive`. Valideraren läser exporterade bytes på nytt, skannar mot de
privata frysta registren och kör det oberoende oraklet. Full validering måste
ske **före** `stop-environment`, eftersom stop tar bort privat runtime-state.
En partiell eller avbruten körning kan inte återanvända samma evidenskatalog;
bevara dess underlag för granskning och använd ett nytt `RUN_ID` för ny körning.

För denna lokala JDK 25-harness krävs även de tre `EXP001_JAVA_FLAGS` som anges
ovan för varje process som startar nätverksmiljön eller kör scenarier. Vid en
abrupt stängning kan JDK-klienten annars göra ett dolt återförsök trots ett
enda applikationsanrop. De pinnade flaggorna påverkar hela JVM-processen och
begränsar även redirects; de är inte en produktionsrekommendation. Ett
serverräknat GET-/POST-test kontrollerar den specifika felvägen. Äldre Fas 6-
rapportering gäller dess dåvarande, specificerade slow-/503-scenarier.

## Fas 7: DPoP-varianter

Använd ett nytt `RUN_ID` och förbered, validera och starta miljön enligt stegen
ovan, inklusive `console.log`. Kör och omvalidera före stopp:

```bash
"$EXP001_JAVA_HOME/bin/java" "${EXP001_JAVA_FLAGS[@]}" -jar target/experiment-001-cli.jar run-dpop-extended \
  --run-id "$RUN_ID"
"$EXP001_JAVA_HOME/bin/java" "${EXP001_JAVA_FLAGS[@]}" -jar target/experiment-001-cli.jar validate-dpop-extended \
  --run-id "$RUN_ID"
```

De 18 separata fallen sparas under `target/experiment-001/dpop-evidence/$RUN_ID/`.
Varje fall skannar 22 deklarerade kanaler före export. Omvalideringen granskar
resultat, checksummor, beslut och privat fixtur. För replay kopplar den båda
anropen till samma privata proof och kräver ordningen godkänt första anrop,
avslagen upprepning och godkänd återhämtning.

Om körningen av en variant kastar ett undantag rapporterar CLI:t
`inconclusive` och fortsätter efter en lyckad återställning av miljön.
Omvalideringen visar varianter utan komplett export som `inconclusive`.
Delresultaten sparas för granskning. Använd ett nytt `RUN_ID` för en ny
fullständig körning. `token-missing` följer det befintliga
bearer-kontrollfallet: ett obundet bearer-token får utfärdas, men inget
DPoP-bundet token. Det svaret innehåller token och hålls privat; exporterad
HTTP-kanal innehåller endast en fast markör. Stop tar bort privata nycklar,
fixtures och canaryregister, så full omskanning kräver en ny körning.

## Fas 7 – medietyper

Använd release **1.0.1** för `E001-CON-003`. Den är avgränsad till detta
scenario. Core, AUTHN, DPoP och OBS fortsätter med 1.0.0. Parametrarna är
1.0.0 i båda fallen. Bygg enligt ovan och ange ett nytt körnings-id.

```bash
export RUN_ID="phase7-media-101-$(date +%s)"
"$EXP001_JAVA_HOME/bin/java" "${EXP001_JAVA_FLAGS[@]}" -jar target/experiment-001-cli.jar prepare-fixtures \
  --run-id "$RUN_ID" --release 1.0.1 --parameters 1.0.0
"$EXP001_JAVA_HOME/bin/java" "${EXP001_JAVA_FLAGS[@]}" -jar target/experiment-001-cli.jar validate \
  --run-id "$RUN_ID"
```

Följ [start och readiness](#start-och-readiness) med samma `RUN_ID` och
fånga serverkonsolen i `console.log`. Kör båda kontrollerna före stopp.

```bash
"$EXP001_JAVA_HOME/bin/java" "${EXP001_JAVA_FLAGS[@]}" -jar target/experiment-001-cli.jar run-media-extended \
  --run-id "$RUN_ID"
"$EXP001_JAVA_HOME/bin/java" "${EXP001_JAVA_FLAGS[@]}" -jar target/experiment-001-cli.jar validate-media-extended \
  --run-id "$RUN_ID"
"$EXP001_JAVA_HOME/bin/java" "${EXP001_JAVA_FLAGS[@]}" -jar target/experiment-001-cli.jar stop-environment \
  --run-id "$RUN_ID"
```

Båda mediekommandona rapporterar scenariots utfall. Exit 0 betyder `pass`,
1 betyder `fail` och 2 betyder `inconclusive`. För 1.0.1 väntas **exit 0**
för både körning och omvalidering. Upprepa med ett nytt `RUN_ID` och
`--release 1.0.0` för den negativa kontrollen. Då väntas **exit 1** eftersom
415 saknas. Kontrollera båda varianterna och
återhämtningarna i `target/experiment-001/media-evidence/$RUN_ID.json`.
Omvalideringen upprepar skanningen och beräknar rapporten från de lokala
observationerna. Stopp tar bort den privata HTTP-observationen och
canaryregistret. Endast sammanfattningen exporteras.

## Fas 7 – extern spårningskontext

Kör `E001-OBS-003` i en egen miljö med release och parametrar **1.0.0**.
Följ [bygginstruktionerna](#build-och-tester) och använd samma JVM-flaggor.

```bash
export RUN_ID="phase7-trace-$(date +%s)"
"$EXP001_JAVA_HOME/bin/java" "${EXP001_JAVA_FLAGS[@]}" -jar target/experiment-001-cli.jar prepare-fixtures \
  --run-id "$RUN_ID" --release 1.0.0 --parameters 1.0.0
"$EXP001_JAVA_HOME/bin/java" "${EXP001_JAVA_FLAGS[@]}" -jar target/experiment-001-cli.jar validate \
  --run-id "$RUN_ID"
```

Följ [start och readiness](#start-och-readiness) med samma `RUN_ID` och
serverkonsolen i `console.log`. Kör sedan alla fyra varianterna och
omvalidera före stopp.

```bash
"$EXP001_JAVA_HOME/bin/java" "${EXP001_JAVA_FLAGS[@]}" -jar target/experiment-001-cli.jar run-trace-extended \
  --run-id "$RUN_ID"
"$EXP001_JAVA_HOME/bin/java" "${EXP001_JAVA_FLAGS[@]}" -jar target/experiment-001-cli.jar validate-trace-extended \
  --run-id "$RUN_ID"
"$EXP001_JAVA_HOME/bin/java" "${EXP001_JAVA_FLAGS[@]}" -jar target/experiment-001-cli.jar stop-environment \
  --run-id "$RUN_ID"
```

Båda spårningskommandona använder exit 0 för `pass`, 1 för `fail` och
2 för `inconclusive`. Förväntat utfall är tre nya lokala spår och en
bevarad föräldrarelation med borttagen extern `tracestate`. Varje variant
följs av en vanlig läsning. Resultatet finns i
`target/experiment-001/trace-evidence/$RUN_ID.json`. Omvalideringen kräver
privata observationer och canaryregister som tas bort vid stopp.

## Fas 7 – separata spår, auditposter och beslut

`E001-OBS-004` behöver ett verkligt trace-id från en avslutad syntetisk
körning. Bygg först och kör [OBS-003](#fas-7--extern-spårningskontext)
inklusive omvalidering och stopp. Behåll dess `RUN_ID`, rapport och
händelsefiler under `target/experiment-001/`. Ett nytt `clean` tar bort
dessa. Skapa därefter en separat miljö med samma release och parametrar.

```bash
export SOURCE_RUN_ID="$RUN_ID"
export RUN_ID="phase7-separation-$(date +%s)"
"$EXP001_JAVA_HOME/bin/java" "${EXP001_JAVA_FLAGS[@]}" -jar target/experiment-001-cli.jar prepare-fixtures \
  --run-id "$RUN_ID" --release 1.0.0 --parameters 1.0.0
"$EXP001_JAVA_HOME/bin/java" "${EXP001_JAVA_FLAGS[@]}" -jar target/experiment-001-cli.jar validate \
  --run-id "$RUN_ID"
```

Följ [start och readiness](#start-och-readiness) för det nya `RUN_ID`.
Kontrollera sedan båda varianterna med samma `SOURCE_RUN_ID` i båda kommandona.

```bash
"$EXP001_JAVA_HOME/bin/java" "${EXP001_JAVA_FLAGS[@]}" -jar target/experiment-001-cli.jar run-separation-extended \
  --run-id "$RUN_ID" --source-run-id "$SOURCE_RUN_ID"
"$EXP001_JAVA_HOME/bin/java" "${EXP001_JAVA_FLAGS[@]}" -jar target/experiment-001-cli.jar validate-separation-extended \
  --run-id "$RUN_ID" --source-run-id "$SOURCE_RUN_ID"
"$EXP001_JAVA_HOME/bin/java" "${EXP001_JAVA_FLAGS[@]}" -jar target/experiment-001-cli.jar stop-environment \
  --run-id "$RUN_ID"
```

Varje variant ska ge HTTP 200, 200 och därefter 403 när producentens lokala
policy ändras. Kontrollera sex separata auditposter och sex nya beslut i
`target/experiment-001/separation-evidence/$RUN_ID.json`. Exit 0 betyder
`pass`, 1 betyder `fail` och 2 betyder `inconclusive`. Omvalideringen
kräver den nya körningens privata observationer fram till stopp. Vid saknad
eller ändrad källdata behöver du en ny verifierbar OBS-003-körning.
