# Nästa experimentförslag – separat felsvar när IAM-underlag saknas

Uppdaterad 2026-12-14. Status `proposal`.

[Jämförelsen av DPoP-anrop](docs/experiments/002-as-error-comparison.md)
visade att gammal IAM-metadata gav samma felkod som en felaktig
tokensignatur. Klienten saknade en tydlig signal om att en ny
tokenbegäran inte skulle lösa problemet.

## Nästa verifierbara fråga

Kan producenten markera ett tillfälligt hinder för verifiering med ett
separat, generiskt tjänstefel som klienten känner igen, utan att röja
intern metadata eller utlösa ny tokenbegäran, schemabyte eller omförsök?

Utgå från [källor och kompatibilitet](docs/research/010-dpop-iam-errors.md).
Pröva först i ett isolerat kontraktstest en kandidat med 503 och en
dokumenterad problemtyp utan autentiseringsutmaning. Jämför med 401 och
DPoP-utmaning för ogiltigt token. Kontrollera även att ett annat 503-svar
med fel format inte godkänns som den nya problemtypen. Visa vad dagens
validerare och klient gör med samma svar. 503 är en lokal hypotes.

Behåll gamla kontrakt, orakel, tidsgränser och evidens. Avgränsa försöket
till klassificering och kompatibilitet. Håll utebliven auditpost för
felaktig signatur som en separat öppen fråga. Pröva senare hur ett sådant
avslag kan registreras utan att tillskriva overifierade identiteter tillit.
