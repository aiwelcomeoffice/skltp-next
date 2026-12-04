# Experiment 001 – föreslagen nästa slice: Fas 7 / E001-DPOP-001

Uppdaterad: 2026-12-04. Status: `experimental`; nästa slice ej påbörjad.

**Utgångsläge:** Fas 6 core är `styrkt` inom sitt avgränsade scope. Fas 7:s
`E001-AUTHN-001` har verifierats i lokal syntetisk arbetskopia: nio varianter,
oberoende validerad och läckageskannad evidens samt 64 gröna tester. Se
[arbetsunderlaget](docs/experiments/001-version-bound-direct-api-flow-phase-7-progress.md)
och [PROJECT-STATE.md](PROJECT-STATE.md). Det är ingen ny core-closeout eller
produktionsprofil.

## Nästa verifierbara fråga

Kan de 18 redan specificerade token-/resource-proof- och schemeförväxlings-
varianterna i `E001-DPOP-001` observeras och bedömas oberoende, med korrekta
beslut, säker evidens och positiv återhämtning? Utgå från
[experimentets scenarioorakel](docs/experiments/001-version-bound-direct-api-flow.md#5-scenario--och-förväntansmatris)
och [Fas 7-planen](docs/experiments/001-version-bound-direct-api-flow-implementation-plan.md#fas-7--extended-efter-core).
Kraven och profilerna är syntetiska experimentval, inte Inera-krav.

## Avgränsning

- Inventera befintlig DPoP-kod, variantregister, orakel och evidens innan
  minsta nödvändiga implementation väljs. Återanvänd core OBS-stimulus där lämpligt.
- Behåll core-orakel, kontrakt, tidsgränser och historiska releaseartefakter;
  behandla eventuella core-falsifieringar enligt ursprungliga kriterier.
- Testa positiva, negativa och relevanta felutfall; validera oberoende säkra
  observationskanaler och redovisa full suite och begränsningar.
- Bevara att JDK:s retrybeteende endast är verifierat för testade situationer.
  Se [retry-researchen](docs/research/008-jdk-httpclient-retry-scope.md).
- Övriga extended-scenarier, ny infrastruktur och produktionsbeslut ligger
  utanför slicen. Aktuella Inera-/RAR- och PQC-frågor finns i
  [research 006](docs/research/006-inera-rivta-update-2026.md) och
  [research 007](docs/research/007-post-quantum-transition.md).
