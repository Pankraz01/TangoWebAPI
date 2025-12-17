package eu.pankraz01.tangowebapi;

public enum HttpMethod {
    GET,
    POST,
    PUT,
    DELETE,
    PATCH;

    public static HttpMethod from(String method) {
        if (method == null) {
            return null;
        }
        try {
            return HttpMethod.valueOf(method.toUpperCase());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
