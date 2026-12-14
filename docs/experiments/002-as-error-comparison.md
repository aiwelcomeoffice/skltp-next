# Experiment 002 – tre avslag vid DPoP-anrop

Status `experimental`. Scenario `E002-AS-004`. 2026-12-14.

## Fråga och kriterier före körning

**SKLTP Next-hypotes.** Kan klienten skilja ett tillfälligt hinder för
tokenkontroll från ett ogiltigt token och kan producenten i efterhand
förklara varje avslag via audit? Se [källor och kompatibilitet](../research/010-dpop-iam-errors.md).

Återanvänd [dubbelavbrottet](002-as-iam-cache.md) och håll AS stoppad.
Vid 30 000 ms ska ett giltigt token fungera. Ändra därefter endast
tokenets signatur. Vid 30 001 ms prövas originalet mot för gammal IAM.
Gör IAM tillgänglig med signerad revision 2 som återkallar AS-nyckeln
och pröva originalet igen. Använd samma producent, GET, DPoP och nyckel
med nytt bevis varje gång.

Kontrollera status, problemtyp, utmaning, kontraktsutfall, beslut, audit
och mottagarlogg. Kräv tre förklarade avslag före policy och läsning.
Godkänd mätning kräver samstämmiga observationer i klient och producent.
Ett fel som signalerar ogiltigt token även när kontrollen inte kan
genomföras talar emot klienthypotesen. Saknad auditpost för ett avslag
motsäger full spårbarhet i den undersökta auditkanalen. Rapportera båda
utfallen separat från testets tekniska resultat. Behåll 1.0.0 och
tidigare orakel.

## Genomförande

Se [körinstruktionerna](../../experiments/001-version-bound-direct-api-flow/README.md#experiment-002--isolerat-as-avbrott).
[Testet](../../experiments/001-version-bound-direct-api-flow/src/test/java/se/skltpnext/experiment002/AsOutageTest.java)
använder två HTTPS-processer över loopback. Konsumenten hämtar ett
DPoP-bundet token från AS. Producenten läser före och efter bekräftat
AS-stopp. Nyutgivning efter stopp ska ge transportfel.

IAM-källan görs lokalt otillgänglig och medlemskapet förnyas separat.
Vid gränsen läser producenten med originalet. Testet ändrar sedan
signaturen på en kopia med den befintliga syntetiska testfunktionen.
En separat kontroll bekräftar `bad-signature`. Samtliga följande anrop
använder originalet. Efter avslag på för gammal metadata levererar
testet en ny signerad IAM-revision som återkallar AS-nyckeln. AS förblir
stoppad. Signatur och tidsvillkor kontrolleras även efter sista avslaget
med den ursprungliga nyckeln och verklig tid.

[Resultatkontrollen](../../experiments/001-version-bound-direct-api-flow/src/test/java/se/skltpnext/experiment002/OutageEvidence.java)
jämför privat registrerade token med original och avsiktligt ändrad kopia.
Klienten skapade sex olika DPoP-bevis för GET. Producenten behandlade de
första tre. De övriga anropen stoppades innan producenten läste bevisen.
Testet klassar klientens mottagna `WWW-Authenticate` och jämför med
producentens fellogg. Det kontrollerar även problemtyp, kontrakt på
båda sidor, beslut, audit och mottagarlogg per anrop.

## Lokal evidens 2026-12-14

Den [riktade körningen](evidence/002-as-outage/error-comparison-20261214.json)
tog 8,493 s i JUnit och totalt 12,772 s i Maven med cachade beroenden.
Arbetskopian utgick från `ead7c4a` med Temurin 25.0.5.1+2 och Maven 3.10.3.
Alla tre positiva läsningar gav 200. Ny tokenbegäran med AS stoppad gav
transportfel. Varje steg gjorde ett applikationsförsök.

| Orsak i beslutsloggen | IAM-revision och ålder | HTTP | Utmaning | Orsak i `audit/records` | Anropstid |
|---|---|---:|---|---|---:|
| `bad-signature` | 1, 30 000 ms | 401 | DPoP | Post saknas | 31 ms |
| `stale` | 1, 30 001 ms | 401 | Bearer | `stale` | 19 ms |
| `signing-key-revoked` | 2, 1 000 ms | 401 | DPoP | `signing-key-revoked` | 16 ms |

Alla tre utmaningar angav `error="invalid_token"` och problemtypen var
`urn:skltp-next:experiment-001:error:invalid-token`. Ingen av de tre
nekade begärandena nådde policyprövning eller läsning. Kropparnas
kontraktskontroller passerade. Läckageskanningen gav noll träffar i
19 kanaler samt i den separat skannade sammanfattningen.

[Upprepningen i hela sviten](evidence/002-as-outage/error-comparison-repeat-20261214.json)
gav samma resultat. Alla fyra avbrottstesters sammanfattningar matchade
de sparade körningarna efter att körnings-id och anropstider räknats bort.
Två [negativa evidenstester](../../experiments/001-version-bound-direct-api-flow/src/test/java/se/skltpnext/experiment002/ErrorComparisonEvidenceTest.java)
avvisade fel orsak, fortsatt policyprövning, läst nyttolast, avvikande
utmaning och fel problemtyp. `./mvnw -B -ntp -o verify` godkände samtliga
94 tester på 3 min 42 s. Alla 108 Java-filer klarade
`javac --release 25 -Xlint:all -Werror`.

## Slutsats och begränsningar

**Klientens vägledning är otillräcklig.** Schemat skilde sig mellan
fallen, men status, problemtyp och OAuth-felkod gav ingen tydlig signal
om att producenten tillfälligt saknade verifieringsunderlag. Ett
schemabyte förklarar inte varför verifiering hindrades. Testet observerade
inga automatiska omförsök och mäter inte hur andra klienter skulle agera.

**Beslutsloggen förklarade alla tre avslag.** I
[producenten](../../experiments/001-version-bound-direct-api-flow/src/main/java/se/skltpnext/experiment001/producer/ProducerDouble.java)
ger felaktig signatur och återkallad nyckel `TokenFailure` med bevarat
schema. Bara den återkallade nyckeln ger en explicit auditpost i den
grenen. Vid för gammal IAM-metadata registreras i stället först
`metadata.iam/deny/stale` med audit. Producentens generella undantagshantering
lägger därefter till `invalid-credential-or-contract` och väljer Bearer.
Därför räcker varken sista beslutet eller auditkanalen ensam för att
förklara alla avslag.

`status: pass` avser en verifierad mätning. Fälten i `comparison` redovisar
att gammal metadata signalerades som ogiltigt token och att två av tre
avslag hade en post i `audit/records`. Resultatet gäller denna lokala
profil och kanal. Klienten läser första värdet i `WWW-Authenticate`.
Producenten sätter ett enda värde. Flera samtidiga utmaningar, extern
metadataöverföring, andra auditflöden och automatisk återhämtning ingår
inte. Full omskanning kräver ny körning med nya privata register.

Nästa föreslagna steg är ett isolerat kontraktsförsök med en separat
felklass för tillfälligt otillgängligt verifieringsunderlag. En eventuell
utökning av audit för felaktiga signaturer behöver också hantera att
identiteten vid den tidpunkten är overifierad.
