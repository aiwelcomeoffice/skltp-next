# Experiment 001 – Fas 7, samlad verifiering av extended

Status `experimental`. Verifierad lokalt 2026-12-14 i en arbetskopia
med basrevision `ead7c4a` och lokala ändringar (`dirty: true`).

## Fråga och utfall

Kan [de fem extended-scenarierna](001-version-bound-direct-api-flow.md#5-scenario--och-förväntansmatris)
köras tillsammans med rätt release, eget privat tillstånd och separat
omvalidering för varje scenario? En saknad, dubblerad eller felaktig variant,
fel källkörning, läckageträff eller utebliven städning ska hindra godkännande.
Den äldre kontraktsversionen ska fortfarande underkänna 415.

**Ja, i den lokala körningen [phase7-extended-20261214](evidence/001-phase-7/phase7-extended-20261214.json).**
Alla 35 varianter klarade både körning och omvalidering. Svitens exitkod
var 0. Tabellen länkar till de tidigare delrapporterna för respektive orakel.

| Scenario | Release | Godkända varianter | Kanalobservationer | Träffar |
|---|---|---:|---:|---:|
| [AUTHN-001](001-version-bound-direct-api-flow-phase-7-progress.md) | 1.0.0 | 9/9 | 198 | 0 |
| [DPOP-001](001-version-bound-direct-api-flow-phase-7-dpop-report.md) | 1.0.0 | 18/18 | 396 | 0 |
| [CON-003](001-version-bound-direct-api-flow-phase-7-media-report.md) | 1.0.1 | 2/2 | 10 | 0 |
| [OBS-003](001-version-bound-direct-api-flow-phase-7-trace-report.md) | 1.0.0 | 4/4 | 9 | 0 |
| [OBS-004](001-version-bound-direct-api-flow-phase-7-separation-report.md) | 1.0.0 | 2/2 | 10 | 0 |
| **Summa** | | **35/35** | **623** | **0** |

En sjätte miljö körde CON-003 i 1.0.0 som separat negativ kontroll.
Producenten nekade före läsningen med rätt felkropp. Både provider- och
consumer-valideringen underkände odokumenterad HTTP 415. HTTP 406 och
båda återhämtningarna godkändes. Båda kommandona gav väntad exit 1.
Kontrollen gav ytterligare tio kanalobservationer utan träff.

## Utförande och reproduktion

Följ [körinstruktionen](../../experiments/001-version-bound-direct-api-flow/README.md#kör-hela-fas-7)
med Temurin 25.0.5.1+2 och Maven 3.10.3. Den paketerade CLI:n kördes med
`run-suite --class extended --run-id phase7-extended-20261214` och de tre
dokumenterade JVM-flaggorna. Parameterversionen var genomgående 1.0.0.

1. [Köraren](../../experiments/001-version-bound-direct-api-flow/src/main/java/se/skltpnext/experiment001/cli/ExtendedSuite.java)
   använde en gemensam klient-JVM och startade en egen server-JVM per miljö.
   Alla sex klarade release-, kontrakts-, verktygs- och readinesskontroller.
   De lokala publika fingeravtrycken visade sex olika test-CA och 24 olika
   nycklar för de fyra JOSE-rollerna. Ingen privat katalog fanns kvar efter stopp.
2. Varje scenario använde befintliga kör- och valideringskommandon. Den
   separata valideringen läste observationerna och skannade på nytt medan
   de privata registren fanns kvar. Köraren inväntade serverprocessens avslut
   före städning. OBS-004 använde den avslutade OBS-003-körningens rapport,
   span och auditposter. Båda varianterna gav 200, 200 och 403 i den ordningen.
3. [Sammanställningen](../../experiments/001-version-bound-direct-api-flow/src/main/java/se/skltpnext/experiment001/evidence/ExtendedSuiteEvidence.java)
   kontrollerade variantmängder, körnings-id, utfall och kopplingen till
   källrapportens SHA-256. Efter varje steg ersattes delrapporten atomiskt.
   En separat jämförelse mot specifikationens tabell bekräftade exakt samma
   35 scenario-/variantpar. Alla exporterade kanalchecksummor kontrollerades
   mot de lokala filerna.

## Felkontroller

- [Avbrottsprovet](evidence/001-phase-7/phase7-interrupt-20261214.json)
  på en tidigare arbetsversion samma dag skickade SIGTERM till köraren när
  DPoP-servern hade skrivit sin miljöfil. Processen avslutades med 143.
  Delrapporten behöll 9 godkända AUTHN-varianter, DPoP och hela sviten
  fick `inconclusive` och båda privata katalogerna var borttagna.
- Vid [upprepning med slutbygget](evidence/001-phase-7/phase7-stop-20261214.json)
  hade DPoP hunnit förbi startkontrollen när signalen hanterades. Köraren
  slutförde därför DPoP och dess omvalidering före stopp. Exit blev 143,
  rapporten visade 27/35 och `inconclusive`. Båda privata katalogerna var
  borttagna. Antalet bevarade resultat beror alltså på när signalen hanteras.
- Ett nytt försök med samma id som den fullständiga körningen gav exit 70.
  SHA-256 för den godkända rapporten var oförändrad.
- [Resultattesterna](../../experiments/001-version-bound-direct-api-flow/src/test/java/se/skltpnext/experiment001/evidence/ExtendedSuiteEvidenceTest.java)
  omfattar ofullständiga resultat, ersatta varianter, dubbla scenarier och
  JSON-nycklar, främmande körningar, fel release, läckageträff och felaktig
  negativ kontroll. [CLI-testerna](../../experiments/001-version-bound-direct-api-flow/src/test/java/se/skltpnext/experiment001/cli/ExtendedSuiteTest.java)
  avvisar blandade kommandon och ogiltiga id:n.

`./mvnw -B -ntp clean verify` gav 82 godkända tester utan fel eller
överhoppade fall. Där ingick [hela core-flödet med 66 kombinationer](../../experiments/001-version-bound-direct-api-flow/src/test/java/se/skltpnext/experiment001/scenario/Phase5ScenarioIntegrationTest.java).
Alla 101 Java-filer klarade `javac --release 25 -Xlint:all -Werror`.

## Bevarat underlag och gränser

[Evidensarkivet](evidence/001-phase-7/phase7-extended-20261214.tar.gz)
innehåller 627 filer. Det omfattar de 27 AUTHN-/DPoP-manifesten med deras
594 exporterade kanaler, fyra läsrapporter och de två OBS-003-kanaler som
användes som källa. Arkivets SHA-256 är
`311c5e16bf6a75185f9836a22abcc4f36e71044b6c7b9df103e0b266574df36a`.
För läsrapporterna gäller `evidenceSha256` filens bytes. För AUTHN och DPoP
gäller det den sorterade mappningen från variant-id till SHA-256 för
`capture.json`, serialiserad med experimentets Jackson-konfiguration.

Full omskanning kräver en ny körning eftersom städningen tar bort privata
register och observationer. Skanningen omfattar de deklarerade kanalerna
och de materialiserade representationerna. SIGKILL och värdkrasch kan lämna
privat material kvar. Den syntetiska miljön delar fortfarande serverprocess
mellan AS och producent och använder lokal lagring. [Core-bedömningen](001-version-bound-direct-api-flow-phase-6-report.md)
kvarstår som `styrkt` inom sitt ursprungliga scope. Inga nya produktions-
eller arkitekturbeslut följer av resultatet.
