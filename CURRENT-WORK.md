# Experiment 001 – samlad körning av extended-scenarierna

Uppdaterad 2026-12-13. Status `experimental`. Föreslagen nästa uppgift,
ännu inte påbörjad.

[OBS-004](docs/experiments/001-version-bound-direct-api-flow-phase-7-separation-report.md)
verifierade att två externa trace-id:n gav sex separata beslut och auditposter.
Alla fem scenarier i Fas 7 har nu lokal evidens från separata körningar enligt
[projektets nuläge](PROJECT-STATE.md).

## Nästa verifierbara fråga

Kan ett gemensamt körflöde enligt [implementationsplanen](docs/experiments/001-version-bound-direct-api-flow-implementation-plan.md)
köra och omvalidera exakt 35 extended-varianter utan att blanda releaser,
privat tillstånd eller evidens mellan scenarier?

- Följ [variantregistret](docs/experiments/001-version-bound-direct-api-flow.md#5-scenario--och-förväntansmatris).
  Använd 1.0.0 för AUTHN, DPoP och OBS, 1.0.1 för CON-003 och parametrar
  1.0.0. Behåll 415 i 1.0.0 som separat negativ kontroll.
- Återanvänd [befintliga körkommandon](experiments/001-version-bound-direct-api-flow/README.md).
  Omvalidera varje scenario före stopp. OBS-004 behöver den avslutade
  OBS-003-körningens rapport, span och auditposter.
- Kontrollera att saknade, dubbla eller felaktiga resultat upptäcks, även
  vid avbrott. Verifiera läckageskanning och städning av privat tillstånd.
  Kör hela testsviten.

Behåll core-orakel, tidsgränser, kontrakt, historisk evidens och befintlig
core-klassificering. Produktionsbeslut ligger utanför uppgiften.
