package me.kitakeyos.j2me.infrastructure.mcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * One MCP tool: its advertised metadata plus the handler that runs it.
 */
public final class McpTool {

    /** Tool body. Throw {@link ToolException} for caller errors; anything else is reported as a failure too. */
    public interface Handler {
        JsonObject call(JsonObject args) throws Exception;
    }

    /** An error meant for the AI client (bad argument, unknown instance, ...), reported with isError=true. */
    public static class ToolException extends Exception {
        public ToolException(String message) {
            super(message);
        }
    }

    private final String name;
    private final String description;
    private final JsonObject inputSchema;
    private final Handler handler;

    /**
     * @param inputSchemaJson JSON Schema of the arguments object, as a JSON string
     */
    public McpTool(String name, String description, String inputSchemaJson, Handler handler) {
        this.name = name;
        this.description = description;
        this.inputSchema = JsonParser.parseString(inputSchemaJson).getAsJsonObject();
        this.handler = handler;
    }

    public String getName() {
        return name;
    }

    public Handler getHandler() {
        return handler;
    }

    JsonObject describe() {
        JsonObject o = new JsonObject();
        o.addProperty("name", name);
        o.addProperty("description", description);
        o.add("inputSchema", inputSchema);
        return o;
    }

    // ===== Result builders =====

    public static JsonObject text(String text) {
        return result(textContent(text), false);
    }

    public static JsonObject error(String text) {
        return result(textContent(text), true);
    }

    public static JsonObject json(JsonElement value) {
        return text(value.toString());
    }

    public static JsonObject image(String base64Png, String caption) {
        JsonArray content = new JsonArray();
        JsonObject img = new JsonObject();
        img.addProperty("type", "image");
        img.addProperty("data", base64Png);
        img.addProperty("mimeType", "image/png");
        content.add(img);
        content.add(textContent(caption).get(0));
        return result(content, false);
    }

    private static JsonArray textContent(String text) {
        JsonArray content = new JsonArray();
        JsonObject t = new JsonObject();
        t.addProperty("type", "text");
        t.addProperty("text", text);
        content.add(t);
        return content;
    }

    private static JsonObject result(JsonArray content, boolean isError) {
        JsonObject r = new JsonObject();
        r.add("content", content);
        r.addProperty("isError", isError);
        return r;
    }

    // ===== Argument helpers =====

    public static int requireInt(JsonObject args, String key) throws ToolException {
        JsonElement e = args.get(key);
        if (e == null || e.isJsonNull()) {
            throw new ToolException("Missing required argument: " + key);
        }
        try {
            return e.getAsInt();
        } catch (RuntimeException ex) {
            throw new ToolException("Argument '" + key + "' must be an integer");
        }
    }

    public static String requireString(JsonObject args, String key) throws ToolException {
        JsonElement e = args.get(key);
        if (e == null || e.isJsonNull() || e.getAsString().isEmpty()) {
            throw new ToolException("Missing required argument: " + key);
        }
        return e.getAsString();
    }

    public static int optInt(JsonObject args, String key, int def) {
        JsonElement e = args.get(key);
        return e == null || e.isJsonNull() ? def : e.getAsInt();
    }

    public static Integer optInteger(JsonObject args, String key) {
        JsonElement e = args.get(key);
        return e == null || e.isJsonNull() ? null : e.getAsInt();
    }

    public static String optString(JsonObject args, String key, String def) {
        JsonElement e = args.get(key);
        return e == null || e.isJsonNull() ? def : e.getAsString();
    }

    public static boolean optBool(JsonObject args, String key, boolean def) {
        JsonElement e = args.get(key);
        return e == null || e.isJsonNull() ? def : e.getAsBoolean();
    }
}
