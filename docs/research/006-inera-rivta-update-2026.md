# Inera och rivta.se: uppdatering hösten 2026

Status: `research`. Senaste sakgranskning: 2026-12-12.

## Fråga och avgränsning

Vilka offentliga förändringar sedan core closeout påverkar hypotesen om direkt
API-anrop, säkerhet och framtida interoperabilitet? Detta är en riktad kontroll
av Ineras initiativ och rivta.se:s nyhetsarkiv, inte en fullständig kartläggning
av samtliga styrande dokument eller av varje regions lokala krav.

## Kontroll 2026-12-12

En riktad ny kontroll av initiativsidan, introduktionen till samverkansarkitektur
och rivta.se:s nyhetsarkiv fann inga senare ändringsnotiser för dessa källor än
de som redan redovisas nedan. Initiativsidan anger fortfarande uppdateringsdatum
2026-05-22 och arkivets senaste notis är 2026-10-30. Detta är inte bevis för
att annat eller opublicerat material saknas; inga nya projektkrav eller ändrade
scenarioorakel följer av kontrollen.

## Specificerat

- **Inera:** initiativet [Nästa generations infrastruktur för digital samverkan](https://www.inera.se/utveckling/status-aktuella-initiativ/pagaende-utveckling/nasta-generations-samverkansarkitektur-och-infrastruktur/)
  (sidan uppdaterad 2026-05-22) beskriver arbete 2026–2027, samexistens med
  befintliga lösningar, API Management, FHIR-profiler och piloter. Ineras
  [gemensamma färdplan](https://www.inera.se/globalassets/inera/media/dokument/projekt/fardplan/fardplan_inera.pdf)
  anger i den lästa versionen beslutad realisering för infrastruktur 2025–2028.
  Perioderna har olika benämning/räckvidd och går inte utan vidare att likställa.
- **Regionernas arkitekturråd (RAR):** [rivta.se:s nyhet 2026-10-30](https://rivta.se/news.html)
  presenterar Zero Trust API Security som gemensam vägledning för regioner,
  kommuner och leverantörer. [Referensarkitekturen v2.0, 2026-10-26](https://www.rivta.se/documents/ARK_0079/Zero_Trust_API_Security_Reference_Architecture_v2.0.pdf),
  avsnitt 2, 6 och 17, omfattar primärt externt exponerade regionala API:er;
  den är ett måltillstånd, inte en föreskrift om en enda fysisk topologi. Den
  skiljer API Management från runtime-gateway och placerar discovery utanför
  synkront anropsflöde. Dess avsnitt 6.5.3 nekar extern direktåtkomst till
  workloads och anger gateway eller uttryckligen designade servicevägar till
  backend. Avsnitt 8.2/9.1 anger mTLS för sin baseline för extern M2M-patientdata.
  Avsnitt 9.3 behandlar PQC; se [separat research](007-post-quantum-transition.md).
- **Inera/rivta.se:** [nyhetsarkivet](https://rivta.se/news.html) anger 2026-10-19
  att anvisningarna för kryptering och autentisering reviderades 2025 och
  publicerades där 2026. Den 2026-06-08 publicerades Basic Profile 2.1 v3.1,
  Tjänsteplattform v2.1 och en anvisning om refererade bilagor. Dessa avser
  befintliga anvisningar; nyhetsnotiserna fastställer inte nya T2-krav.

## Tolkning

RAR:s gatewayorienterade skydd för externa regionala API:er är relevant
motstående underlag för experimentets direkthypotes. Att discovery ligger
utanför anropsvägen innebär inte att gateway saknas i dataplanet. RAR:s
skyddsmål, logiska gateway och regler mot direkt backendåtkomst kan inte utan
vidare likställas med ett obligatoriskt nationellt centralt hopp; lokal
placering och tillämplighet måste analyseras. Det lokala core-resultatet visar
inte att en produktionslösning uppfyller RAR:s vägledning, inklusive mTLS.

## SKLTP Next-förslag

Behåll direktanrop som falsifierbar hypotes, men jämför i en framtida avgränsad
säkerhetsanalys direkt producentexponering och lokalt gateway-skydd mot RAR:s
in-scope-krav, hotmodell, drift och tillämpningsgränser. Utred faktisk
federationsöverenskommelse och ansvar innan någon konformitet hävdas. Ingen
ändring av avslutade scenarioorakel eller arkitekturbeslut följer automatiskt.

## Öppna frågor och källor

RAR-materialets förankring, tillämpning i en viss upphandling och eventuella
senare revisioner måste verifieras i respektive införande; vägledning är inte i
sig lag. Ineras initiativplan visar inte färdig realisering eller exakt
runtime-topologi. Nyhetsarkivet kan missa opublicerade ändringar. Källorna ovan
är utgivarnas offentliga sidor, lästa 2026-12-04; initiativsidan,
[introduktionen](https://inera.atlassian.net/wiki/spaces/RTA/pages/4152590391/Introduktion+till+samverkansarkitektur)
och nyhetsarkivet kontrollerades igen 2026-12-12; versions-/ändringsdatum anges
vid respektive källa. Historisk T2-grund: [research 001](001-inera-reference-architecture.md).
