# Tangos WebAPI (Fabric)

Gemeinsame WebAPI/Webserver-Mod fuer Fabric-Server, damit andere Mods statische und dynamische Web-Endpunkte bereitstellen koennen.

## Features

- Gemeinsamer HTTP/HTTPS-Webserver fuer mehrere Mods
- Dynamische Routen via Java-API
- Statische Webseiten aus Mod-JAR + Override im `config`-Ordner
- Route-Whitelist aus JSON-Config (Methode + Pfad)
- SSL mit `PEM` oder `PKCS12/JKS`
- Standardmaessig nur auf Dedicated Server aktiv

## Unterstuetzte Minecraft-Versionen

Buildtargets: `1.19.2` bis `1.21.11` (Stonecutter-Matrix).

## Konfiguration

Datei: `config/tangos-webapi/webapi.json`

```json
{
  "enabled": true,
  "runtime": { "dedicated": true, "integrated": false },
  "server": { "host": "127.0.0.1", "port": 8080, "maxRequestBytes": 1048576 },
  "routing": {
    "dynamicBaseTemplate": "/api/{modid}",
    "staticBaseTemplate": "/web/{modid}",
    "enforceWhitelist": true
  },
  "ssl": {
    "enabled": false,
    "mode": "PEM",
    "strict": false,
    "pem": { "certFile": "ssl/cert.pem", "keyFile": "ssl/key.pem", "keyPassword": "" },
    "keystore": { "file": "ssl/server.p12", "passwordEnv": "TANGOS_WEBAPI_KEYSTORE_PASSWORD", "type": "PKCS12", "alias": "" }
  },
  "routes": [
    { "modId": "examplemod", "kind": "DYNAMIC", "method": "GET", "relativePath": "/status", "enabled": true },
    { "modId": "examplemod", "kind": "STATIC", "method": "GET", "relativePath": "/", "enabled": true }
  ]
}
```

Beim ersten Start werden automatisch erstellt:

- `config/tangos-webapi/`
- `config/tangos-webapi/ssl/`
- `config/tangos-webapi/static/`

## API fuer andere Mods

### 1. Abhaengigkeit in deiner Mod setzen

In deiner `fabric.mod.json` sollte Tangos WebAPI als Abhaengigkeit oder Suggestion eingetragen sein.

```json
{
  "depends": {
    "tangos-webapi": "*"
  }
}
```

### 2. Routen in deiner Mod registrieren

Registriere die Routen beim Mod-Start (z. B. in `onInitialize()` deiner Mod).

```java
import eu.tango.webapi.api.HttpMethod;
import eu.tango.webapi.api.RouteRegistrationResult;
import eu.tango.webapi.api.StaticSiteSpec;
import eu.tango.webapi.api.TangosWebApi;

public final class MyModWeb {
    public static void register() {
        RouteRegistrationResult apiResult = TangosWebApi.registerRoute(
                "mymod",
                HttpMethod.GET,
                "/status",
                ctx -> ctx.sendJson(200, "{\"ok\":true}")
        );

        RouteRegistrationResult staticResult = TangosWebApi.registerStaticSite(
                "mymod",
                "/",
                StaticSiteSpec.defaults()
        );

        if (!apiResult.isSuccess() || !staticResult.isSuccess()) {
            // Beispiel: ROUTE_NOT_WHITELISTED, ROUTE_DISABLED, DUPLICATE_ROUTE
        }
    }
}
```

### 3. Route-Whitelist im Server konfigurieren

Wichtig: Registrierungen per API werden nur aktiv, wenn die Route in `config/tangos-webapi/webapi.json` unter `routes[]` eingetragen ist.

```json
{
  "routes": [
    { "modId": "mymod", "kind": "DYNAMIC", "method": "GET", "relativePath": "/status", "enabled": true },
    { "modId": "mymod", "kind": "STATIC", "method": "GET", "relativePath": "/", "enabled": true }
  ]
}
```

### 4. URL-Schema verstehen

- Dynamic default URL: `/api/{modid}/...`
- Static default URL: `/web/{modid}/...`

Beispiel mit `modId = mymod`:

- `GET /api/mymod/status`
- `GET /web/mymod/` (liefert z. B. `index.html`)

### 5. Statische Dateien bereitstellen

Du kannst beides nutzen:

- JAR-Ressourcen: `assets/<modid>/web/**`
- Server-Override: `config/tangos-webapi/static/<modid>/**`

Wenn dieselbe Datei in beiden Quellen existiert, gewinnt immer der Override im `config`-Ordner.

## SSL

### PEM

- Zertifikat: `config/tangos-webapi/ssl/cert.pem`
- Key: `config/tangos-webapi/ssl/key.pem`

### Keystore

- Datei: `config/tangos-webapi/ssl/server.p12` (oder JKS)
- Passwort per Env-Var aus `ssl.keystore.passwordEnv`

Fehlerverhalten:

- `ssl.strict=false`: TLS-Fehler -> Warnung + HTTP-Fallback
- `ssl.strict=true`: TLS-Fehler -> Startabbruch

## Runtime-Modi

- Dedicated Server: durch `runtime.dedicated`
- Integrierter Singleplayer-Server: durch `runtime.integrated`

Default ist nur Dedicated aktiv.
