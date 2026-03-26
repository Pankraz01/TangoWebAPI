package eu.tango.webapi.internal;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import eu.tango.webapi.api.HttpMethod;
import eu.tango.webapi.api.RequestContext;
import org.slf4j.Logger;

import javax.net.ssl.SSLContext;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class WebServerEngine {
    private final WebApiConfig config;
    private final RouteRegistry routes;
    private final Logger logger;
    private final ErrorPageService errorPageService = new ErrorPageService();

    private HttpServer server;
    private ExecutorService executor;
    private volatile boolean https;

    public WebServerEngine(WebApiConfig config, RouteRegistry routes, Logger logger) {
        this.config = config;
        this.routes = routes;
        this.logger = logger;
    }

    public synchronized void start() {
        if (server != null) {
            return;
        }
        InetSocketAddress socketAddress = new InetSocketAddress(config.server().host(), config.server().port());
        try {
            HttpServer created = createServer(socketAddress);
            if (created == null) {
                return;
            }
            executor = Executors.newCachedThreadPool();
            created.setExecutor(executor);
            created.createContext("/", new DispatchHandler());
            created.start();
            server = created;
            logger.info("Tangos WebAPI listening on {}://{}:{}",
                    https ? "https" : "http",
                    config.server().host(),
                    config.server().port());
        } catch (IOException exception) {
            logger.error("Failed to start Tangos WebAPI server", exception);
            stop();
        }
    }

    public synchronized void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
        logger.info("Tangos WebAPI server stopped");
    }

    public boolean isRunning() {
        return server != null;
    }

    private HttpServer createServer(InetSocketAddress socketAddress) throws IOException {
        if (!config.ssl().enabled()) {
            https = false;
            return HttpServer.create(socketAddress, 0);
        }

        try {
            SSLContext sslContext = TlsContextFactory.create(config);
            HttpsServer httpsServer = HttpsServer.create(socketAddress, 0);
            httpsServer.setHttpsConfigurator(new HttpsConfigurator(sslContext));
            https = true;
            return httpsServer;
        } catch (Exception exception) {
            if (config.ssl().strict()) {
                logger.error("TLS is enabled and strict mode is active, server start aborted.", exception);
                return null;
            }
            logger.warn("TLS setup failed, falling back to HTTP because ssl.strict=false", exception);
            https = false;
            return HttpServer.create(socketAddress, 0);
        }
    }

    private final class DispatchHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            RequestContext context = new RequestContext(exchange, config.server().maxRequestBytes());
            try {
                HttpMethod method = HttpMethod.from(exchange.getRequestMethod());
                if (method == null) {
                    sendError(context, 405);
                    return;
                }

                RouteRegistry.DispatchResult dispatch = routes.find(method, exchange.getRequestURI().getPath());
                switch (dispatch.type()) {
                    case HANDLER -> dispatch.handler().handle(context);
                    case CONFIGURED_BUT_UNBOUND -> sendError(context, 503);
                    case NOT_FOUND -> sendError(context, 404);
                    default -> sendError(context, 404);
                }
            } catch (Exception exception) {
                logger.error("Unhandled exception while processing web request", exception);
                if (!context.hasResponded()) {
                    sendError(context, 503);
                }
            } finally {
                exchange.close();
            }
        }

        private void sendError(RequestContext context, int statusCode) throws IOException {
            context.sendHtml(statusCode, errorPageService.htmlFor(statusCode));
        }
    }
}
