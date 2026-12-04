import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.Executors;

public class SklTimeoutProbe {
  public static void main(String[] args) throws Exception {
    var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    var executor = Executors.newCachedThreadPool();
    server.setExecutor(executor);
    server.createContext("/", exchange -> {
      try { Thread.sleep(600); exchange.sendResponseHeaders(204, -1); }
      catch (Exception ignored) { }
      finally { exchange.close(); }
    });
    server.start();
    try {
      var client = HttpClient.newHttpClient();
      var uri = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/");
      for (int i = 0; i < 10; i++) {
        var request = HttpRequest.newBuilder(uri).timeout(Duration.ofMillis(300)).build();
        long start = System.nanoTime();
        try { client.send(request, HttpResponse.BodyHandlers.discarding()); }
        catch (java.net.http.HttpTimeoutException expected) {
          long nanos = System.nanoTime() - start;
          System.out.println("timeoutMillis=" + (nanos / 1_000_000) + " fractionalNanos=" + (nanos % 1_000_000));
        }
      }
    } finally { server.stop(0); executor.shutdownNow(); }
  }
}
