# Nästa uppgift – register över kontraktsrader

Uppdaterad 2026-12-22. Status `proposal`.

[Verifierade testpersoner i Experiment 003](docs/experiments/003-verified-test-persons.md)
är klara för tre patientalias. Nästa steg enligt [utvecklingsplanen](DEVELOPMENT-PLAN.md#2-gör-alla-kontrakt-spårbara)
är att kunna följa varje källrad utan att tappa dubbletter eller blanda
ihop versioner.

## Nästa verifierbara fråga

Kan vi redovisa samtliga 504 rader i [inventeringen](docs/research/011-rivta-inventory.md)
som spårbara poster eller specificerade luckor, även när namn eller
namespace sammanfaller?

1. Stäm av det öppna uttaget separat mot [kontrollsumman](docs/research/checks/tpdb.py)
   och [82 domänetiketter](docs/research/011-domain-batches.csv). Dokumentera
   källor, villkor och avvikelser. Bevara den historiska baslinjen.
2. Skapa ett lokalt maskinläsbart register med stabila radnycklar, omgång,
   källreferens, konfliktstatus och plats för versions-, profil- och
   testkopplingar. Redovisa blockerade poster med nästa kontroll.
3. Prova utan nät att en tappad rad, ändrat namespace, obelagd
   sammanslagning eller saknad testreferens upptäcks. Redovisa inventering
   separat från verifierad beteendetäckning.

Inga personuppgifter, externa vårdtjänster eller nya kontraktsimplementationer
behövs för denna kontroll.
