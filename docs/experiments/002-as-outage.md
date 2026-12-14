# Experiment 002 – direktläsning när AS-processen stoppas

Status `experimental`. Planerat och verifierat lokalt 2026-12-14.

## Fråga och hypotes

[Fas 7](001-version-bound-direct-api-flow-phase-7-report.md) använde en
gemensam JVM för auktorisationsservern (AS) och producenten.
[Fas 4](001-version-bound-direct-api-flow-phase-4-report.md) prövade bland
annat HTTP 503. Här ska AS-processen faktiskt avslutas.

**SKLTP Next-hypotes.** Med ett redan utfärdat DPoP-bundet token, giltiga
nycklar och oförändrad signerad metadata kan producenten verifiera anropet
och fatta ett nytt lokalt beslut under ett AS-avbrott. En begäran om ett
nytt token ska samtidigt misslyckas kontrollerat.

## Försök och kriterier före körning

Använd Experiment 001:s lokala release och parametrar 1.0.0, syntetiska
läsoperation och befintliga klient och testdubblar. Tre JVM:er körs lokalt.
Konsumentens testprocess skapar engångsnycklar och förser varje roll med
egen katalog, metadata, cache, loggar och nödvändiga nycklar. AS använder
sin TLS-nyckel och sin signeringsnyckel. Producenten får egen TLS-nyckel
och publikt verifieringsunderlag. Konsumenten använder klient- och DPoP-nycklar
samt TLS-tillit. Testprocessen sköter även provisionering. Samma OS-användare
och lagring innebär att filåtkomst mellan rollerna inte är säkerhetsisolerad.

1. Gör discovery och hämta ett token via HTTPS. Kräv en godkänd läsning (200).
2. Stoppa AS, invänta bekräftat processavslut och kontrollera att samma
   producentprocess fortfarande lever. Ett nytt tokenanrop ska ge
   `transport-error` efter ett applikationsförsök, utan svar från AS eller
   följdanrop till producenten. Behåll 300 ms tidsgräns och 350 ms budget.
3. Läs med det ursprungliga tokenet och ett nytt DPoP-bevis (200). Ändra
   endast lokal policy och läs igen med samma token och nytt bevis (403).
   Kräv ordnade kontroller av token, avsändarbindning och policy, skilda
   auditposter och ingen verksamhetsläsning vid avslag.
4. Starta en ny AS-process på samma endpoint, återställ lokal policy och
   kräv ett nytt token samt ny godkänd läsning (200). Kontrollera klientförsök,
   mottagarloggar, kontraktsutfall och läckageskanning före städning.

Om en giltig direktläsning kräver en levande AS, ett lokalt avslag kringgås
eller nyutgivning lyckas under det verifierade avbrottet motsägs hypotesen.
Oklart processläge, utgånget token, bristande observationer, timeout eller
ändrad metadata ger otillräckligt underlag. Endast ett fullständigt försök
utan läckageträff kan godkännas. Ingen produktionspolicy, revokering,
distribuerad cache eller beständig replayhantering prövas.

## Genomförande

Kör [det riktade testet](../../experiments/001-version-bound-direct-api-flow/README.md#experiment-002--isolerat-as-avbrott)
med Temurin 25.0.5.1+2 och Maven 3.10.3. Testet ligger i den befintliga
Maven-modulens testkällor och har ett eget scenario-id, `E002-AS-001`.
Experiment 001:s core och extended behåller sina variantmängder.
Källändringen i den gemensamma telemetrin gör att även det nya scenariot
anger den laddade kontraktsvalidatorns version.

- [Testet](../../experiments/001-version-bound-direct-api-flow/src/test/java/se/skltpnext/experiment002/AsOutageTest.java)
  använder en ny klient för tokenförsöket under avbrottet. Den ursprungliga
  klienten gör de två läsningarna med ett tidigare utfärdat token. Ingen
  automatisk fallback till ett lagrat token prövas.
- [Serverprocesserna](../../experiments/001-version-bound-direct-api-flow/src/test/java/se/skltpnext/experiment002/OutageListener.java)
  reserverar egna loopback-portar före signering av metadata. Testet styr
  dem via standardindata och inväntar processavslut med exit 0. Den nya
  AS-processen använder samma signerade metadata, nyckel och endpoint
  men egen cache och tomt replaytillstånd.
- [Resultatkontrollen](../../experiments/001-version-bound-direct-api-flow/src/test/java/se/skltpnext/experiment002/OutageEvidence.java)
  läser avslutade händelsefiler och jämför klientförsök, mottagare, ordnade
  beslut samt kontrakts- och auditposter. Den jämför även utfärdade och
  mottagna token samt DPoP-bevis i privata register. Endast en kontrollerad
  sammanfattning sparas efter testet. Vid testfel måste orsaken granskas
  innan hypotesen bedöms.

## Observationer 2026-12-14

Den [första riktade körningen](evidence/002-as-outage/initial-20261214.json)
tog 8,328 s i JUnit och totalt 12,792 s i Maven med lokalt cachade beroenden.
Den kördes i en ändrad arbetskopia med basrevision `ead7c4a`. Kontrollerna
av registrerade token, unika DPoP-bevis och producentens metadatahändelser
tillkom efter denna första körning.

| Steg | Observerat utfall | HTTP-försökets tid |
|---|---|---:|
| Hämta första token | DPoP-bundet token utfärdat | 85 ms |
| Läs före stopp | 200, tillåten | 68 ms |
| Hämta token med AS stoppad | `transport-error`, inget HTTP-svar | 2 ms |
| Läs med ursprungligt token | 200, tillåten | 25 ms |
| Läs efter lokal policyändring | 403, nekad före verksamhetsläsning | 24 ms |
| Hämta token med omstartad AS | Nytt DPoP-bundet token utfärdat | 72 ms |
| Läs med återställd policy | 200, tillåten | 60 ms |

Tiderna är klientens lokala mätningar per anrop. Kontrolltrafik för
readiness ligger utanför tabellen. Tiderna ger inget underlag för SLA.

[Slutkörningen](evidence/002-as-outage/verified-20261214.json) upprepade
samma utfall med ett observerat applikationsförsök per steg. AS-processen
var avslutad när tokenbegäran gav transportfel efter 1 ms. Producenten
kontrollerade IAM- och medlemskapsrevision 1 vid samtliga fyra läsningar.
Mottagarens privata register bekräftade samma token vid de första tre
läsningarna och ett nytt vid den fjärde. Alla fyra DPoP-bevis var olika.
Varje läsning gav en egen auditpost. Båda körningarna gav noll träffar i
24 skannade kanaler vardera, inklusive serverkonsolerna. Sammanfattningarna
skannades separat. Omskanning mot de privata registren kräver en ny körning.

`./mvnw -B -ntp verify` godkände 83 tester utan överhoppade fall på 3 min
1 s. Avbrottstestet tog 7,211 s. Alla 104 Java-filer klarade
`javac --release 25 -Xlint:all -Werror`.

## Slutsats och nästa fråga

Hypotesen fick stöd i ett kort lokalt avbrott. Producenten kunde både
tillåta och neka läsning medan AS-processen var stoppad. Ett nytt token
kunde hämtas igen när AS startats om. Den logiska metadataklockan stod
stilla medan tokenets giltighet kontrollerades mot verklig tid.
Resultatet gäller förberedd lokal tillit och giltig metadata på samma värd.
Det säger inget om långa avbrott eller hur snabbt ny information når
producenten. Nästa föreslagna fråga är om producenten nekar samma token
när en signerad IAM-revision återkallar AS:s signeringsnyckel under avbrottet.
