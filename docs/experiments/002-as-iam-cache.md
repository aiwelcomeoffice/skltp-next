# Experiment 002 – dubbelt avbrott och IAM-cachens åldersgräns

Status `experimental`. Scenario `E002-AS-003`. 2026-12-14.

## Fråga och kriterier före körning

**SKLTP Next-hypotes.** När AS har stoppats och IAM-källan blir otillgänglig
kan producenten använda den cachade IAM-revisionen till och med 30 000 ms
efter signerad `issuedAt`. Vid 30 001 ms ska den neka före policyprövning
och läsning enligt [Fas 3:s lokala modell](001-version-bound-direct-api-flow-phase-3-report.md).

1. Fyll producentens cache 5 000 ms efter utgivning. Kräv HTTP 200 före och
   efter AS-stopp med samma token. Ett nytt tokenanrop ska ge transportfel.
2. Gör IAM-källan otillgänglig utan att byta IAM-revision. Förnya medlemskap
   separat så att bara IAM passerar sin åldersgräns.
3. Använd samma token och olika DPoP-bevis. Kräv HTTP 200 vid gränsen och
   HTTP 401 med beslut och audit för `metadata.iam/deny/stale` en millisekund
   senare. Kontrollera cachekälla, båda åldrarna, kontrakt och mottagarlogg.
   Dokumentera vilken utmaning klienten faktiskt får.
4. Kontrollera tokenets tidsvillkor och signatur efter avslaget. Skanna
   observationer och sammanfattning före export.

Ett för tidigt åldersavslag, fortsatt läsning eller policyprövning efter
gränsen motsäger hypotesen. Timeout, annan avslagsorsak, utgånget token
eller ofullständig evidens ger otillräckligt underlag.

## Genomförande

Följ [körinstruktionerna](../../experiments/001-version-bound-direct-api-flow/README.md#experiment-002--isolerat-as-avbrott).
[Testet](../../experiments/001-version-bound-direct-api-flow/src/test/java/se/skltpnext/experiment002/AsOutageTest.java)
använder samma lokala processmodell som [AS-avbrottstestet](002-as-outage.md).
AS-processen avslutas på riktigt. Testet markerar producentens IAM-källa
som otillgänglig och flyttar ut den signerade källfilen ur producentens
katalog. Cachefilen ligger kvar. Inga nya IAM-revisioner aktiveras.

Producenten hämtar IAM-revision 1 fem logiska sekunder efter utgivning.
Vid gränsen publicerar testet medlemskapsrevision 2 med oförändrade
medlemmar. Efter sista anropet validerar en separat läsare tjänstemetadata
och båda medlemskapen hos producenten. JWT och DPoP använder verklig tid.

[Resultatkontrollen](../../experiments/001-version-bound-direct-api-flow/src/test/java/se/skltpnext/experiment002/OutageEvidence.java)
jämför alla mottagna token med AS:s enda utfärdade token. Den följer fyra
olika läsbevis från klienten och de tre som producenten hinner behandla.
[Cachekontrollen](../../experiments/001-version-bound-direct-api-flow/src/test/java/se/skltpnext/experiment002/IamCacheEvidence.java)
jämför observationstiderna med signerad utgivning och första hämtning.
Den kontrollerar även att TTL är 15 000 ms och maxåldern 30 000 ms.

## Lokal evidens 2026-12-14

Den [riktade körningen](evidence/002-as-outage/iam-cache-20261214.json)
tog 7,735 s i JUnit och totalt 11,215 s i Maven med cachade beroenden.
Arbetskopian utgick från `ead7c4a` med Temurin 25.0.5.1+2 och Maven 3.10.3.
Det första tokenanropet lyckades på 87 ms. Efter bekräftat AS-stopp
gav ett nytt tokenanrop transportfel på 2 ms. Varje steg gjorde ett försök.

| Läsning | Ålder från utgivning | Tid i cache | Cacheläge | HTTP | Anropstid |
|---|---:|---:|---|---:|---:|
| Före AS-stopp | 5 000 ms | 0 ms | `miss` | 200 | 69 ms |
| AS stoppad | 5 000 ms | 0 ms | `hit` | 200 | 25 ms |
| Även IAM-källan otillgänglig | 30 000 ms | 25 000 ms | `source-unavailable` | 200 | 25 ms |
| En logisk millisekund senare | 30 001 ms | 25 001 ms | `source-unavailable` | 401 | 14 ms |

De första tre läsningarna nådde policyprövning och verksamhetslogik.
Vid den fjärde angav beslut och audit `metadata.iam/deny/stale`.
Mottagarloggen visade ingen läst nyttolast. Samma token klarade en
separat signatur- och tidskontroll efter avslaget. Båda parters
kontraktskontroller passerade. Läckageskanningen gav noll träffar i
19 kanaler och i den separat skannade sammanfattningen.

[Upprepningen i hela sviten](evidence/002-as-outage/iam-cache-repeat-20261214.json)
gav samma resultat. Alla tre avbrottstesters sammanfattningar matchade
respektive sparad körning när körnings-id och anropstider räknades bort.
De tre [negativa evidenstesterna](../../experiments/001-version-bound-direct-api-flow/src/test/java/se/skltpnext/experiment002/IamCacheEvidenceTest.java)
avvisade bland annat sammanblandade åldrar, ändrad hämtningstid, fel
avslagsorsak, motstridig audit, fortsatt policyprövning och läst nyttolast.
`./mvnw -B -ntp -o verify` godkände samtliga 91 tester på 3 min 13 s.
Alla 107 Java-filer klarade `javac --release 25 -Xlint:all -Werror`.

## Slutsats och begränsningar

Resultatet stödjer hypotesen för den lokala profilen. Producenten nekade
när den signerade revisionen var för gammal trots att cacheposten bara var
25 001 ms gammal. Gränsen gäller logisk metadataålder. Testet mäter varken
verklig avbrottslängd eller spridningstid. IAM-avbrottet simuleras på
filsystemet. Processerna delar värd och OS-användare. Full omskanning
kräver en ny körning med nya privata register.

**Öppen fråga om felsvaret.** Efter IAM-avslaget registrerade
[producentens generella felhantering](../../experiments/001-version-bound-direct-api-flow/src/main/java/se/skltpnext/experiment001/producer/ProducerDouble.java)
också `producer.token-validation/deny/invalid-credential-or-contract`.
Klienten skickade DPoP och fick `invalid-token` med en Bearer-utmaning.
Vid [återkallelse](002-as-revocation.md) fick klienten en DPoP-utmaning.
Cachetestet jämför utmaningen med producentens fellogg. Det avgör inte
vilken utmaning eller status som är lämplig när metadata har blivit för
gammal. Nästa föreslagna steg är att granska den klassificeringen mot
kontrakt och primärkällor.
