# Nästa experimentförslag – verifierade testpersoner i Experiment 003

Uppdaterad 2026-12-22. Status `proposal`.

[Framtidsmålen](FUTURE-GOALS.md) kräver att varje simulerad person kan
verifieras mot Skatteverkets testdata. [Experiment 003](docs/experiments/003-synthetic-care.md)
har tre lokala patientalias och två minnesdatabaser. De sex tidigare
testerna visar ingen sådan koppling.

## Nästa verifierbara fråga

Kan vi binda de tre aliasen till tre olika testpersoner ur en granskad
Skatteverksutgåva, reproducera urvalet utan nät och stoppa ett felaktigt
urval innan någon journaldata läses eller skapas?

Följ [steg 1 i utvecklingsplanen](DEVELOPMENT-PLAN.md#1-verifiera-testpersoner).

1. Granska en avgränsad källa för testpersonnummer med stöd av
   [testdatastudien](docs/research/013-synthetic-care-data.md). Dokumentera
   manifest, fasta urvalsregler och separat lokal förberedelse.
2. Skriv förväntade utfall före implementationen. Verifiera källfil och
   medlemskap lokalt och bind alias i minnet före databasbygge. Testa
   otillräckligt urval, saknad eller ändrad fil, otillåten post, fel typ,
   saknad koppling och dubbel tilldelning.
3. Kör de sex kontrollerna med verifierade bindningar och de nya fallen
   två gånger från tomt läge. Kontrollera städning vid fel och att inga
   nummer eller kopplingar syns i Git, utdata eller evidens. Dokumentera
   kommandon, resultat och begränsningar.

Ingen extern testtjänst, inga egna nummer eller verkliga personuppgifter.
Ändra inte Experiment 001 och 002. När underlag saknas ska berört fall
rapporteras som blockerat. Alias utan bindning får aldrig ge godkänd
personkontroll.
