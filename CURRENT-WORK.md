# Nästa experimentförslag – tidsurval för kontakter och diagnoser

Uppdaterad 2026-12-19. Status `proposal`.

[Inventeringen](docs/research/011-rivta-inventory.md) föreslår B0 och B1.
[Experiment 003](docs/experiments/003-synthetic-care.md) visade att två
producenter kan återanvända lokala id:n i ett litet databasprov. Den enkla
dagsökningen täcker bara en del av [de granskade urvalsreglerna](docs/research/012-rivta-versions.md).

## Nästa verifierbara fråga

Kan en producent bevara en pågående vårdkontakt som överlappar sökperioden
och samtidigt utelämna en diagnos vars enskilda tidpunkter alla ligger
utanför perioden, även när de ligger på var sin sida om den?

1. Utgå från två separata minnesdatabaser och [lokala alias](docs/research/013-synthetic-care-data.md).
   Behåll nuvarande testfall som kontroll. Formulera förväntade svar före
   frågekoden och ange antaganden om tidszon och gränsdatum.
2. Pröva överlapp, öppen kontakt, träff enbart vid signering, två
   tidpunkter på var sin sida, tomt resultat och ofullständigt svar.
   Kontrollera att en nekad sökning inte läser journaldata.
3. Redovisa varje förlust vid förenkling och om det finns underlag för
   ett separat REST/OpenAPI-försök för vårdkontakter.

Behåll försöket lokalt utan externa testidentiteter, verkliga journaler,
RIVTA i kärnan eller ändring av Experiment 001 och 002.
