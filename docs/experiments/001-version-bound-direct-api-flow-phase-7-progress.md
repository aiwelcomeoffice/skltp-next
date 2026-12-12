# Experiment 001 – Fas 7, pågående arbetsunderlag

Status: `experimental`; AUTHN- och DPoP-slicerna verifierade i lokal arbetskopia. Uppdaterad: 2026-12-12.

Vid arbetskopiekörningen `./mvnw -B -ntp clean verify` den 4 december fick den
befintliga kontrollen `PhaseFourFaultTest` ett `inconclusive` för
`E001-DEP-001/token-slow`. [Sex säkra observationsrader](evidence/001-phase-7/token-slow-inconclusive-20261204.json)
visar klienttimeout mätt till 299 ms mot oraklets minsta 300 ms, ett försök,
sen serveravslutning efter 604 ms och oförändrad checksumma efter drain.
Oraklet klassar därför tidpunkten som oskiljbar; det är inte ett bevis för en
förändrad timeout eller ett godkänt resultat. Ingen tidsgräns har justerats.
En efterföljande riktad körning av samma test passerade; detta raderar inte
den första observationen. Full verifiering måste redovisas separat.

En ny full arbetskopiekörning efter den riktade kontrollen och ytterligare
ändringar passerade med 59 tester. Därefter kompletterades fångstkomponenten
med en fryst privat kopia av canaryregistret; dess riktade tester passerade.
Ingen körning i detta underlag är en ny Fas 6-closeout.

## Första separat validerade AUTHN-körning

Körning `phase7-authn-worktree-20261204` använde pinnad Temurin 25.0.4+7 och
syntetiska lokala fixtures. Samtliga nio varianter rapporterade `pass`; en
separat `validate-authn-extended` före stop rapporterade samma resultat.
Valideringen skannade 22 kanaler per variant mot frysta privata canaryregister;
de 198 kanalernas manifest anger noll träffar. Därefter verifierades alla
exporterade filers SHA-256 och privat runtime-state togs bort.

[Arbetskopians källa, säkra exporter och kommandologg](evidence/001-phase-7/authn-worktree-20261204.tar.gz)
har SHA-256 `f146577c6de812bb4f0cd61c0616409293ad8a46d1ebd2638dcd902c2f8ec689`.
Arkivet innehåller en filförteckning med checksummor, Git HEAD och dirty status;
source-snapshoten behövs eftersom körningen inte använde en ren commit.
Privata canaryvärden finns inte i arkivet. En ny full läckageskanning av dessa
bytes kan därför inte göras efter cleanup; den är registrerad före stop.

Detta är preliminär arbetskopieevidens, inte en slutklassificering: oraklet har
sedan körningen skärpts för motstridiga och felkategoriserade beslut, och de
nya kontrollerna har hittills bara körts i riktade tester. Även fixturernas
fullständiga isolering och gränsfallet för replay över HTTPS behöver granskas
innan slicen kan avslutas. Core-closeout ändras inte.

## Andra arbetskopiekörningen med skärpta orakel

Körning `phase7-authn-worktree-v2-20261204` använde de uppdaterade oraklen,
inklusive kontroll av de faktiskt materialiserade assertionernas headers,
claims, tid och signatur mot den publika nyckeln i signerad IAM-metadata.
Samtliga nio varianter rapporterade `pass`; omvalidering före stop gav nio
`pass`. Varje variant fångade och skannade 22 kanaler, totalt 198, med noll
registrerade träffar. Ett avsiktligt ändrat beslutsunderlag och en odeklarerad
katalog gav båda `inconclusive`; originalfilerna återställdes och omvalidering
passerade igen innan privat state togs bort.

[Arbetskopians källa, exporter och kommandologg](evidence/001-phase-7/authn-worktree-v2-20261204.tar.gz)
har SHA-256 `b7f62d504133bf891c383480d7c2640995e9366e8d0436817cad837e53a7343b`.
Arkivets 353 filer har individuella checksummor; det innehåller Git HEAD och
dirty status men inga privata canaryregister. Offline verifiering av exporternas
checksummor passerade för alla 198 kanaler. Full omskanning mot privata
canaries kräver en ny körning eftersom privat state har raderats.

Evidensen gäller den lokala syntetiska arbetskopian och är inte automatiskt ett
produktionsbeslut eller en ny core-closeout. Full svit på exakt källstate gav 60 tester med ett `inconclusive` i det
återkommande Fas 4-fallet; HTTPS-gränsfallet för replay och åtskillnad av oväntade fel från
klientautentiseringsfel behöver fortfarande bedömas före sliceavslut.

En andra full arbetskopiekörning, nu i `Phase5ScenarioIntegrationTest`, fick
också `inconclusive` för `token-slow`: den uppmätta klienttiden var åter 299 ms,
med ett försök och sen serveravslutning efter 605 ms. De [sex säkra
observationsraderna](evidence/001-phase-7/token-slow-inconclusive-second-20261204.json)
är bevarade. Två observationer gör detta till en återkommande mät-/testfråga,
inte något som kan avfärdas som en enstaka grön eller röd körning. Den aktuella
implementationen lagrar heltalsmillisekunder genom trunkering; det exakta
nanosekundvärdet för dessa körningar finns inte bevarat. Oraklet och timeouten
har inte ändrats. Orsak och en korrekt, reproducerbar åtgärd återstår.

En separat, icke-normativ [loopbackprobe](evidence/001-phase-7/SklTimeoutProbe.java)
kördes med samma Temurin-version, Java `HttpClient`, 300 ms request-timeout
och en 600 ms fördröjd HTTP-server. Av tio försök rapporterade ett
[299 ms och 959 087 ns](evidence/001-phase-7/timeout-probe-20261204.txt),
alltså faktiskt mindre än 300 ms; de övriga mätte minst 300 ms. Proben använder
HTTP, inte experimentets TLS/telemetri, och visar endast att en tidig
`HttpTimeoutException` kan reproduceras i denna miljö. Den bevisar inte exakt
orsak till de tidigare två fallen. Att avrunda uppåt eller ändra timeouten
skulle dölja den uppmätta avvikelsen och har inte gjorts. Den fortsatta frågan
är hur testets krav och klientens observerbara timeout ska förenas utan att
försvaga oraklet eller ändra det avslutade core-beviset.

Ett efterföljande riktat HTTPS-test använde en injicerad klocka för AS:s lokala
assertionstid och replayregister; Nimbus verifierade fortfarande mot sin
verkliga klocka. Samma giltiga assertion gav token en gång, nekades som replay
vid `exp + 1 s` och exakt `exp + 2 s`, och nekades som tidsfel vid
`exp + 2 s + 1 ns`. Nekandena innehöll inget access token och ett nytt giltigt
anrop fungerade efter återställning av testklockan. Detta är syntetisk lokal
klockstyrning, inte ett mätresultat från en distribuerad klocksynkronisering.
Testet passerade separat efter v2-körningen; den körningens arkiverade källa
innehåller därför inte detta senare test eller klockinjektionen.

Efter v2-körningen ändrades testdubbelns felhantering så att ett ogiltigt
DPoP-bevis registreras som `sender_constraint`, medan ett oväntat internt fel
ger en separat `internal_error` och ett generiskt HTTP 500-svar. Ett lokalt
HTTPS-test kontrollerade båda fallen, att inget token returneras och att ingen
felaktig `client_authentication`-deny skrivs. Dessa förändringar och testet
finns inte i v2-arkivet; en ny körning behövs för slutlig evidens på aktuell
källkod. En ogiltig tokenbegäran får nu experimentellt ett generiskt HTTP
400-svar. Detta är testdubbelns lokala beteende, inte en beslutad nationell
OAuth-profil.

Ytterligare en full arbetskopiekörning fick `inconclusive` för
`E001-DEP-001/producer-slow`: även här mättes timeouten till 299 ms mot
300 ms-gränsen. [Nio observationsrader](evidence/001-phase-7/producer-slow-inconclusive-20261204.json)
visar ett lyckat tokenanrop, ett producentförsök, ett syntetiskt läsanrop och
sen serveravslutning efter 605 ms. Problemet påverkar därmed både token- och
producentvarianten. Alla observationer lämnas intakta; timeout och orakel har
inte ändrats.

## Tredje arbetskopiekörningen efter klock- och felhanteringsändringar

Körning `phase7-authn-worktree-v3-20261204` använde de uppdaterade lokala
klock- och felkontrollerna. Samtliga nio varianter rapporterade `pass`; en
separat omvalidering före stop gav nio `pass`. Den fångade och skannade 22
kanaler per variant, totalt 198, med noll registrerade träffar. Ett ändrat
beslutsunderlag och en odeklarerad katalog gav var för sig `inconclusive`;
efter återställning passerade omvalideringen innan privat state togs bort.

[Arbetskopians källa, exporter och kommandologg](evidence/001-phase-7/authn-worktree-v3-20261204.tar.gz)
har SHA-256 `2b8436d9d07b9aefc103b20f5d81dc48078a503dcc2abfc21349a60b420d6687`.
Arkivets 355 filer har individuella checksummor; det innehåller Git HEAD och
dirty status men inga privata canaryregister. Offline verifiering av exporternas
checksummor passerade för alla 198 kanaler. Full omskanning mot privata
canaries kräver en ny körning eftersom privat state har raderats.

Det riktade HTTPS-testet för replaygräns och testet för separat felhantering
passerade. Den senaste fulla sviten på motsvarande produktionskod körde 62
tester men gav ett `inconclusive` i det befintliga `producer-slow`-fallet med
299 ms mätt timeout. Det är därför inte en grön full verifiering och slicen
är inte avslutad. Se de separata observationerna och timingproben ovan.

En andra fristående [deadlineprobe](evidence/001-phase-7/SklDeadlineProbe.java)
provade `sendAsync` med en explicit monoton 300 ms-deadline och avbröt den
lokala future vid timeout. [Tio försök](evidence/001-phase-7/deadline-probe-20261204.txt)
låg mellan 300 och 304 ms. Proben använde syntetisk HTTP och visar inte i sig
kompatibilitet med experimentets TLS, observability eller sena svar. Den utgör
en hypotes för fortsatt felsökning, inte ett arkitekturbeslut och ingen ändring
av 300 ms-gränsen eller den avslutade core-evidensen.

## Avgränsad deadlineändring i experimentharnessen

För Fas 4:s observerade anrop har harnessen nu en explicit monoton deadline:
requestens pinnade 300 ms kontrolleras mot samma 300 ms-budget, ett asynkront
HTTP-anrop görs, och future avbryts vid deadline. Ingen applikationsretry eller
ändring av orakel, scenario, timeout eller 350 ms-budget har införts. Ett svar
som färdigställs efter deadline används inte. Vanliga anrop utanför den
observerade felharnessen behåller tidigare mekanism. Detta är ett lokalt
experimentval, inte ett produktionsbeslut.

Riktade tester passerade för snabbt svar, tre långsamma anrop med ett serverförsök
vardera, återhämtning efter cancellation, anslutningsfel samt avbrott med bevarad
interruptstatus. De befintliga Fas 4-integrations- och fault-testerna passerade;
därefter passerade `PhaseFourFaultTest` fem separata gånger; [sammandrag av
körningarna](evidence/001-phase-7/deadline-repeat-summary-20261204.json)
bevarar testresultat och respektive loggchecksumma. Testerna ersätter
inte kontroll på andra värdar och de tidigare 299 ms-observationerna ovan
bevaras. En full svit och en ny AUTHN-körning på den senast ändrade källkoden
krävs innan slicen kan avslutas.

## Avgränsning av tidigare retry-evidens

En kompletterande anslutningsfallsprobe och primärkällekontroll redovisas i
[retry-researchen](../research/008-jdk-httpclient-retry-scope.md). Med JDK:ns
standardinställningar mottog den syntetiska servern två GET-anrop när den
stängde anslutningen utan svar; `disableRetryConnect=true` ensamt ändrade inte
utfallet. Med JVM-startflaggorna `jdk.httpclient.redirects.retrylimit=1`,
`jdk.httpclient.disableRetryConnect=true` och
`jdk.httpclient.enableAllMethodRetry=false` mottogs ett anrop i proben.

Därför kräver den nya lokala experimentprocessen dessa uttryckliga flaggor före
nätverkskörning; Maven-testernas forkade JVM får dem vid start. Ett riktat
test med serverräknare passerade för både GET och POST vid abrupt stängning,
och ett separat starttest kontrollerade saknade och motstridiga flaggor.
Inställningen gäller hela den lokala JVM:n och begränsar även redirect-/retry-
hantering enligt JDK-dokumentationen; den är inte ett produktionsbeslut. Tidigare
Fas 4/6-evidens visar ett applikationsförsök och observerade serverutfall för
de specificerade slow-/503-varianterna, men bevisar inte högst ett serveranrop
vid varje transportfel. De bevarade resultaten ändras inte.

## Slutlig verifiering av AUTHN-slicen

Körning `phase7-authn-worktree-v6-20261204` använde de uttryckliga JVM-
startflaggorna och aktuell arbetskopiekod. Alla nio varianter gav `pass` med
förväntade kategorier, utan tokenutfärdande vid negativa anrop och med positiv
återhämtning. Oberoende omvalidering passerade före stop. De 22 deklarerade
kanalerna per variant skannades mot privata syntetiska canaries: 198
kanalobservationer, noll träffar. Ändrade bytes, en extra katalog och en saknad
variant gav var för sig `inconclusive`; efter återställning passerade
omvalideringen. Efter borttagning av privat state gav en ny validering
`inconclusive`, eftersom omskanning då inte längre kan styrkas.

Full `./mvnw -B -ntp clean verify` på samma källstate passerade med Temurin
25.0.4+7: 64 tester, noll fel och inga överhoppade tester. Paketet innehåller
källsnapshot, Mavenkonfiguration, verktyg, körskript, test- och körloggar,
säker export, Git HEAD och dirty status; 364 filer har individuella
checksummor. [Bevarat paket](evidence/001-phase-7/authn-worktree-v6-20261204.tar.gz)
har SHA-256 `c4e816199bec13fcc9ec7c87968e25dbe0ab0710db1a29f3612d53ec2c81c4f8`.
Offline kontroll av checksummorna passerade. Privata canaryvärden ingår inte.

Slutsats: `E001-AUTHN-001` är verifierat inom denna lokala syntetiska
arbetskopia; detta är en enskild extended-slice, ingen ny ren oberoende
core-closeout eller produktionsprofil. Replaygränsen använder injicerad lokal
klocka medan Nimbus använder faktisk tid. Serverräknade retrytester gäller de
provade HTTP/1.1-avbrotten, inte varje möjligt protokoll eller transportfel.
De tidigare 299 ms-observationerna och den äldre core-evidensen bevaras.
Övriga fyra extended-scenarier återstår.

## Inledande DPoP-inventering 2026-12-12

Registret föreskriver sju token- och elva resource-varianter med separata
endpointorakel. Befintliga byggdelar finns i `NimbusDpopGate`, konsumentens
proofgenerering och OBS-stimulus för `resource-bad-signature`; de utgör inte
ett fullständigt extended-scenario med oberoende observations- och
läckagevalidering. Under genomgången korrigerades ett verktygsfel: oväntade
undantag i DPoP-gaten får inte räknas som godkända proofavslag. Endast
Nimbus `InvalidDPoPProofException` räknas som avslag. Källor, versionsändringar
och verifiering finns i [förvaltningsrapporten](../operations/001-maintenance-2026-12-12.md).
Samtliga 18 extended-varianter återstår att implementera och verifiera enligt
ursprungligt orakel; denna rättning är inte en scenariokörning.


## DPoP-slicen verifierad 2026-12-12

Alla 18 varianter passerade i en lokal arbetskopiekörning, med separat
omvalidering och 396 skannade kanaler. För exakta resultat, bytegränser,
arkiv och kvarvarande begränsningar se [DPoP-rapporten](001-version-bound-direct-api-flow-phase-7-dpop-report.md).
De tidigare inventeringsuppgifterna ovan beskriver läget före implementationen.
