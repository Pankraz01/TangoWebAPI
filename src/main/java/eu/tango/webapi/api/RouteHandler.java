package eu.tango.webapi.api;

@FunctionalInterface
public interface RouteHandler {
    void handle(RequestContext context) throws Exception;
}
