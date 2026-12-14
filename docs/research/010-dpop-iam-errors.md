# Felsvar vid DPoP-anrop när IAM-underlaget är för gammalt

Status `research`. Sakgranskat 2026-12-14.

## Fråga

Kan klienten skilja brist på aktuellt verifieringsunderlag från ett ogiltigt
token? I [dubbelavbrottstestet](../experiments/002-as-iam-cache.md) fick ett
DPoP-anrop en Bearer-utmaning trots att samma token klarade en separat
signatur- och tidskontroll.

## Specificerat av IETF

- [RFC 9110 §15.5.2](https://www.rfc-editor.org/rfc/rfc9110.html#section-15.5.2)
  anger att 401 avser avsaknad av giltiga autentiseringsuppgifter. Servern
  måste skicka minst en för resursen tillämplig utmaning i `WWW-Authenticate`.
  [§15.6.4](https://www.rfc-editor.org/rfc/rfc9110.html#section-15.6.4)
  beskriver 503 vid tillfällig överlast eller planerat underhåll och
  tillåter `Retry-After`.
- [RFC 6750 §3.1](https://www.rfc-editor.org/rfc/rfc6750.html#section-3.1)
  anger `invalid_token` för bl.a. utgångna, återkallade och på andra sätt
  ogiltiga token. Resursservern bör svara med 401. Klienten får begära
  ett nytt token och försöka igen.
- [RFC 9068 §4](https://www.rfc-editor.org/rfc/rfc9068.html#section-4)
  kräver bl.a. signaturkontroll och att resursservern hanterar fel enligt
  RFC 6750 §3.1. Kravet på `invalid_token` vid misslyckade uppräknade
  kontroller nämner i nästa mening auktorisationsserverns svar, trots att
  avsnittet gäller resursservern. Den publicerade ordalydelsen är därmed
  oklar om aktören. [Erratasidan](https://www.rfc-editor.org/errata/rfc9068)
  kunde inte öppnas vid granskningen.
- [RFC 9449 §7.1](https://www.rfc-editor.org/rfc/rfc9449.html#section-7.1)
  anger schemat DPoP för en DPoP-utmaning. Vid presenterat token och
  misslyckad autentisering bör `error` ingå. `algs` rekommenderas.
  [§7.2](https://www.rfc-editor.org/rfc/rfc9449.html#section-7.2) kräver
  att en resurs med stöd för båda schemana avvisar ett DPoP-bundet token
  som presenteras som Bearer. Vid flera utmaningar bör felinformationen
  ligga på det entydigt identifierade schemat som användes i anropet.

## Tolkning

De granskade avsnitten anger ingen särskild status för den lokala IAM-cachens
åldersgräns. Här kan producenten avbryta innan JWT-kontrollen ens startat.
Ett nytt token löser då inte grundproblemet. En ensam Bearer-utmaning
vid DPoP-anrop ger svag vägledning. Rekommendationen för flera utmaningar
räcker inte för att påvisa ett generellt förbud mot ett enskilt schema.
En återkallad signeringsnyckel i testets tillitsmodell skiljer sig också
från att ett enskilt token har återkallats.

## SKLTP Next-förslag och kompatibilitet

Jämför de tre avslagsorsakerna i
[Experiment 002](../experiments/002-as-error-comparison.md). Behåll
avslag före läsning och granska om status, problemtyp och utmaning ger
klienten en användbar skillnad utan interna detaljer.

[API-kontrakt 1.0.0 i OpenAPI 3.1.2](../../experiments/001-version-bound-direct-api-flow/src/main/resources/experiment-001/contracts/read-api-1.0.0.openapi.json)
anger DPoP som experimenttillägg och dokumenterar 401 med en problemkropp.
Det saknar en regel för utmaningen och svar för 503.
[Felprofilen](../../experiments/001-version-bound-direct-api-flow/src/main/resources/experiment-001/profiles/security-errors-phase-2-1.0.0.json)
kopplar `invalid-token` till Bearer och DPoP-utmaningen till `sender-constraint`.
[Valideraren](../../experiments/001-version-bound-direct-api-flow/src/main/java/se/skltpnext/experiment001/contract/ContractValidators.java)
kontrollerar status och problemtyp utan att binda dem till utmaningen. En ändring till DPoP
med samma 401 kan påverka klientens val av schema och löser inte frågan om
nyutgivning. Ett separat tillfälligt tjänstefel, exempelvis 503, är en lokal
hypotes att pröva. Det skulle kräva ett separat kontraktsförsök eftersom
[konsumenten](../../experiments/001-version-bound-direct-api-flow/src/main/java/se/skltpnext/experiment001/consumer/Consumer.java)
idag klassar 503 som beroendefel före validering av problemkroppen.

## Källor

IETF, publicerade av RFC Editor. Samtliga lästa 2026-12-14. Inga av följande
fyra RFC:er var markerade som ersatta i de granskade dokumentposterna.

- [RFC 9110, HTTP Semantics](https://datatracker.ietf.org/doc/rfc9110/), juni 2022.
- [RFC 6750, The OAuth 2.0 Authorization Framework: Bearer Token Usage](https://datatracker.ietf.org/doc/rfc6750/),
  oktober 2012. Posten anger uppdateringar genom
  [RFC 8996, Deprecating TLS 1.0 and TLS 1.1](https://datatracker.ietf.org/doc/rfc8996/), mars 2021, och
  [RFC 9700, Best Current Practice for OAuth 2.0 Security](https://www.rfc-editor.org/rfc/rfc9700.html), januari 2025.
- [RFC 9068, JSON Web Token (JWT) Profile for OAuth 2.0 Access Tokens](https://datatracker.ietf.org/doc/rfc9068/), oktober 2021.
- [RFC 9449, OAuth 2.0 Demonstrating Proof of Possession (DPoP)](https://datatracker.ietf.org/doc/rfc9449/), september 2023.
