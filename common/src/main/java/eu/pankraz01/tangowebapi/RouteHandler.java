package eu.pankraz01.tangowebapi;

import java.io.IOException;

@FunctionalInterface
public interface RouteHandler {
    void handle(RequestContext context) throws IOException;
}
