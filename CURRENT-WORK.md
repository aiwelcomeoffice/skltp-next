# Experiment 001 – nästa slice: Fas 7 / E001-CON-003

Uppdaterad: 2026-12-12. Status: `experimental`; nästa slice ej påbörjad.

Fas 6 core är `styrkt` inom sitt avgränsade scope. Fas 7:s nio AUTHN-varianter
och 18 DPoP-varianter är verifierade i lokal syntetisk arbetskopia. Se
[AUTHN-underlaget](docs/experiments/001-version-bound-direct-api-flow-phase-7-progress.md),
[DPoP-rapporten](docs/experiments/001-version-bound-direct-api-flow-phase-7-dpop-report.md)
och [PROJECT-STATE.md](PROJECT-STATE.md). Detta är inte en ny core-closeout
eller produktionsprofil.

DPoP-granskningens rättningar slutfördes 2026-12-12. De omfattar säker
felklassning, replayordning och fortsatt körning efter variantfel. Se
[verifieringen efter kodgranskning](docs/experiments/001-version-bound-direct-api-flow-phase-7-dpop-report.md#rättningar-efter-kodgranskning-2026-12-12).

Varningsstädningen slutfördes 2026-12-12 med varningsfri Java-kompilering
och 69 godkända Maven-tester. Se
[förvaltningsrapporten](docs/operations/001-maintenance-2026-12-12.md#varningsstädning-2026-12-12).

## Nästa verifierbara fråga

Kan `wrong-content-type` och `unacceptable-accept` i `E001-CON-003` observeras
och bedömas oberoende med de förväntningar som redan anges i
[experimentets scenarioorakel](docs/experiments/001-version-bound-direct-api-flow.md#5-scenario--och-förväntansmatris)
och [Fas 7-planen](docs/experiments/001-version-bound-direct-api-flow-implementation-plan.md#fas-7--extended-efter-core)?

## Avgränsning

- Inventera befintligt OpenAPI-kontrakt, media-type-validering och evidens före
  minsta nödvändiga implementation.
- Behåll core-orakel, kontrakt, tidsgränser och historiska releaseartefakter;
  behandla eventuella core-falsifieringar enligt ursprungliga kriterier.
- Testa negativa fall och positiv återhämtning samt validera säkra
  observationskanaler oberoende. Dokumentera full svit och begränsningar.
- Övriga extended-scenarier, ny infrastruktur och produktionsbeslut ligger
  utanför slicen. JDK-klientens retryevidens gäller endast testade situationer;
  se [retry-researchen](docs/research/008-jdk-httpclient-retry-scope.md).
