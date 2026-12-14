package me.kitakeyos.j2me.infrastructure.mcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Minimal MCP server over the Streamable HTTP transport (JSON responses only, no SSE).
 * <p>
 * Implements what tool-only servers need: {@code initialize}, {@code ping}, {@code tools/list}
 * and {@code tools/call}. Security model: binds to 127.0.0.1 only, every request must carry
 * {@code Authorization: Bearer <token>}, and browser-originated requests from non-local
 * origins are rejected (DNS-rebinding protection).
 * <p>
 * ponytail: single endpoint, no sessions/SSE/resumability; add them if a client needs
 * server-initiated messages.
 */
public class McpServer {

    private static final Logger logger = Logger.getLogger(McpServer.class.getName());

    public static final String PATH = "/mcp";
    private static final String SERVER_NAME = "j2me-launcher";
    private static final String SERVER_VERSION = "1.0.3";
    private static final List<String> SUPPORTED_VERSIONS = Arrays.asList("2025-06-18", "2025-03-26", "2024-11-05");
    private static final int MAX_BODY_BYTES = 4 * 1024 * 1024;

    private final Map<String, McpTool> tools = new LinkedHashMap<>();
    private final String token;
    private final Consumer<String> activityLog;
    private HttpServer http;
    private ExecutorService executor;

    /**
     * @param activityLog receives one human-readable line per tool call (shown in the UI)
     */
    public McpServer(List<McpTool> toolList, String token, Consumer<String> activityLog) {
        for (McpTool t : toolList) {
            tools.put(t.getName(), t);
        }
        this.token = token;
        this.activityLog = activityLog;
    }

    public synchronized void start(int port) throws IOException {
        if (http != null) {
            return;
        }
        http = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
        executor = Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "mcp-http");
            t.setDaemon(true);
            return t;
        });
        http.setExecutor(executor);
        http.createContext(PATH, this::handle);
        http.start();
        logger.info("MCP server listening on http://127.0.0.1:" + port + PATH);
    }

    public synchronized void stop() {
        if (http != null) {
            http.stop(0);
            executor.shutdownNow();
            http = null;
            executor = null;
            logger.info("MCP server stopped");
        }
    }

    public synchronized boolean isRunning() {
        return http != null;
    }

    // ===== HTTP layer =====

    private void handle(HttpExchange ex) throws IOException {
        try {
            if (!isAllowedOrigin(ex.getRequestHeaders().getFirst("Origin"))) {
                send(ex, 403, null);
                return;
            }
            if (!isAuthorized(ex.getRequestHeaders().getFirst("Authorization"))) {
                ex.getResponseHeaders().add("WWW-Authenticate", "Bearer");
                send(ex, 401, null);
                return;
            }
            if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
                // No server-initiated stream (GET) and no sessions to terminate (DELETE)
                ex.getResponseHeaders().add("Allow", "POST");
                send(ex, 405, null);
                return;
            }

            JsonElement body;
            try {
                body = JsonParser.parseString(readBody(ex.getRequestBody()));
            } catch (Exception e) {
                send(ex, 400, rpcError(null, -32700, "Parse error").toString());
                return;
            }

            JsonElement response;
            if (body.isJsonArray()) {
                JsonArray out = new JsonArray();
                for (JsonElement msg : body.getAsJsonArray()) {
                    JsonObject r = dispatch(msg);
                    if (r != null) {
                        out.add(r);
                    }
                }
                response = out.size() == 0 ? null : out;
            } else {
                response = dispatch(body);
            }

            if (response == null) {
                send(ex, 202, null); // notifications / responses only
            } else {
                send(ex, 200, response.toString());
            }
        } catch (Exception e) {
            logger.log(Level.WARNING, "MCP request failed", e);
            send(ex, 500, null);
        } finally {
            ex.close();
        }
    }

    private boolean isAuthorized(String header) {
        if (header == null || !header.startsWith("Bearer ")) {
            return false;
        }
        byte[] given = header.substring(7).trim().getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(given, token.getBytes(StandardCharsets.UTF_8));
    }

    static boolean isAllowedOrigin(String origin) {
        if (origin == null || origin.isEmpty() || "null".equals(origin)) {
            return true; // non-browser clients (Claude Code, curl) send no Origin
        }
        String o = origin.toLowerCase();
        return o.matches("https?://(localhost|127\\.0\\.0\\.1|\\[::1])(:\\d+)?/?");
    }

    private static String readBody(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int n;
        while ((n = in.read(chunk)) != -1) {
            buf.write(chunk, 0, n);
            if (buf.size() > MAX_BODY_BYTES) {
                throw new IOException("Request body too large");
            }
        }
        return new String(buf.toByteArray(), StandardCharsets.UTF_8);
    }

    private static void send(HttpExchange ex, int status, String json) throws IOException {
        if (json == null) {
            ex.sendResponseHeaders(status, -1);
            return;
        }
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    // ===== JSON-RPC layer =====

    /**
     * @return the response object, or null when the message needs none (notification/response)
     */
    JsonObject dispatch(JsonElement msg) {
        if (!msg.isJsonObject()) {
            return rpcError(null, -32600, "Invalid Request");
        }
        JsonObject req = msg.getAsJsonObject();
        JsonElement id = req.get("id");
        if (!req.has("method")) {
            return null; // a response to a server request; we never send any
        }
        String method = req.get("method").getAsString();
        if (id == null || id.isJsonNull()) {
            return null; // notification (e.g. notifications/initialized)
        }
        JsonObject params = req.has("params") && req.get("params").isJsonObject()
                ? req.getAsJsonObject("params") : new JsonObject();

        switch (method) {
            case "initialize":
                return rpcResult(id, initializeResult(params));
            case "ping":
                return rpcResult(id, new JsonObject());
            case "tools/list":
                JsonArray list = new JsonArray();
                for (McpTool t : tools.values()) {
                    list.add(t.describe());
                }
                JsonObject lr = new JsonObject();
                lr.add("tools", list);
                return rpcResult(id, lr);
            case "tools/call":
                return callTool(id, params);
            default:
                return rpcError(id, -32601, "Method not found: " + method);
        }
    }

    private JsonObject initializeResult(JsonObject params) {
        String requested = params.has("protocolVersion") ? params.get("protocolVersion").getAsString() : null;
        JsonObject r = new JsonObject();
        r.addProperty("protocolVersion",
                SUPPORTED_VERSIONS.contains(requested) ? requested : SUPPORTED_VERSIONS.get(0));
        JsonObject caps = new JsonObject();
        caps.add("tools", new JsonObject());
        r.add("capabilities", caps);
        JsonObject info = new JsonObject();
        info.addProperty("name", SERVER_NAME);
        info.addProperty("version", SERVER_VERSION);
        r.add("serverInfo", info);
        r.addProperty("instructions",
                "Controls a J2ME MicroEmulator launcher. Start with list_instances, explore game classes "
                        + "with list_classes/describe_class, then use run_script to execute Java inside a "
                        + "running instance. screenshot, send_key and tap drive the UI; "
                        + "set_packet_capture + get_packets inspect network traffic.");
        return r;
    }

    private JsonObject callTool(JsonElement id, JsonObject params) {
        String name = params.has("name") ? params.get("name").getAsString() : "";
        McpTool tool = tools.get(name);
        if (tool == null) {
            return rpcError(id, -32602, "Unknown tool: " + name);
        }
        JsonObject args = params.has("arguments") && params.get("arguments").isJsonObject()
                ? params.getAsJsonObject("arguments") : new JsonObject();

        JsonObject result;
        try {
            result = tool.getHandler().call(args);
        } catch (McpTool.ToolException e) {
            result = McpTool.error(e.getMessage());
        } catch (Throwable e) {
            logger.log(Level.WARNING, "MCP tool " + name + " failed", e);
            result = McpTool.error(e.getClass().getName() + ": " + e.getMessage());
        }
        boolean failed = result.has("isError") && result.get("isError").getAsBoolean();
        activityLog.accept("[MCP] " + name + " " + summarize(args) + (failed ? " -> ERROR" : " -> ok"));
        return rpcResult(id, result);
    }

    private static String summarize(JsonObject args) {
        String s = args.toString();
        return s.length() > 160 ? s.substring(0, 157) + "..." : s;
    }

    private static JsonObject rpcResult(JsonElement id, JsonObject result) {
        JsonObject r = new JsonObject();
        r.addProperty("jsonrpc", "2.0");
        r.add("id", id);
        r.add("result", result);
        return r;
    }

    private static JsonObject rpcError(JsonElement id, int code, String message) {
        JsonObject r = new JsonObject();
        r.addProperty("jsonrpc", "2.0");
        r.add("id", id);
        JsonObject err = new JsonObject();
        err.addProperty("code", code);
        err.addProperty("message", message);
        r.add("error", err);
        return r;
    }
}
