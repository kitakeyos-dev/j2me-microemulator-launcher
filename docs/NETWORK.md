# Network

Every TCP connection a game opens goes through the launcher. That lets it log connections, capture
packets, redirect addresses and send each profile through its own proxy.

## What is intercepted

Game bytecode is rewritten at load time (`SystemCallInterceptor`):

| Game call | Goes through |
|-----------|--------------|
| `new java.net.Socket(host, port)` | `SystemCallHandler` ▸ `NetworkService` |
| `URL.openConnection()` (HTTP) | `NetworkService.openUrlConnection`, which applies the profile proxy |

Not routed: UDP (`datagram://`) and anything the emulator opens itself outside game code.

## Order of decisions for one connection

1. **Redirect rules** (Network tab ▸ *Redirect rules*), top to bottom; the first enabled rule that
   matches wins. A rule matches on the address the game asked for, so rules never chain.
2. **Proxy** of the profile the instance runs (Library ▸ right-click profile ▸ **Edit…** ▸ Proxy), if any.
3. Connect, then wrap the socket for logging and (if on) packet capture.

`NetworkService.previewRoute` runs the same steps without connecting. The *Where does it go?* box under
the rules uses it: pick an instance, type `host:port`, press **Check**.

## Redirect rules

| Field | Meaning |
|-------|---------|
| Host | Exact name or IP, or a `*` pattern: `*.example.com`, `10.0.*` (case-insensitive) |
| Port | Port to match; `0` = any |
| Target host / port | Where to connect instead; target port `0` keeps the requested port |
| Applies to | All games, one game (all its profiles), or one profile |
| Enabled | Untick to keep the rule without using it |

Use the arrows to reorder. *Redirect this…* on a row of the Connections table pre-fills a rule.

## Proxy per profile

A profile can use a SOCKS5 or HTTP proxy, with optional username and password:

- **SOCKS5**: the launcher does the handshake itself (no-auth or username/password, RFC 1929) and asks
  the proxy to resolve the host name.
- **HTTP**: `CONNECT host:port` with `Proxy-Authorization: Basic …` when a user is set. Plain HTTP
  requests from `URL.openConnection` use the proxy as a normal HTTP proxy.
- Limitation: for `URL.openConnection` through a **SOCKS** proxy, the username and password are not sent
  (Java's URL stack only takes them from a global `Authenticator`).

**Test** in the proxy editor opens a connection through the proxy and reports the time or the error.
The password is stored in plain text in `data/profiles.json`; the editor says so.

*Run N clones…* on a game takes a proxy list (`host:port` or `host:port:user:pass`, one per line) and
gives the clones one proxy each, round-robin.

## Monitoring

- **Connections**: every attempt with time, game · profile, requested and actual address, proxy, result
  and error. Filter by instance. The instance card shows the last connection and a proxy badge.
- **Packets**: off by default; turn on per instance (Network tab ▸ Packets, or the card's ⋯ menu).
  Captured data is kept in memory with a hex dump view; it is lost when the instance stops.

## Code map

| Class | Role |
|-------|------|
| `domain/network/service/NetworkService` | Singleton facade: rules, logs, capture, `createSocket`, `openUrlConnection`, `previewRoute`, `testProxy` |
| `domain/network/service/SocketConnector` | Applies rules in order, then the proxy, then connects |
| `domain/network/service/NetworkRuleStore` | Rule list; list order is evaluation order |
| `domain/network/model/RedirectionRule` | Host pattern, port, target, scope, enabled |
| `domain/network/model/ProxySettings` | Type, host, port, optional credentials |
| `domain/network/model/RouteContext` | Instance, game and profile ids plus the profile proxy, resolved per connection |
| `infrastructure/network/PlainSocketOpener` | TCP connect, SOCKS5 and HTTP CONNECT handshakes |
| `infrastructure/persistence/network/PropertiesNetworkRuleRepository` | Rules in `data/network_rules.properties` |
