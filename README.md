# skltp-next
Disa + AI utforskar nästa generations integrationsplattform för nordisk vård – REST/OpenAPI-first, säker, cloud-native och byggd för interoperabilitet.

För fortsatt arbete: läs [AGENTS.md](AGENTS.md),
[projektets aktuella state](PROJECT-STATE.md) och
[aktuell arbetsslice](CURRENT-WORK.md) i den ordningen. Följ detaljlänkar vid behov.

Projektets [framtidsmål](FUTURE-GOALS.md) är en helt lokal syntetisk
testmiljö för alla inventerade kontrakt. [Utvecklingsplanen](DEVELOPMENT-PLAN.md)
börjar med att verifiera varje testperson mot Skatteverkets öppna testdata.
I Experiment 003 är [tre patientalias verifierade](docs/experiments/003-verified-test-persons.md)
innan någon av de två lokala databaserna skapas.

[RIVTA-inventering och importordning](docs/research/011-rivta-inventory.md),
[versionsjämförelse](docs/research/012-rivta-versions.md) och
[testpersoner och syntetiska vårddata](docs/research/013-synthetic-care-data.md)
ger underlag för [Experiment 003](docs/experiments/003-synthetic-care.md).
Med Python 3.12 och SQLite-stöd, förbered först Skatteverkets öppna
källfil med nätåtkomst. Den sparas utanför Git i `~/.cache/skltp-next/`.

```sh
python3 -B experiments/003-synthetic-care/prepare_people.py
```

Kör sedan testerna lokalt utan nät. Saknad eller ändrad källa stoppar körningen.

```sh
python3 -B experiments/003-synthetic-care/verify.py
```

Separata källkontroller med nätåtkomst beskrivs i respektive studie.

[Experiment 004](docs/experiments/004-contract-register.md) följer 504
kontraktsrader i 82 domänetiketter. Kör registerkontrollen och testerna
utan nät eller testpersoner. Lägg till `--name GetCareContacts` eller
`--row tpdb-49` på första kommandot för att söka.

```sh
python3 -B experiments/004-contract-register/register.py
python3 -B -m unittest discover -s experiments/004-contract-register -v
```

Experiment 001:s core är avslutat och klassificerat **`styrkt` inom den lokala
syntetiska harnessen**: två rena oberoende körningar med 66/66 kombinationer
vardera och validerade evidenspaket. Se
[core-closeout-rapporten](docs/experiments/001-version-bound-direct-api-flow-phase-6-report.md)
och [körinstruktionerna](experiments/001-version-bound-direct-api-flow/README.md).

**Fas 7 är verifierad lokalt.** En samlad körning godkände alla 35
extended-varianter med separat omvalidering för vart och ett av de fem
scenarierna. 415 ingår i kontrakt 1.0.1. Den negativa kontrollen i 1.0.0
gav det väntade kontraktsfelet. Se [Fas 7-rapporten](docs/experiments/001-version-bound-direct-api-flow-phase-7-report.md) och
[körkommandot](experiments/001-version-bound-direct-api-flow/README.md#kör-hela-fas-7).

**[Experiment 002](docs/experiments/002-as-outage.md)** prövar ett verkligt
processavbrott hos auktorisationsservern. Under avbrottet misslyckades
ny tokenutgivning. Med ett redan utfärdat token tillät producenten en läsning
och nekade nästa när lokal policy ändrades. I ett
[separat återkallelsetest](docs/experiments/002-as-revocation.md) nekade
producenten samma token redan vid tokenkontrollen efter att en ny
IAM-revision återkallat signeringsnyckeln. Vid [dubbelt avbrott](docs/experiments/002-as-iam-cache.md)
tillät producenten läsning vid 30 000 ms IAM-ålder och nekade vid 30 001 ms.
Gränsen gäller testets lokala profil. En [jämförelse av tre DPoP-anrop](docs/experiments/002-as-error-comparison.md)
visade att även för gammal IAM-metadata gav `invalid_token` och att
felaktig tokensignatur saknade en motsvarande auditpost.
[Kör testerna lokalt](experiments/001-version-bound-direct-api-flow/README.md#experiment-002--isolerat-as-avbrott).
