# Experiment 001 – Fas 7: DPoP-varianter

Status: `experimental`; verifierad i lokal syntetisk arbetskopia 2026-12-12.

## Fråga och avgränsning

Kan de 18 varianterna i [scenariooraklet](001-version-bound-direct-api-flow.md#5-scenario--och-förväntansmatris)
köras mot rätt token- respektive resursendpoint, observeras separat och följas
av ett positivt anrop? Om en obligatorisk variant accepteras på ett sätt som
strider mot oraklet, körs på fel endpoint eller klassas som authorization är
hypotesen falsifierad. Osäker eller ofullständig evidens ger `inconclusive`.
Profilspecifikationen är experimentets egen och uttrycker inte Inera-krav.

## Implementation och resultat

- Sju token- och elva resursvarianter kördes mot isolerade lokala HTTPS-
  testdubblar. Separata referenser knyter negativa anrop, eventuella första
  replayanrop och positiva återhämtningsanrop till beslutshändelser.
- Producenten nekade tidigare inte ett DPoP-bundet token som presenterades med
  `Bearer`. Den nekar nu detta som `sender_constraint` före authorization och
  payloadbehandling. Det omvända scheme-/tokentypfallet och samtliga negativa
  resource-prooffall nekades också före authorization. Den befintliga
  obundna bearer-kontrollen fortsätter fungera.
- `token-missing` saknar DPoP-proof och ger enligt den befintliga bearer-
  kontrollen ett **obundet bearer-token**, inte ett bundet token. De sex övriga
  negativa token-proofvarianterna nekades utan tokenutfärdande. Dessa utfall
  följer det uttryckliga oraklets krav att inget *bundet* token utfärdas.
- För att isolera `resource-disallowed-algorithm` används ett syntetiskt
  ES384-proof med en P-384-nyckel som matchar tokenets `cnf.jkt`; ett lokalt
  fixturesignerat token med experimentets AS-nyckel används för just detta
  negativa fall. Tokenets signatur och bindning kontrolleras separat. Annars
  skulle fel algoritm och fel nyckel sammanfalla. Återhämtning använder ett
  normalt AS-utfärdat ES256-bundet token. Fixturen är inte en produktionsprofil.
- Fixturkontrollen kontrollerar materialiserade signaturer, algoritm, nyckel,
  metod, URI, tid, access-tokenhash och jti mot den avsedda avvikelsen.
  Fryst privat fixture, förväntad endpoint, signerande AS-nyckel och
  tokenbindning kontrolleras vid separat omvalidering. Oraklet granskar
  HTTP-resultat och separata beslutshändelser, inklusive avsaknad av
  tokenutfärdande respektive authorization och payloadbehandling vid nekande.

## Verifiering och bevarad evidens

Arbetskopiekörningen `phase7-dpop-worktree-20261212` gav **18/18 pass** via
`run-dpop-extended`; en separat `validate-dpop-extended` gav 18/18 pass före
stop. Ett ändrat beslut gav `inconclusive`; efter återställning passerade alla
18 igen. Tester kontrollerade även ändrad privat fixture, extra exportfil och
motstridiga beslut. Initial readiness kontrollerades innan miljön var klar och
gav ett generiskt kommandofel; därefter passerade två readinesskontroller.

Varje variant fångade 22 deklarerade kanaler: **396 exporter och noll
skanningsträffar**. I `token-missing` innehåller det verkliga bearer-svaret
ett token och hålls därför privat; den skannade/exporterade HTTP-kanalen
innehåller en fast markör. Den privata HTTP-responsen och fixturen frystes,
checksummekontrollerades och användes av oraklet före stop. Alla privata
nycklar, råsvar, fixtures och canaryregister avlägsnades vid stop. De 396
skannade kanalerna inkluderar alltså denna markör, inte det privata bearer-
svaret. Skanningen täcker registrerade syntetiska canaries och deklarerade
kanaler, inte alla tänkbara kodningar eller utkanaler.

Full `./mvnw -B -ntp clean verify` passerade med Temurin 25.0.5.1+2 och
Maven 3.10.3: **67 tester, noll fel, inga överhoppade**. Den omfattade även
befintliga core-scenarier och kontrakts-/verktygsgater. [Evidenspaketet](evidence/001-phase-7/dpop-worktree-20261212.tar.gz)
innehåller källsnapshot, konfiguration, körskript, Git HEAD/dirty status,
full test- och körlogg samt säkra exporter. 578 filer har individuella
SHA-256-kontroller; verifiering av arkivets fillista passerade efter uppackning.
Arkivets SHA-256 är
`f3b32aab6cee1634623f68a80867f2ad61c555b01f90abe982d7d0d9ee8efd84`.
Privata canaryvärden och nycklar ingår inte. Därför kan exportens checksummor
kontrolleras offline, men full skanning och omvalidering kräver en ny körning.
En separat validering efter stop gav `inconclusive` för alla 18, som väntat när
privat kontrollmaterial inte längre finns kvar.

## Slutsats och begränsningar

`E001-DPOP-001` är verifierat inom lokal syntetisk arbetskopia. Detta är inte en
ny ren oberoende Fas 6-closeout, en produktionssäkerhetsprofil eller evidens
för distribuerad replayhantering, verklig federation/PKI eller alla tänkbara
transportfel. Den historiska core-evidensen och dess klassificering ändras
inte. `E001-CON-003`, `E001-OBS-003` och `E001-OBS-004` återstår. Nästa
avgränsade fråga är de två redan specificerade media-type-varianterna i
`E001-CON-003`.

## Rättningar efter kodgranskning 2026-12-12

Producenten skiljer nu förväntade valideringsfel från interna fel vid
DPoP-kontrollen. Ett internt fel ger HTTP 500 och beslutet `internal_error`.
Oraklet klassar det som `inconclusive` och kräver rätt säker avslagsorsak
för att godkänna ett förväntat 401-svar. De två schemaförväxlingarna och
saknat resurs-proof har egna orsaker.

För replay fångas det proof som används för vart och ett av de två anropen
i det privata körningsunderlaget. Den separata valideringen jämför proofen
med fixturen, bekräftar anropsreferenser, endpoint, metod och färskhet och
kräver rätt ordning i serverns beslut. Ett tidigare replay-underlag utan
de två privata anropsposterna får `inconclusive` vid ny validering. Arkivet
ovan dokumenterar körningen före rättningarna.

Vid ett variantfel klassar CLI:t varianten som `inconclusive` och fortsätter
om testmiljön kan återställas. En färdig export flyttas till resultatkatalogen
först efter att infångningen och valideringen har körts. En saknad export ger
`inconclusive` för den varianten vid senare validering. Använd ett nytt
`RUN_ID` för en ny fullständig körning så att delresultaten kan granskas.

Full `./mvnw -B -ntp clean verify` passerade med 69 tester, noll fel och
inga överhoppade tester. Regressionstesterna kontrollerade att en annan
avslagsorsak och omvänd replayordning underkänns, att ett ändrat privat proof
ger `inconclusive` även med uppdaterad checksumma och att en simulerad timeout
hanteras per variant. När den simulerade återställningen också misslyckades
avbröts resterande körning.

Det paketerade CLI:t gav 18/18 `pass` vid körning och omvalidering för
`phase7-dpop-review-fix-20261212`. Ett ändrat beslut och därefter en saknad
variantexport gav vid varsin omvalidering 17 `pass` och ett `inconclusive`.
Efter återställning passerade alla 18 igen. Kontrollen av de 396 exporterade
kanalernas checksummor passerade, skanningen rapporterade noll träffar och
privat körningsmaterial togs bort vid stop.
[Körsammandrag](evidence/001-phase-7/dpop-review-fix-20261212.json).
