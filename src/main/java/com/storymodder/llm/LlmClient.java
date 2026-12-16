package com.storymodder.llm;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;

/** Minimal client for llama-server's OpenAI-compatible chat endpoint. Never blocks the game thread. */
public final class LlmClient {
    private static final Gson GSON = new Gson();
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    private static final Pattern THINK_BLOCK = Pattern.compile("(?s)<think>.*?</think>");

    /** The model ran out of tokens in the middle of the answer. Retrying would not help. */
    public static class TruncatedOutputException extends RuntimeException {
        public TruncatedOutputException(String message) {
            super(message);
        }
    }

    private LlmClient() {
    }

    /**
     * Sends a chat request and asks the server to constrain the answer to the given JSON schema.
     * The future completes with the JSON text of the answer.
     */
    public static CompletableFuture<String> chatJson(int port, String system, String user, JsonObject schema,
                                                     int maxTokens, double temperature, int timeoutSeconds) {
        JsonObject body = new JsonObject();

        JsonArray messages = new JsonArray();
        messages.add(message("system", system));
        messages.add(message("user", user));
        body.add("messages", messages);

        body.addProperty("max_tokens", maxTokens);
        body.addProperty("temperature", temperature);
        body.addProperty("stream", false);

        // Force valid JSON that matches the schema (llama.cpp grammar-constrained decoding).
        JsonObject jsonSchema = new JsonObject();
        jsonSchema.addProperty("name", "story_chapter");
        jsonSchema.addProperty("strict", true);
        jsonSchema.add("schema", schema);
        JsonObject responseFormat = new JsonObject();
        responseFormat.addProperty("type", "json_schema");
        responseFormat.add("json_schema", jsonSchema);
        body.add("response_format", responseFormat);

        // Qwen3-style models: skip the "thinking" phase (ignored by other models).
        JsonObject templateKwargs = new JsonObject();
        templateKwargs.addProperty("enable_thinking", false);
        body.add("chat_template_kwargs", templateKwargs);

        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/v1/chat/completions"))
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(body), StandardCharsets.UTF_8))
                .build();

        return HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .thenApply(response -> {
                    if (response.statusCode() != 200) {
                        throw new IllegalStateException("llama-server ответил " + response.statusCode()
                                + ": " + shorten(response.body(), 300));
                    }
                    JsonObject root = JsonParser.parseString(response.body()).getAsJsonObject();
                    JsonObject choice = root.getAsJsonArray("choices").get(0).getAsJsonObject();
                    JsonElement finish = choice.get("finish_reason");
                    if (finish != null && finish.isJsonPrimitive() && "length".equals(finish.getAsString())) {
                        throw new TruncatedOutputException("Ответ модели обрезан: увеличь maxTokens в config/storymodder-common.toml");
                    }
                    String content = choice.getAsJsonObject("message").get("content").getAsString();
                    content = THINK_BLOCK.matcher(content).replaceAll("").trim();
                    return extractJson(content);
                });
    }

    private static JsonObject message(String role, String content) {
        JsonObject m = new JsonObject();
        m.addProperty("role", role);
        m.addProperty("content", content);
        return m;
    }

    /** Cuts the text down to the outermost {...} in case the model added anything around the JSON. */
    private static String extractJson(String text) {
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) {
            throw new IllegalStateException("Модель не вернула JSON: " + shorten(text, 200));
        }
        return text.substring(start, end + 1);
    }

    private static String shorten(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }
}
