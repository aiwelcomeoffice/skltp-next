# Postkvantkryptografi: övergång och konsekvenser för experimentet

Status: `research`. Senaste sakgranskning: 2026-12-04.

## Fråga och avgränsning

Vad rekommenderar aktuella svenska primärkällor och RAR för övergången, och
vad innebär det för ett syntetiskt experiment respektive ett framtida system
som kan hantera långlivat skyddsvärd information? Ingen algoritm, produkt,
tidsfrist för detta projekt eller produktionsprofil beslutas här.

## Specificerat

- **Svenska Nationellt cybersäkerhetscenter (NCSC):** [nationella rekommendationer 2026](https://www.ncsc.se/siteassets/publikationer/nationella-rekommendationer-for-overgangen-till-kvantsaker-kryptografi-2026_tga.pdf),
  särskilt tidslinjen på s. 6, rekommenderar att övergång för högriskfall,
  exempelvis hälsodata, är klar vid slutet av 2030 och för övriga fall vid
  slutet av 2035. Ansvar på ledningsnivå, inventering och samordning behövs
  tidigt. Alla befintliga kryptografiska algoritmer behöver inte bytas.
  Vägledningen omfattar inte signalskydd enligt säkerhetsskyddslagen.
- **NCSC:** i [nyheten 2026-12-03](https://www.ncsc.se/sv/aktuellt/oka-takten-i-overgangen-till-kvantsaker-kryptografi/)
  står rekommendationerna fast, men verksamheter uppmanas accelerera säkert.
  NCSC nämner bibliotek och TLS 1.3 som möjliga uppdateringsvägar. Det anger
  inte att enbart TLS 1.3 ger postkvantskydd.
- **RAR:** [Zero Trust API Security v2.0, 2026-10-26](https://www.rivta.se/documents/ARK_0079/Zero_Trust_API_Security_Reference_Architecture_v2.0.pdf),
  avsnitt 9.3, anger för sin referensarkitekturs scope ägd kryptoinventering,
  riskbedömning och styrd migrering. Den skiljer nyckeletablering från
  signaturer och anger interoperabilitet, nedgraderingsskydd, partnerstöd och
  livscykel som delar av beredskapen. TLS-version ensam bevisar inte PQC.
  Dokumentet anger att EU:s vägledning inte i sig är en reglering som ålägger
  varje regionalt API en viss algoritm eller tidsfrist.
- **EU-kommissionen:** [rekommendation (EU) 2024/1101, 2024-04-11](https://eur-lex.europa.eu/legal-content/SV/TXT/?uri=CELEX%3A32024H1101)
  uppmanar till en samordnad övergång; den är en rekommendation, inte ett
  bevis på att en viss lösning uppfyller tillämplig lag eller avtal.

## Tolkning

Lång konfidentialitet kan hotas genom att krypterad trafik samlas in idag och
försöker dekrypteras senare. Transportens nyckeletablering och autentiseringens
signaturer har olika hot, beroenden och migrationsvägar; ett nytt TLS-nyckelutbyte
bevisar inte att certifikat, JWT, DPoP, metadata eller lagrade signaturer är
postkvantsäkra. Migrering och interoperabilitet behöver provas med motparter;
konfigurerade algoritmer är inte nödvändigtvis desamma som de förhandlade.
Rekommendationernas måldatum är inte här klassificerade som självständiga
lagstadgade deadlines.

## SKLTP Next-förslag

Inför framtida produktionsnära arbete: inventera kryptografisk funktion,
skyddslivslängd, klient/server, TLS-terminering, bibliotek, certifikatkedja,
JWT/DPoP, metadata, ägare och leverantörsberoenden utan hemligheter eller
payloads; prioritera långlivad hälsodata. Undersök ett separat, avgränsat
experiment för standardiserad och granskad hybrid nyckeletablering med
förhandlat utfall, inkompatibel motpart, nedgraderingsskydd och återställning;
utred signaturer separat. Specificera acceptanskriterier före val av profil.
Varken en egen hybridkonstruktion eller byte av experimentets pinnade beroenden
följer av detta förslag.

## Osäkerheter och konsekvenser

Inga uppgifter visar att experiment 001 har PQC-skydd eller produktions-PKI.
Dess syntetiska data och tidigare evidens ändras inte av nya rekommendationer.
Exakta profiler, biblioteksversioner, kompatibilitet, tidsplan och eventuella
juridiska/avtalsbundna skyldigheter kräver separat verifiering för faktisk
användning. Samtliga källor ovan är offentliga primärkällor, lästa 2026-12-04;
publikationsdatum och version framgår vid respektive källa.
