# JDK HTTP Client: dolda återförsök i det lokala experimentet

Status: `research`. Senaste sakgranskning: 2026-12-04.

## Fråga och avgränsning

Kan det lokala Java-experimentet styrka högst ett HTTP-försök vid
anslutningsfel, och hur görs en begränsning reproducerbar? Frågan gäller den
pinnade experiment-JVM:n, inte en allmän rekommendation om klientstack.

## Specificerat

**Oracle, JDK 25:** [java.net.http modulbeskrivning](https://docs.oracle.com/en/java/javase/25/docs/api/java.net.http/module-summary.html)
anger att `jdk.httpclient.redirects.retrylimit` begränsar maximalt antal försök
vid redirect eller fel och att standardvärdet är 5. `jdk.httpclient.disableRetryConnect`
styr återförsök vid anslutningsfel; standardvärdet är `false`. Dokumentationen
säger att JVM-flaggor kan anges vid start men garanterar inte att
`System.setProperty()` fungerar efter start. Lästdatum 2026-12-04.

**OpenJDK:** [MultiExchange, JDK 25+36](https://github.com/openjdk/jdk/blob/jdk-25%2B36/src/java.net.http/share/classes/jdk/internal/net/http/MultiExchange.java)
beskriver implementationens försökstak och hantering av bland annat abrupt
stängd anslutning. Denna källrevision är inte identisk med experimentets
Temurin 25.0.4+7 och används inte som ensam evidens för den binären.

**Verifierad experimentell evidens:** En [lokal syntetisk probe](../experiments/evidence/001-phase-7/SklHttpDropProbe.java)
med en GET till en server som stänger utan svar gav två mottagna anrop med
[standardinställningar](../experiments/evidence/001-phase-7/http-drop-default-20261204.txt)
och även med [enbart `disableRetryConnect=true`](../experiments/evidence/001-phase-7/http-drop-disable-connect-20261204.txt).
Med [försökstak 1 och avstängd anslutningsretry](../experiments/evidence/001-phase-7/http-drop-limit1-20261204.txt)
mottogs ett anrop. Proben gäller en lokal HTTP/1.1-felsituation och bevisar
inte alla protokoll eller felvägar.

## Tolkning

Att applikationen bara anropar HTTP-biblioteket en gång bevisar inte att bara
en request når producenten. Tidigare core-evidens gäller de faktiskt körda
slow-/503-fallen och ska inte omtolkas som ett bevis för alla abrupta
anslutningsfel. Global JVM-konfiguration har verkningar utanför en enskild
klient och behöver därför vara uttrycklig, kontrollerad och begränsad till
experimentprocessen.

## SKLTP Next-förslag

Pröva startflaggor som begränsar denna lokala JVM till ett försök, kontrollera
dem före experimentell nätverkskörning och lägg till serverräknade negativa
GET-/POST-tester. Utvärdera konsekvenserna för redirect och framtida klienter.
Inget av detta väljer en produktionsstack eller generell retry-policy.

## Öppna frågor

Proben är inte ett bevis för HTTP/2, proxy, authförhandling eller alla
felvarianter. Upprepa relevanta fall vid nytt JDK eller ny transport. Den
bevarade Fas 6-körningens faktiska utfall ändras inte av denna analys.
