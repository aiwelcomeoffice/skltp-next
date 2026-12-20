# Vilka kontraktsversioner kan jämföras först?

Status `research`. Senaste sakgranskning 2026-12-19.

Frågan är vilka konkreta versioner som ger ett avgränsat första test med
två vårdgivare. Urvalet avser tre användande tjänster och kompletterar
[den breda inventeringen](011-rivta-inventory.md). Det avgör ingen
beställningsbarhet eller konformitet.

## Specificerat av Inera

Nedan anges kontraktsversionerna markerade för **nyanslutning** i
respektive tjänstetabell. Streck betyder att tabellen inte anger en sådan
version. Varje kolumn avser sin egen källa, läst 2026-12-19.

- **N** är [Nationell patientöversikt](https://www.inera.se/tjanster/stod-i-teknisk-anslutning/tjanstekontrakt/aktuella-tjanstekontrakt-nationell-patientoversikt/),
  **J** är [1177 journal](https://www.inera.se/tjanster/stod-i-teknisk-anslutning/tjanstekontrakt/aktuella-tjanstekontrakt-1177-journal/)
  och **K** är [Informationsutlämning till kvalitetsregister](https://www.inera.se/tjanster/stod-i-teknisk-anslutning/tjanstekontrakt/aktuella-tjanstekontrakt-informationsutlamning-till-kvalitetsregister/).
  Samtliga tre på inera.se är daterade 2026-05-27.
- **NW** är Ineras [NPÖ-wiki, Aktuella tjänstekontrakt](https://inera.atlassian.net/wiki/spaces/OINPN/pages/538805067),
  ändrad 2026-11-19 enligt sidans metadata. Här används sidans direktlästa
  novembertext. Ett äldre indexerat utdrag visade bland annat 3.0 för
  anteckningar. [1177:s wiki](https://inera.atlassian.net/wiki/spaces/OIJ/pages/538902748)
  (2025-06-11) hänvisar vidare till J.

| Interaktion, granskningsnamn | N | NW | J | K |
|---|---|---|---|---|
| GetCareContacts | 3.0 | 3.0 | 3.0 | 2.0, 3.0 |
| GetDiagnosis | 2.0 | 2.0 | 2.0 | 2.1 |
| GetCarePlans | 2.0 | 2.0 | 2.0 | – |
| GetCareDocumentation | 3.0 | 3.1 | 3.0 | – |
| GetFunctionalStatus | 2.0 | 2.1 | 2.0 | – |
| GetActivities | – | – | – | 1.3 |
| GetObservations | 1.2 | 1.1 | 1.2 | 1.2 |
| GetLaboratoryOrderOutcome | 4.1 | 4.2 | 4.2 | 3.1, 4.1 |
| GetRequestActivities | 2.0 | 2.0 | 2.0 | – |
| GetReferralOutcome¹ | 3.1 | 3.1 | 3.1 | – |
| GetImagingOutcome | 1.0 | 1.0 | 1.0 | – |
| GetVaccinationHistory | 2.0 | 2.0 | 2.0 | – |
| GetMedicationHistory | 2.2 | 2.1 | 2.2 | 2.0 |
| GetAlertInformation² | 2.0, 3.0 | 2.0, 3.0 | 2.0, 3.0 | – |
| GetMaternityMedicalHistory | 2.0 | 2.0 | 2.0 | – |
| GetAccessLogsForPatient¹ | – | – | 2.0 | – |

1. N och J skriver `GetReferralOutome` och J skriver `GetAccessLogForPatient`.
   Namnen i matrisen kommer från filförteckningarna nedan. Motsvarigheten
   måste bekräftas innan automatisk koppling.
2. N och J anger att 3.0 väntar på verifiering vid första kundanslutning.
   NW markerar 3.0 men uppger samtidigt att den inte kan beställas i
   Kundportalen. NW förklarar även att ändringarna i `GetObservations` 1.2
   avser kvalitetsregister och saknar påverkan på NPÖ:s implementation.

Ineras [gemensamma översikt](https://www.inera.se/tjanster/stod-i-teknisk-anslutning/tjanstekontrakt/detaljerad-vy-tjanstekontrakt/)
(2026-05-27) anger exempelvis 3.1 och **4.0** för nyanslutning av
provsvar till kvalitetsregister, medan K anger 3.1 och **4.1**.
Den visar också 2.0 för läkemedel i NPÖ och 1177 utöver 2.2.
En tidigare anslutning är ytterligare ett eget fall. N och J säger nej
till nyanslutning med `GetCareContacts` 2.0, som K fortfarande markerar ja.

## Teknisk jämförelse med rivta-domains

Tabellen visar filnamn i `schemas/interactions`, inte godkända releaser.
Länkarna går till respektive källträd. Datum gäller målcommit för taggen
enligt Bitbucket, inte publiceringsdatum. Samtliga kontroller 2026-12-19.

| Domän under `riv.` | Tagg och datum | Observation i responderfilernas namn |
|---|---|---|
| clinicalprocess.logistics.logistics | [3.0.14](https://bitbucket.org/rivta-domains/riv.clinicalprocess.logistics.logistics/src/3.0.14/schemas/interactions/) 2026-06-10 | Kontakter 3.0 och planer 2.0, samma versionsbeteckningar som i [3.0.13](https://bitbucket.org/rivta-domains/riv.clinicalprocess.logistics.logistics/src/3.0.13/schemas/interactions/) från N/J. |
| clinicalprocess.healthcond.description | [3.0.6](https://bitbucket.org/rivta-domains/riv.clinicalprocess.healthcond.description/src/3.0.6/schemas/interactions/) 2026-06-03 | Diagnos 2.0, anteckning 3.0, funktion och uppmärksamhet 2.0, samma filversioner som i [3.0.5](https://bitbucket.org/rivta-domains/riv.clinicalprocess.healthcond.description/src/3.0.5/schemas/interactions/). Separat tagg `GAI3.0_BETA4` 2026-09-17. |
| clinicalprocess.healthcond.actoutcome | [3.1.10](https://bitbucket.org/rivta-domains/riv.clinicalprocess.healthcond.actoutcome/src/3.1.10/schemas/interactions/) 2026-06-03 och [4.2.4](https://bitbucket.org/rivta-domains/riv.clinicalprocess.healthcond.actoutcome/src/4.2.4/schemas/interactions/) 2026-12-02 | Provsvar 3.1 respektive 4.2, konsultationssvar 3.1 respektive 3.2. Båda har bildsvar 1.0 och mödravård 2.0. |
| clinicalprocess.activityprescription.actoutcome | [2.2.2](https://bitbucket.org/rivta-domains/riv.clinicalprocess.activityprescription.actoutcome/src/2.2.2/schemas/interactions/) 2026-06-10 | Läkemedel 2.2, vaccinationer 2.0. |
| clinicalprocess.healthcond.basic | [1.2.3](https://bitbucket.org/rivta-domains/riv.clinicalprocess.healthcond.basic/src/1.2.3/schemas/interactions/) 2026-05-12 | Observationer 1.2. |
| crm.requeststatus | [2.0.2](https://bitbucket.org/rivta-domains/riv.crm.requeststatus/src/2.0.2/schemas/interactions/) 2026-06-10 | Remisstatus 2.0. |
| clinicalprocess.activity.actions | [1.3.6](https://bitbucket.org/rivta-domains/riv.clinicalprocess.activity.actions/src/1.3.6/schemas/interactions/) 2026-06-10 | Aktiviteter 1.3. |
| informationsecurity.auditing.log | [2.0.8](https://bitbucket.org/rivta-domains/riv.informationsecurity.auditing.log/src/2.0.8/schemas/interactions/) 2024-10-31 | Bland annat `GetAccessLogsForPatient` 2.0 och `StoreLog` 2.0. |

För att upprepa granskningen, utgå från [Bitbucket API 2.0](https://api.bitbucket.org/2.0/repositories/rivta-domains).
Lägg till `/riv.<domän>/refs/tags?pagelen=100` och följ eventuell nästa
sida. Läs `/riv.<domän>/src/<tagg>/schemas/interactions/?max_depth=2&pagelen=100`.
Förväxla inte grenens aktuella innehåll med taggen. Versionsbeteckningen i
filnamnet kan ligga kvar vid en ändring av en tjänsteprofil. TKB, villkor,
testsviter och kodverk återstår att kontrollera för varje verklig mappning.

### Två kontroller på fältnivå

Källorna är [GetCareContacts 3.0](https://api.bitbucket.org/2.0/repositories/rivta-domains/riv.clinicalprocess.logistics.logistics/src/3.0.13/schemas/interactions/GetCareContactsInteraction/GetCareContactsResponder_3.0.xsd)
och [GetDiagnosis 2.0](https://api.bitbucket.org/2.0/repositories/rivta-domains/riv.clinicalprocess.healthcond.description/src/3.0.5/schemas/interactions/GetDiagnosisInteraction/GetDiagnosisResponder_2.0.xsd)
samt de importerade [logistiktyperna](https://api.bitbucket.org/2.0/repositories/rivta-domains/riv.clinicalprocess.logistics.logistics/src/3.0.13/schemas/core_components/clinicalprocess_logistics_logistics_3.0.xsd)
och [beskrivningstyperna](https://api.bitbucket.org/2.0/repositories/rivta-domains/riv.clinicalprocess.healthcond.description/src/3.0.5/schemas/core_components/clinicalprocess_healthcond_description_2.1.xsd).

| Schemat uttrycker | Kontakter | Diagnoser |
|---|---|---|
| Obligatorisk patient, valfritt källsystem, upprepningsbar enhet och kontakt-id i fråga | Ja | Ja |
| Vårdgivarfilter i frågan | 0..många | Saknas i läst frågetyp |
| Period | `datePeriod` 0..1 | `timePeriod` 0..1 |
| Svarsposter | `careContact` 0..många | `diagnosis` 0..många |
| Resultat i svar | `result` 1 | `result` 0..1 |
| `PatientSummaryHeaderType` i respektive kärnschema | `patientId` och `sourceSystemHSAId` krävs, `careContactId` 0..1 | Samma kardinaliteter |

SHA-256 för respektive responderfil var identisk i de två jämförda taggarna
per domän. För kontakter (3.0.13 och 3.0.14) var den
`fb99e0485ff009397434ca825da882aaa90834484d7957b23ca93aa6153a1ab9`,
för diagnoser (3.0.5 och 3.0.6)
`7b8fce5011505d37b0a4889d15998ecb69d7f70d8488902c18e13b4c7dfcede8`.
Även de två direkta importerna per responder hade samma SHA-256-prefix
(14 hextecken) i respektive par. Det avgör inte om hela paketen är likvärdiga.

### Regler som kräver kontraktsbeskrivningen

I [TKB logistik 3.0.13](https://api.bitbucket.org/2.0/repositories/rivta-domains/riv.clinicalprocess.logistics.logistics/src/3.0.13/docs/TKB_clinicalprocess_logistics_logistics.docx)
och [TKB beskrivning 3.0.5](https://api.bitbucket.org/2.0/repositories/rivta-domains/riv.clinicalprocess.healthcond.description/src/3.0.5/docs/TKB_clinicalprocess_healthcond_description.docx)
granskades frågefälten för vårdkontakt respektive diagnos samt avsnitten
om delsvar. Dokumenten lästes i minnet. SHA-256 börjar med
`6c11a4880311` respektive `4a2b37074f9c`.

- **Båda** kräver källsystem i frågan när kontakt-id anges. Den
  enkla kardinaliteten 0..1 i XSD räcker alltså inte för validering.
  Diagnosbeskrivningen anger i detta felfall enbart resultat med
  `ERROR` och `INVALID_REQUEST`.
- **Kontakter** använder överlapp med ett intervall bildat av
  `authorTime` och kontaktens start och slut. Det finns särskilda fall
  när ena gränsen saknas. Sökningens kontakt-id avser dokument-id i
  kontaktsvarets huvud.
- **Diagnoser** använder träff på någon av `authorTime`, `signatureTime`
  och `diagnosisTime` jämförda som datum. Ett intervall mellan dessa
  tidpunkter kan överlappa frågan utan att någon tidpunkt träffar.
- **Båda** medger tidsavgränsade delsvar när perioden utelämnats under
  angivna villkor för svarstid. Att en äldre post saknas i ett sådant
  svar kan inte tolkas som att posten aldrig har funnits.

[TKB logistik 3.0.14](https://api.bitbucket.org/2.0/repositories/rivta-domains/riv.clinicalprocess.logistics.logistics/src/3.0.14/docs/TKB_clinicalprocess_logistics_logistics.docx)
gav samma hashprefix och samma kontrollerade sökvillkor som 3.0.13.
För diagnoser gäller genomgången av TKB endast 3.0.5. Jämförelsen med
3.0.6 hindrades av HTTP 429 och sedan timeout. Schemajämförelsen ovan
kunde däremot slutföras.

Ineras [Kompletterande information till GCC](https://inera.atlassian.net/wiki/spaces/OINPN/pages/3052831463)
(2025-11-20) anger olika versioner av `Kv_vårdkontakttyp` för NPÖ,
v1.0 för kontaktkontrakt 2 och v5.1 för 3. Även status behöver hanteras
separat från typ. Samtliga källor i avsnittet lästa 2026-12-19.

## Tolkning

Kontakter 3.0 har bredast samsyn i urvalet. Diagnos 2.0 ger ett tidigt
test av valfria länkar och skilda svarsregler. Ett tomt svar, en saknad
resultatstruktur, ett nekat anrop och ett fel hos källan behöver egna
testfall. Ett filter på enhet bevisar ingen behörighet. Ett filter som
saknas i en profil kan inte tyst ignoreras i en översättning.

## SKLTP Next-förslag

- Lås **jämförelsen** för B1 till kontakt 3.0 i domän 3.0.13 och diagnos
  2.0 i 3.0.5, med de nyare taggarna som kontroller. Avgränsa till
  NPÖ/1177-behov. K:s diagnos 2.1 behöver egen analys.
- Pröva först en producentägd kontaktlista per patient och period. Lägg
  därefter till diagnoser med och utan länk. Testa om samma kontakt-id i
  skilda källsystem felaktigt kopplar samman uppgifter. Valfrihet i schema
  kan begränsas av verksamhetsregler.
- Avvakta versionsval för övriga avvikelser tills aktuell release,
  tjänsteöverenskommelse och tillhörande exempel kan jämföras. Prioritera
  jämförelsen av tidsgränser, makulering, synlighet och felkoder mot
  senare TKB och testsviter. [Experiment 003](../experiments/003-synthetic-care.md)
  prövar bara lokala dataegenskaper.
