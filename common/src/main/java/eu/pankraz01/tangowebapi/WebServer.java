package eu.pankraz01.tangowebapi;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class WebServer {
    private final WebServerConfig config;
    private final RouteRegistry routes;
    private final Logger logger = TangoWebAPI.logger();
    private HttpServer server;
    private ExecutorService executor;

    public WebServer(WebServerConfig config, RouteRegistry routes) {
        this.config = config;
        this.routes = routes;
    }

    public synchronized void start() {
        if (server != null) {
            return;
        }
        try {
            InetSocketAddress address = new InetSocketAddress(config.host(), config.port());
            server = HttpServer.create(address, 0);
            executor = Executors.newCachedThreadPool();
            server.setExecutor(executor);
            server.createContext("/", new DispatchHandler());
            server.start();
            logger.info(() -> "TangoWebAPI listening on http://" + config.host() + ":" + config.port());
        } catch (IOException ex) {
            logger.log(Level.SEVERE, "Failed to start TangoWebAPI webserver", ex);
            stop();
        }
    }

    public synchronized void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
            logger.info("TangoWebAPI webserver stopped");
        }
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
    }

    private final class DispatchHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            RequestContext context = new RequestContext(exchange, config);
            try {
                HttpMethod method = HttpMethod.from(exchange.getRequestMethod());
                if (method == null) {
                    context.sendErrorPage(405, ErrorPages.htmlFor(405));
                    return;
                }
                RouteHandler handler = routes.find(method, exchange.getRequestURI().getPath()).orElse(null);
                if (handler != null) {
                    handler.handle(context);
                    return;
                }
                var prefix = routes.findPrefix(method, exchange.getRequestURI().getPath()).orElse(null);
                if (prefix != null) {
                    prefix.handler().handle(context);
                    return;
                }
                context.sendErrorPage(404, ErrorPages.htmlFor(404));
            } catch (Exception ex) {
                logger.log(Level.SEVERE, "Unhandled error in request handling", ex);
                if (!context.hasResponded()) {
                    context.sendErrorPage(503, ErrorPages.htmlFor(503));
                }
            } finally {
                exchange.close();
            }
        }
    }
}
