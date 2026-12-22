# Nästa uppgift – tidsurval för vårdkontakter och diagnoser

Uppdaterad 2026-12-22. Status `proposal`.

[Steg 3a](DEVELOPMENT-PLAN.md#3-pröva-första-vårdflödet-från-början-till-slut)
utgår från [Experiment 003 med verifierade testpersoner](docs/experiments/003-verified-test-persons.md)
och [registret](docs/experiments/004-contract-register.md). Jämför
`tpdb-49` (kontakter 3.0) och `tpdb-36` (diagnoser 2.0) för NPÖ och
1177 journal enligt [versionsstudien](docs/research/012-rivta-versions.md).

## Nästa verifierbara fråga

Kan en producent bevara en pågående kontakt som överlappar sökperioden
men utelämna en diagnos med enskilda tidpunkter på var sin sida om den?

1. Behåll de två lokala databaserna och bindningarna till Skatteverkets
   testpersoner. Skriv förväntade svar före frågekoden. Ange tidszon,
   gränsdatum och antaganden om saknade tider.
2. Pröva överlapp, öppen kontakt, träff enbart vid signering, två
   tidpunkter på var sin sida, tomt resultat och ofullständigt svar.
   Kontrollera att avslag sker före journalläsning.
3. Kör befintliga och nya fall från tomt läge utan nät. Redovisa varje
   förenkling och koppla resultaten till rätt rad och profil. Håll isär
   lokala dataegenskaper och full kontraktstäckning.

Ingen extern tjänst, inga nya personroller och ingen ändring av Experiment
001 eller 002 behövs för detta prov.
