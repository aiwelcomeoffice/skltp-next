import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public class SklHttpDropProbe {
  public static void main(String[] args) throws Exception {
    var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    var executor = Executors.newCachedThreadPool();
    var count = new AtomicInteger();
    server.setExecutor(executor);
    server.createContext("/", exchange -> { count.incrementAndGet(); exchange.close(); });
    server.start();
    try {
      var client = HttpClient.newHttpClient();
      var uri = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/");
      var future = client.sendAsync(HttpRequest.newBuilder(uri).GET().build(), HttpResponse.BodyHandlers.discarding());
      try { future.get(300, TimeUnit.MILLISECONDS); }
      catch (java.util.concurrent.ExecutionException expected) { System.out.println("result=transport-error"); }
      catch (java.util.concurrent.TimeoutException expected) { future.cancel(true); System.out.println("result=timeout"); }
      System.out.println("serverRequests=" + count.get());
    } finally { server.stop(0); executor.shutdownNow(); }
  }
}
