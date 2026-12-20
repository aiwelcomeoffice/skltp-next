# Testpersoner och syntetiska vårddatabaser

Status `research`. Senaste sakgranskning 2026-12-19.

## Fråga och avgränsning

Hur bygger vi återställbara data för [de första kontrakten](012-rivta-versions.md)
och vad kan Skatteverket respektive Inera tillföra? Syftet är att hitta fel
i urval, kopplingar och åtkomst. Populationen behöver inte återspegla svensk
sjuklighet. Ingen träning på journaler, ingen produktionsvalidering och ingen
extern testanslutning ingår.

## Specificerat

### Skatteverket tillhandahåller nummer

[Skatteverket, Testpersonnummer som öppen data](https://www.skatteverket.se/omoss/digitalasamarbeten/omvaraoppnadata/testpersonnummersomoppendata.4.5b35a6251761e6914202df9.html)
anger att testpersonnummer är spärrade från verklig tilldelning, får användas
av alla för test och fylls på i december. Sidan uppskattar mängden till
cirka 40 000 testpersonnummer och 2 000 testsamordningsnummer. För
[samordningsnummer](https://www.skatteverket.se/privat/folkbokforing/personnummerochsamordningsnummer/samordningsnummer.4.5c281c7015abecc2e201130b.html)
anger Skatteverket att dagdelen ökas med 60. Båda sidorna lästa 2026-12-19,
inget säkert revisionsdatum identifierat.

Via Skatteverkets utvecklarportal finns [testpersonnummer](https://www7.skatteverket.se/portal/apier-och-oppna-data/utvecklarportalen/oppetdata/Test%C2%AD%C2%ADpersonnummer)
och [testsamordningsnummer](https://www7.skatteverket.se/portal/apier-och-oppna-data/utvecklarportalen/oppetdata/Test%C2%AD%C2%ADsamordningsnummer).
Portalen kräver JavaScript. Den offentliga katalogens maskinläsbara metadata
ger följande uppgifter, lästa 2026-12-19.

| Skatteverket, EntryScape | CSV-distribution | Senast ändrad enligt distributionen |
|---|---|---|
| [Testpersonnummer, dataset 147](https://skatteverket.entryscape.net/store/9/metadata/147) | [150](https://skatteverket.entryscape.net/store/9/metadata/150), CC0 1.0, endast test | 2026-12-08 |
| [Testsamordningsnummer, dataset 153](https://skatteverket.entryscape.net/store/9/metadata/153) | [155](https://skatteverket.entryscape.net/store/9/metadata/155), CC0 1.0, endast test | 2025-12-12 |

Båda datasetens utgivningsdatum är 2017-02-07. Beskrivningarna slutar vid
2025, medan CSV-listorna också innehöll filer märkta 2027 respektive 2026.
Använd distributionsmetadata och faktiskt filinnehåll vid urval.

### Inera skiljer på identitet, bokning och journaldata

- [Personuppgiftstjänsten, Testpersoner](https://inera.atlassian.net/wiki/spaces/PU/pages/3353215541)
  (2026-05-12) skiljer NTjP QA från validering i produktion. PU anger att
  testidentiteter ska vara godkända av Skatteverket. Andras bokade poster
  kan ändras av bokande organisation. Skrivning kräver egen bokning och
  kontrollen ligger enligt PU på anslutande part. En testindikator ensam
  avgör inte om en identitet är tillåten.
- [ITU, Nationella testpersoner](https://inera.atlassian.net/wiki/spaces/NoWi/pages/5626855612)
  (2026-12-09) har fördefinierade fall, bland annat relationer och skyddad
  folkbokföring. De får användas för sökning och läsning utan bokning.
  ITU nämner ett undantag för att lägga till kontaktuppgifter vid
  `Testperson=nej`. PU:s generella skrivregel ovan är striktare.
- [ITU, Boka testpersoner eller beställa SITHS testkort](https://inera.atlassian.net/wiki/spaces/NoWi/pages/5626855614)
  (2026-10-14) beskriver hur bokning görs och skiljer testinvånare från
  testpersonal. [Testpersonbokaren](https://testpersonbokaren.itu-mks.inera.se/ext/)
  är en hänvisning för en framtida anslutning. Ingen bokning har gjorts.
- [ITU, NPÖ i Öppen testmiljö](https://inera.atlassian.net/wiki/spaces/OTI/pages/5628526614/NP)
  (2023-09-15) placerar fiktiv journalinformation hos det testade systemet
  och beskriver producentanslutning samt uppdatering av Engagemangsindex.
  Detta är en äldre miljöspecifik anvisning. Bekräfta dagens anslutningskrav
  innan ett externt test planeras.

Ineras sidor lästes 2026-12-19. De angivna ändringsdatumen kommer från
sidmetadata. Inga personlistor, kort eller konton behövdes i experimentet.

## Verifierad mätning av CSV-filerna

[Kontrollprogrammet](checks/test_numbers.py) läste samtliga 24 respektive 8
CSV-resurser i ovanstående distributioner direkt i minnet. Varje fil hade en
kolumn med tolv siffror per rad efter rubriken. Dubbletter räknas inom
respektive typ. Bland unika värden kontrolleras först kontrollsiffra, sedan
kalenderdatum och sist om det tolkade datumet ligger efter **2026-12-19**.

| Mätning 2026-12-19 | Testpersonnummer | Testsamordningsnummer |
|---|---:|---:|
| Rader utan rubrik | 44 622 | 4 088 |
| Överskjutande dubbletter | 956 | 0 |
| Unika strängar | 43 666 | 4 088 |
| Underkänd kontrollsiffra | 0 | 0 |
| Datum kan inte tolkas enligt testregeln | 0 | 192 |
| Tolkat datum efter referensdagen | 751 | 24 |
| Kvar efter dessa lokala filter | **42 915** | **3 872** |

- Resurserna [1943](https://skatteverket.entryscape.net/store/9/metadata/1943)
  och [2627](https://skatteverket.entryscape.net/store/9/metadata/2627)
  är båda märkta 1925–1949. En separat mängdjämförelse gav 958 respektive
  956 värden med 956 gemensamma. Det är oklart om någon fil ersätter
  den andra. De två avvikande värdena bör avvakta besked innan användning.
- Alla 192 datumavvikelser kom från [resurs 2456](https://skatteverket.entryscape.net/store/9/metadata/2456).
  För 41 var dagdelen högst 60. För övriga 151 blev datumet ändå ogiltigt.
  Avvikelsen gäller vår regel. Orsaken och eventuell avsikt att täcka
  negativa testfall är okända. Korrigera eller byt aldrig typ automatiskt.
- Kontrollsiffran prövades med modulus 10 på de tio sista siffrorna,
  med stöd i [SCB, Personnummer, avsnitt 1.4.3](https://www.scb.se/contentassets/8d9d985ca9c84c6e8d879cc89a8ae479/ov9999_2016a01_br_be96br1601.pdf#page=12)
  (2016, läst 2026-12-19). För samordningsnummer drogs 60 av enbart vid
  datumtolkningen. Testet avser tekniskt format. Varken kontrollsiffra,
  datum eller summerad kandidatvolym bevisar bokning, lämplig ålder eller
  att ett visst nummer finns i en viss tjänst.

Kör från reporoten med Python 3.12 och nätåtkomst.

```sh
python3 docs/research/checks/test_numbers.py
```

Resurs-id:n är låsta till avläsningen. Programmet hämtar bara dessa öppna
filer, skriver endast summeringar och jämför SHA-256 över råfilerna
sammanfogade i angiven ordning per typ. Ny fil i katalogen upptäcks först
vid ny granskning av metadata 150 och 155. Ändrat innehåll i befintlig fil
ger fel. Inga nummerlistor har sparats. Mätningen avser CSV och behöver
inte överensstämma med Excel eller API.

## Tolkning

Skatteverkets filer kan lösa format- och urvalsfrågan. En vårdhistorik,
patientrelation, behörig personal och åtkomstbeslut måste konstrueras
separat. Ett öppet testnummer ger ingen rätt att ändra en gemensam
testpost. För delad testmiljö föreslås endast läsning av nationella
testpersoner, även i det oklara kontaktuppgiftsfallet.

## SKLTP Next-förslag

### Tre nivåer

1. **Lokalt och CI.** Kör utan nät med fasta alias och egna testkoder.
   Återskapa en databas per producent och körning. Det ger små, granskbara
   svar och gör fel reproducerbara. [Experiment 003](../experiments/003-synthetic-care.md)
   är ett fungerande exempel.
2. **Lokalt formatprov.** Om en gräns verkligen behöver svensk identifierare,
   välj ett fåtal ur kontrollerad distribution i separat steg. Kontrollera
   källans hash, typ, medlemskap i listan, dubbletter, datum, kontrollsiffra
   och ålder vid händelsen. Fördela utan återläggning i fast ordning per
   typ och åldersgrupp. Avbryt om gruppen inte räcker. Generera inga egna
   nummer med giltig kontrollsiffra. Koppla alias till nummer endast i en
   tillfällig tabell vid testgränsen. Radera den vid avslut eller fel.
3. **Delad QA.** Kontrollera aktuell tjänsteanvisning, anslutning, ägare,
   miljö, roll, bokning och återställningsrutin innan ett scenario aktiveras.
   Kräv explicit tillåten testdestination och stoppa vid okänd miljö.
   Ett privat lokalt urval ska aldrig skickas automatiskt till QA eller
   produktion. Håll personalens identitet skild från patient och system.

### Så byggs vårddatabaserna

| Ordning | Data hos respektive producent | Kontroll före nästa steg |
|---|---|---|
| 1 | Versionssatt scenario med fast referensdag, producent, enhet, källsystem och lokala patientalias. | Skapa från tomt läge. Samma alias kan behöva separat lokal nyckel hos varje producent. |
| 2 | Kontakter med start, eventuellt slut, registreringstid, typ och status. | Pröva samtidiga, pågående och framtida kontakter. Samma lokala id ska kunna finnas i andra källsystem. |
| 3 | Diagnoser med egen identitet, kodsystem och valfri kontaktreferens. | Ingen koppling över patient-, källsystems- eller producentgräns. Bevara fristående diagnos. |
| 4 | Senare batcher med planer, åtgärder, observationer, ordinationer och svar. | Separera händelsetid och registrering. Kontrollera enheter, ändringar, makulering och referenser. Ingen fri journaltext från verkliga system. |
| 5 | Separata scenarioregler för roll, åtkomst, spärr, samtycke, synlighet och ombud. | Neka före läsning vid otillräckligt underlag. Pröva också en tom tillåten läsning. Personalens och invånarens vyer behöver skilda förväntningar. |
| 6 | Förväntade svar definierade oberoende av frågekoden. | Kontrollera antal och exakt innehåll i minnet. Publicera bara scenario-id, utfall, antal och regelversion. Rulla tillbaka felaktig inläsning och kasta databaserna. |

För större volymer är [Synthea](https://github.com/synthetichealth/synthea)
ett jämförelsealternativ. Projektet beskriver seed, CSV och FHIR-export
och demografiska standarddata från Massachusetts. [Utgåva v4.0.0](https://github.com/synthetichealth/synthea/releases/tag/v4.0.0)
är daterad 2026-03-05. [Releaselistan](https://api.github.com/repos/synthetichealth/synthea/releases?per_page=6)
visade också en rörlig `master-branch-latest` (Synthetic Health, läst
2026-12-19). En sådan simulator kan ge längre förlopp men kräver lokal
mappning och granskning av bland annat kodverk, organisationer och demografi.
Pröva i så fall en låst utgåva, moduler, seed och slutdatum, importera
bara godkända fält och jämför två körningar mot handskrivna fall. Synthea
har inte körts. Kopior av verkliga journaler saknar motiv för dessa tester.

Kvar att pröva är framför allt regelriktig tidsavgränsning och åtkomst
för flera producenter, svensk kodverksmappning, ansvar för varje extern
testidentitet och hur klinisk rimlighet ska valideras för större mängder.
