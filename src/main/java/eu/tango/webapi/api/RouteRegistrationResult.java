package eu.tango.webapi.api;

public enum RouteRegistrationResult {
    SUCCESS,
    NOT_INITIALIZED,
    INVALID_MOD_ID,
    INVALID_METHOD,
    INVALID_PATH,
    NULL_HANDLER,
    NULL_STATIC_SPEC,
    ROUTE_NOT_WHITELISTED,
    ROUTE_DISABLED,
    DUPLICATE_ROUTE;

    public boolean isSuccess() {
        return this == SUCCESS;
    }
}
