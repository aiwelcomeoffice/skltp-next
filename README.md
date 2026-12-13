# skltp-next
Disa + AI utforskar nästa generations integrationsplattform för nordisk vård – REST/OpenAPI-first, säker, cloud-native och byggd för interoperabilitet.

För fortsatt arbete: läs [AGENTS.md](AGENTS.md),
[projektets aktuella state](PROJECT-STATE.md) och
[aktuell arbetsslice](CURRENT-WORK.md) i den ordningen. Följ detaljlänkar vid behov.

Experiment 001:s core är avslutat och klassificerat **`styrkt` inom den lokala
syntetiska harnessen**: två rena oberoende körningar med 66/66 kombinationer
vardera och validerade evidenspaket. Se
[core-closeout-rapporten](docs/experiments/001-version-bound-direct-api-flow-phase-6-report.md)
och [körinstruktionerna](experiments/001-version-bound-direct-api-flow/README.md).
Fas 7:s `E001-AUTHN-001` och `E001-DPOP-001` har verifierats lokalt.
[E001-CON-003](docs/experiments/001-version-bound-direct-api-flow-phase-7-media-report.md)
godkände både 406 och 415 i den separata experimentreleasen 1.0.1.
Kontrakt 1.0.0 finns kvar som negativ kontroll för 415.
[E001-OBS-003](docs/experiments/001-version-bound-direct-api-flow-phase-7-trace-report.md)
klarade alla fyra fallen för extern spårningskontext i 1.0.0.
[E001-OBS-004](docs/experiments/001-version-bound-direct-api-flow-phase-7-separation-report.md)
visade separata auditposter och åtkomstbeslut för återanvända och nya
externa trace-id:n. Alla fem scenarier i Fas 7 är lokalt verifierade i
separata körningar.
