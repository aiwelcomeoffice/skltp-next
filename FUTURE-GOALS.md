# Framtidsmål för SKLTP Next

Uppdaterad 2026-12-22. Projektets inriktning gäller tills vidare.
[Utvecklingsplanen](DEVELOPMENT-PLAN.md) har status `proposal`.

## Vad ska vi kunna göra?

En utvecklare ska kunna bygga, starta, testa och återställa en komplett
syntetisk integrationsmiljö i det här repot på en enda utvecklarmaskin.
För varje kontrakt ska det gå att följa ett verksamhetsbehov från källa
och version till lokalt scenario, förväntat svar och uppmätt resultat.
Det ska också gå att köra hela sviten och se exakt vad som återstår.

SKLTP Next är ett privatfinansierat open source-projekt. Vi har ingen
tillgång till andra miljöer och inga verksamhetsavtal för riktiga API:er.
Det lokala målet ska gå att nå utan kund, partner, externa konton, bokade
testpersoner, betaltjänster eller driftinfrastruktur hos någon annan.

## Ramar för allt kommande arbete

1. **Simulera hela kedjan lokalt.** Bygg konsumenter, producenter, egna
   REST/OpenAPI-kontrakt, testdata, scenarier och kontroller i repot.
   Simulera även katalog, organisationer, identitet, tillit, åtkomst,
   audit och fel hos beroenden. Använd separata lokala processer när
   processgränsen är det vi behöver pröva. Kör tester utan extern trafik.
2. **Använd bara Skatteverkets testpersoner.** Varje person i en ny
   simulering måste kunna knytas till ett verifierat testnummer i
   Skatteverkets publicerade testdata. Det gäller även personal, barn,
   närstående och ombud. Ett alias är en lokal nyckel. System, enheter och
   organisationer har egna syntetiska identifierare.
3. **Skapa alla övriga uppgifter själva.** Relationer, roller, beslut,
   journalhändelser, bokningar, dokument och kvittenser är påhittade.
   Använd aldrig verkliga personuppgifter, journalutdrag, kopierade
   produktionsmeddelanden eller hemligheter. Håll nummer och kopplingar
   utanför Git, loggar, spår, felutskrifter och publicerad evidens.
4. **Omfatta alla kontrakt.** Följ varje inventerad rad, även äldre,
   svåridentifierade och överlappande kontrakt. Lägg till fynd utanför
   första uttaget. Dokumentera luckor och blockeringar tills de är lösta.
   Prioriteringsordningen styr när vi tar oss an ett kontrakt.
5. **Bevara arkitekturhypotesen.** Pröva direktanrop efter discovery,
   etablerad tillit och OAuth M2M med beslut hos producenten. Använd
   RIVTA som källa till behov, versioner och jämförelsefall. Håll SOAP,
   RIVTA och VP utanför kärnan. Ett lokalt experiment avgör inget
   permanent teknikval.

## Vad innebär en godkänd testperson?

**Specificerat av Skatteverket.** Myndigheten beskriver hur dess
testpersonnummer spärras från verklig tilldelning och får användas för
test även av privatpersoner. Den länkar till separata öppna data för
testpersonnummer och testsamordningsnummer. Se Skatteverkets
[Testpersonnummer som öppen data](https://www.skatteverket.se/omoss/digitalasamarbeten/omvaraoppnadata/testpersonnummersomoppendata.4.5b35a6251761e6914202df9.html),
läst 2026-12-22, revisionsdatum ej angivet.

**Projektets regel.** Kräv exakt medlemskap i en granskad, versionslåst
utgåva från Skatteverket. Börja med testpersonnummer. För ett kontrakt som
kräver samordningsnummer får bara Skatteverkets testsamordningsnummer
användas, efter separat kontroll av typ och källa. Saknas säkert underlag
stoppas det berörda fallet. Varken kontrollsiffra, testflagga, en annan
utgivares lista eller ett lokalt alias räcker. Generera inga egna nummer.
Skatteverket tillhandahåller numren. Projektet ansvarar för scenarierna.

Offentliga källor och byggberoenden får hämtas separat och granskas
före körning. Testmiljön får aldrig fråga en extern tjänst om en person
eller skicka testdata utanför utvecklarmaskinen. Se
[källstudien och kända avvikelser](docs/research/013-synthetic-care-data.md)
och [planens kontroller](DEVELOPMENT-PLAN.md#1-verifiera-testpersoner).

## När har vi nått målet?

- En ren lokal installation med dokumenterade förberedelser kan köra
  ett fall, en kontraktsversion eller hela sviten utan externa anrop.
  Två körningar från tomt läge ger samma sakresultat.
- Alla rader i en daterad inventering är utredda. Varje unik
  kontraktsversion och tjänsteprofil har egna verifierade beteenden
  eller en belagd koppling till samma testfall. Inga olösta luckor
  räknas som täckning. [Planen](DEVELOPMENT-PLAN.md) anger hur vi mäter.
- Konsumenten kan hitta och anropa flera producenter, tolka delsvar och
  hantera avbrott. Varje producent skyddar sina data. Även skrivningar,
  kvittenser och återställning prövas där kontraktet kräver det.
- En granskare kan återskapa utfallet och se vad jämförelsen förlorar
  utan att få tillgång till nummer, journalinnehåll eller nycklar.

## Gräns mot verklig integration

En godkänd svit visar lokal simulering inom angivna versioner. Extern
konformitet, klinisk riktighet och produktionsduglighet kräver annan
evidens. Anslutning till en extern testmiljö eller ett verkligt API kräver
ett separat framtida uppdrag med avtal, behörigheter, ansvar och uttryckligt
beslut. Det finns ingen planerad automatisk övergång eller vidarebefordran
av lokala data.
