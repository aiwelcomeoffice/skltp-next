# Medietyper på läsoperationen i experiment 001

Status `research`. Senaste sakgranskning och läsdatum för samtliga källor 2026-12-13.

## Fråga

Kan det låsta [OpenAPI-kontraktet 1.0.0](../../experiments/001-version-bound-direct-api-flow/src/main/resources/experiment-001/contracts/read-api-1.0.0.openapi.json)
ensamt styrka båda avslagen i [E001-CON-003](../experiments/001-version-bound-direct-api-flow.md#5-scenario--och-förväntansmatris)?
Frågan uppstod eftersom GET saknar `requestBody` och endast 406 finns bland
de två förväntade felstatusarna.

## Specificerat

- OpenAPI Initiative anger i [OpenAPI Specification 3.1.2, Parameter Object](https://spec.openapis.org/oas/v3.1.2.html#parameter-object)
  (2025-09-19) att en headerparameter med namnet `Accept`, `Content-Type`
  eller `Authorization` ska ignoreras. Den [pinnade versionen](https://spec.openapis.org/oas/v3.1.2.html)
  gäller här även om 3.2-serien finns. [Responses Object](https://spec.openapis.org/oas/v3.1.2.html#responses-object)
  beskriver hur operationens svar knyts till statuskoder.
- IETF, [RFC 9110, HTTP Semantics](https://www.rfc-editor.org/info/rfc9110/)
  (juni 2022, STD 97), [§ 9.3.1](https://www.rfc-editor.org/rfc/rfc9110.html#section-9.3.1),
  ger ingen allmän semantik åt innehåll i GET och avråder normalt klienten
  från att skicka sådant innehåll. [§ 15.5.16](https://www.rfc-editor.org/rfc/rfc9110.html#section-15.5.16)
  beskriver 415 när servern avvisar ett innehållsformat.
  [§ 12.4.1](https://www.rfc-editor.org/rfc/rfc9110.html#section-12.4.1)
  tillåter både att svara 406 och att bortse från en förhandlingspreferens
  när ingen tillgänglig representation passar.

## Tolkning

Experimentets krav på 415 för en ensam header på en kroppslös GET och
kravet på 406 är lokala. En validators hantering av kontraktets
`Accept`-parameter kan inte ensam belägga en portabel förhandlingsregel.
Kontraktet listar 406 med Problem Details. Det saknar 415, `4XX` och
`default`. Ett faktiskt 415 kan därför inte klara kravet på dokumenterad
status i denna release.

## SKLTP Next-förslag

Pröva en enda avvikande header per anrop och kontrollera avslaget separat
från kontraktsvalideringen. Behåll läsoperationen kroppslös. Ett framtida
kontraktsexperiment behöver ta ställning till vilken representation som
ska prövas, om en lokal headerregel behövs och hur svaren ska beskrivas i
en ny version. En ändring i den digestbundna artefakten skulle bryta
spårbarheten till tidigare körningar. Full innehållsförhandling och
tillämpning utanför den syntetiska profilen är öppna frågor.
