# Experiment 002 – återkallad signeringsnyckel under AS-avbrott

Status `experimental`. Verifierat lokalt 2026-12-14. Scenario `E002-AS-002`.

## Fråga och kriterier före körning

**SKLTP Next-hypotes.** Kan samma producent som i
[avbrottstestet](002-as-outage.md) neka ett fortfarande giltigt token när
IAM-utgivaren återkallar AS:s signeringsnyckel och AS är fortsatt stoppad?

1. Använd separata processer och profil 1.0.0. Hämta ett DPoP-bundet token.
   Kräv 200 före stopp och 200 med samma token efter bekräftat processavslut.
   Ett nytt tokenanrop ska ge transportfel.
2. Låt testets metadatautgivare signera IAM-revision 2 med den separata
   IAM-nyckeln. Ändra nyckelstatus till `revoked`. För över den signerade
   filen till producenten och aktivera revisionen utan omstart eller ändring
   av lokal policy. Lämna konsumentens metadata orörd.
3. Gör ett nytt anrop med samma token och nytt DPoP-bevis vid
   [Fas 3:s kontrollpunkt](001-version-bound-direct-api-flow-phase-3-report.md)
   1 000 ms logisk tid efter aktivering. Kontrollera att producenten har
   godkänt IAM-revision 2 och ersatt den cachade revisionen. Kräv HTTP 401,
   `producer.token-validation` med `signing-key-revoked`, motsvarande
   auditpost och inget policybeslut eller verksamhetsanrop.
4. Verifiera det presenterade tokenets signatur och tidsvillkor med den
   ursprungliga nyckeln och verklig tid även efter avslaget. Kontrollera
   klientförsök, mottagare, kontrakt och läckage före städning.

Om producenten efter godkänd återkallelse tillåter anropet eller går vidare
till policyprövning motsägs hypotesen. Oklart processläge, felaktig eller
för gammal metadata, utgånget token, timeout eller saknad evidens ger
otillräckligt underlag. Enbart HTTP 401 räcker inte för godkännande.

## Genomförande

Se [körinstruktionerna](../../experiments/001-version-bound-direct-api-flow/README.md#experiment-002--isolerat-as-avbrott).
[Testet](../../experiments/001-version-bound-direct-api-flow/src/test/java/se/skltpnext/experiment002/AsOutageTest.java)
körs i en egen temporär miljö. Testprocessen sköter även metadatautgivning.
Den skapar nästa revision från IAM-revision 1, behåller AS:s publika
nyckel och signerar revision 2 med IAM-utgivarens privata nyckel. Den
kopierar bara den signerade revisionen till producentens metadatakatalog,
aktiverar den och flyttar fram producentens logiska metadataklocka.
AS förblir stoppad och producentens befintliga cache finns kvar.

[Resultatkontrollen](../../experiments/001-version-bound-direct-api-flow/src/test/java/se/skltpnext/experiment002/OutageEvidence.java)
jämför producentens tre mottagna token med AS:s enda utfärdade token
i de privata registren. Klienten skapar tre olika läsbevis. Producenten
kontrollerar de första två. Vid det tredje anropet ska tokenkontrollen
avbryta behandlingen innan producenten granskar DPoP-beviset.
Klienten ska få det kontrakterade externa felet `invalid-token` och en
DPoP-utmaning. Den interna orsaken kontrolleras mot beslut och audit.

## Lokal evidens 2026-12-14

Den [riktade körningen](evidence/002-as-outage/revocation-20261214.json)
i arbetskopian med basrevision `ead7c4a` tog 7,467 s i JUnit och totalt
11,091 s i Maven med cachade beroenden. Temurin 25.0.5.1+2 och Maven
3.10.3 användes. Ett applikationsförsök observerades per steg.

| Steg | Resultat | Anropstid |
|---|---|---:|
| Hämta token | DPoP-bundet token utfärdat | 81 ms |
| Läs före stopp | 200, tillåten | 77 ms |
| Begär nytt token med AS stoppad | Transportfel utan HTTP-svar | 2 ms |
| Läs med ursprungligt token och IAM-revision 1 | 200, tillåten | 26 ms |
| Läs med samma token och IAM-revision 2 | 401, `signing-key-revoked` | 17 ms |

Producenten godkände IAM-revision 2 och markerade den tidigare cacheposten
som `invalidated`. Revisionens ålder var 1 000 ms vid kontrollen. Den
sista auditposten registrerade avslag vid `producer.token-validation`.
Endast de första två läsningarna nådde policyprövning och verksamhetslogik.
Det gamla tokenet klarade fortfarande den separata signatur- och tidskontrollen
med den ursprungliga nyckeln efter avslaget. Läckageskanningen gav noll
träffar i 19 kanaler samt i den separat skannade sammanfattningen.

[Upprepningen i hela sviten](evidence/002-as-outage/revocation-repeat-20261214.json)
gav identisk sammanfattning utom körnings-id och anropstider. Även det
tidigare avbrottstestet upprepade sitt resultat. De tre
[negativa evidenstesterna](../../experiments/001-version-bound-direct-api-flow/src/test/java/se/skltpnext/experiment002/RevocationEvidenceTest.java)
avvisade bland annat gammal metadata, fel kontrolltid, utgånget token som
avslagsorsak, motstridig audit, extra policybeslut och läst nyttolast.
`./mvnw -B -ntp -o verify` godkände samtliga 87 tester på 3 min 5 s.
Alla 105 Java-filer klarade `javac --release 25 -Xlint:all -Werror`.

## Slutsats och begränsningar

Resultatet stödjer hypotesen för den lokala modellen. Producenten kunde
tillämpa återkallelsen utan kontakt med AS när en giltig uppdatering nådde
dess egen metadatakatalog. Den logiska sekunden anger när testet kontrollerade
utfallet. Tid till första avslag och distribution mellan organisationer
mättes aldrig. Samtliga processer kördes på samma värd under samma
OS-användare. Full omskanning kräver nya privata register och därmed
en ny körning.

Nästa föreslagna fråga är hur länge producenten kan använda sin lokala
IAM-cache när även IAM-källan är otillgänglig.
