package com.dragonshoard.web;

import io.javalin.Javalin;
import io.javalin.http.staticfiles.Location;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;

/** HTTP front end. {@code start} returns a handle for in-process tests and the CLI. */
public final class HoardServer {
    public static final String CSP = "default-src 'self'; img-src 'self' data:; style-src 'self'; "
            + "script-src 'self'; font-src 'self'; connect-src 'self'; object-src 'none'; "
            + "base-uri 'none'; frame-ancestors 'none'";
    public static final int MAX_BODY_BYTES = Json.MAX_BODY_BYTES;

    private static final Logger LOG = LoggerFactory.getLogger(HoardServer.class);

    private HoardServer() {
    }

    public static Handle start(int port, String host) {
        return start(port, host, LevelService.SOLVE_TIMEOUT_MS);
    }

    /** Same server with an explicit per-request solve timeout, for the timeout self-check. */
    public static Handle start(int port, String host, long solveTimeoutMs) {
        LevelService service = new LevelService(solveTimeoutMs);
        List<Routes.Route> routes = Routes.build(service);

        Javalin app = Javalin.create(config -> {
            config.startup.showJavalinBanner = false;
            config.jetty.host = host;
            config.jetty.port = port;
            config.http.maxRequestSize = MAX_BODY_BYTES;
            config.http.prefer405over404 = true;
            config.http.defaultContentType = "application/json";

            config.staticFiles.add(staticFiles -> {
                staticFiles.hostedPath = "/";
                staticFiles.directory = "/public";
                staticFiles.location = Location.CLASSPATH;
                staticFiles.headers = Map.of("Cache-Control", "no-cache");
                staticFiles.mimeTypes.add("font/woff2", "woff2");
                staticFiles.mimeTypes.add("image/x-icon", "ico");
                staticFiles.mimeTypes.add("image/svg+xml", "svg");
                staticFiles.mimeTypes.add("text/plain", "txt");
            });

            config.routes.before(ctx -> {
                ctx.header("Content-Security-Policy", CSP);
                ctx.header("X-Content-Type-Options", "nosniff");
                ctx.header("Referrer-Policy", "no-referrer");
                if (ctx.path().startsWith("/api")) {
                    ctx.header("Cache-Control", "no-store");
                }
            });

            for (Routes.Route route : routes) {
                if ("GET".equals(route.method())) {
                    config.routes.get(route.path(), route.handler());
                } else {
                    config.routes.post(route.path(), route.handler());
                }
            }

            config.routes.error(404, ctx ->
                    Json.fallback(ctx, 404, "NOT_FOUND", "no such route"));
            config.routes.error(405, ctx ->
                    Json.fallback(ctx, 405, "METHOD_NOT_ALLOWED", "method not allowed for this route"));
            config.routes.error(413, ctx ->
                    Json.fallback(ctx, 413, "PAYLOAD_TOO_LARGE", "request body must be at most 8 KiB"));
            config.routes.error(429, ctx ->
                    Json.fallback(ctx, 429, "BUSY", "solver is busy, try again"));
            config.routes.error(500, ctx ->
                    Json.fallback(ctx, 500, "INTERNAL_ERROR", "internal error"));

            config.routes.exception(ApiException.class, (e, ctx) -> Json.sendError(ctx, e));
            config.routes.exception(Exception.class, (e, ctx) -> {
                // Log the class and message only; clients never see a stack trace.
                LOG.warn("unhandled {}: {}", e.getClass().getName(), e.getMessage());
                Json.sendError(ctx, 500, "INTERNAL_ERROR", "internal error");
            });
        });

        app.start();
        int actualPort = app.port();
        LOG.info("Dragon's Hoard listening on http://{}:{}", host, actualPort);
        return new Handle(app, service, routes, actualPort);
    }

    /** A running server: its port, its registered routes, and an idempotent stop. */
    public static final class Handle {
        private final Javalin app;
        private final LevelService service;
        private final List<Routes.Route> routes;
        private final int port;
        private boolean stopped;

        Handle(Javalin app, LevelService service, List<Routes.Route> routes, int port) {
            this.app = app;
            this.service = service;
            this.routes = routes;
            this.port = port;
        }

        public int port() {
            return port;
        }

        public List<Routes.Route> routes() {
            return routes;
        }

        public LevelService service() {
            return service;
        }

        public synchronized void stop() {
            if (stopped) {
                return;
            }
            stopped = true;
            app.stop();
            service.close();
        }
    }
}
