package com.daypulse.fetcher;

import com.daypulse.exception.NetworkUnavailableException;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

/**
 * Live Google Gemini REST API client powered exclusively by Java 21 {@link HttpClient}
 * and loop-based JSON escaping/parsing (zero external JSON or HTTP dependencies).
 */
public class GeminiAssistantFetcher {

    public static final String MODEL_FLASH_LITE = "gemini-3.5-flash-lite";

    private static final String ENDPOINT_PREFIX = "https://generativelanguage.googleapis.com/v1beta/models/";
    private static final String ENDPOINT_SUFFIX = ":generateContent";
    private static final String ENV_KEY_NAME = "GEMINI_API_KEY";
    private static final Path DEFAULT_KEY_PATH = Path.of("api-key.txt");

    private static final int CONNECT_TIMEOUT_SEC = 8;
    private static final int REQUEST_TIMEOUT_SEC = 15;

    private final HttpClient httpClient;
    private final Path apiKeyFile;

    public GeminiAssistantFetcher() {
        this(DEFAULT_KEY_PATH);
    }

    public GeminiAssistantFetcher(Path apiKeyFile) {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(CONNECT_TIMEOUT_SEC))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        if (apiKeyFile == null) {
            this.apiKeyFile = resolveDefaultKeyPath();
        } else {
            this.apiKeyFile = apiKeyFile;
        }
    }

    private static Path resolveDefaultKeyPath() {
        Path localKey = DEFAULT_KEY_PATH;
        if (Files.exists(localKey)) {
            return localKey;
        }
        Path cwd = localKey.toAbsolutePath().getParent();
        if (cwd != null && Files.isDirectory(cwd.resolve("src")) && Files.isWritable(cwd)) {
            return localKey;
        }
        return Path.of(System.getProperty("user.home"), ".daypulse", "api-key.txt");
    }

    public String getSelectedModel() {
        return MODEL_FLASH_LITE;
    }

    public boolean hasEnvApiKey() {
        String env = System.getenv(ENV_KEY_NAME);
        return env != null && !env.trim().isEmpty();
    }

    public boolean hasApiKey() {
        return !resolveApiKey().isEmpty();
    }

    public String resolveApiKey() {
        String env = System.getenv(ENV_KEY_NAME);
        if (env != null) {
            String trimmedEnv = env.trim();
            if (!trimmedEnv.isEmpty()) {
                return trimmedEnv;
            }
        }
        if (!Files.exists(apiKeyFile)) {
            return "";
        }
        try (BufferedReader reader = new BufferedReader(new FileReader(apiKeyFile.toFile(), StandardCharsets.UTF_8))) {
            String line = reader.readLine();
            if (line == null) {
                return "";
            }
            return line.trim();
        } catch (IOException ex) {
            return "";
        }
    }

    public void saveApiKey(String rawKey) throws IOException {
        if (rawKey == null) {
            clearApiKey();
            return;
        }
        String trimmed = rawKey.trim();
        if (trimmed.isEmpty()) {
            clearApiKey();
            return;
        }
        Path parent = apiKeyFile.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(apiKeyFile.toFile(), StandardCharsets.UTF_8))) {
            writer.write(trimmed);
            writer.newLine();
        }
    }

    public void clearApiKey() throws IOException {
        if (Files.exists(apiKeyFile)) {
            Files.delete(apiKeyFile);
        }
    }

    public String askAssistant(String userPrompt, String sessionContext, boolean simulateOffline)
            throws NetworkUnavailableException {
        return askAssistant(userPrompt, sessionContext, "", simulateOffline);
    }

    public String askAssistant(
            String userPrompt,
            String sessionContext,
            String recentHistory,
            boolean simulateOffline)
            throws NetworkUnavailableException {
        if (simulateOffline) {
            throw new NetworkUnavailableException("Simulated offline mode is enabled in the Dev panel.");
        }
        String apiKey = resolveApiKey();
        if (apiKey.isEmpty()) {
            throw new NetworkUnavailableException("No Gemini API key configured (set GEMINI_API_KEY or save api-key.txt).");
        }
        String cleanedPrompt;
        if (userPrompt == null) {
            cleanedPrompt = "";
        } else {
            cleanedPrompt = userPrompt.trim();
        }
        if (cleanedPrompt.isEmpty()) {
            throw new NetworkUnavailableException("Please enter a prompt for DayPulse AI.");
        }

        String framedPrompt = buildFramedPrompt(cleanedPrompt, sessionContext, recentHistory);
        String payload = buildRequestJson(framedPrompt);
        String url = ENDPOINT_PREFIX + MODEL_FLASH_LITE + ENDPOINT_SUFFIX;

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(REQUEST_TIMEOUT_SEC))
                .header("Content-Type", "application/json")
                .header("x-goog-api-key", apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new NetworkUnavailableException("Gemini request was interrupted.", ex);
        } catch (IOException ex) {
            throw new NetworkUnavailableException("Could not reach Gemini API: " + ex.getMessage(), ex);
        }

        int status = response.statusCode();
        if (status != 200) {
            String errMsg = extractJsonStringValue(response.body(), "message");
            if (errMsg != null && !errMsg.isEmpty()) {
                throw new NetworkUnavailableException("Gemini API HTTP " + status + ": " + errMsg);
            }
            throw new NetworkUnavailableException("Gemini API returned HTTP " + status + ".");
        }

        String text = extractTextFromResponse(response.body());
        if (text == null || text.trim().isEmpty()) {
            throw new NetworkUnavailableException("Gemini API returned an empty or malformed response.");
        }
        return text.trim();
    }

    private String buildFramedPrompt(String userPrompt, String sessionContext, String recentHistory) {
        StringBuilder sb = new StringBuilder();
        sb.append("You are DayPulse AI, a concise, practical daily productivity and companion assistant.\n");
        sb.append("You have full live visibility into the entire DayPulse application below.\n");
        sb.append("CRITICAL FORMATTING RULES:\n");
        sb.append("- Respond using clean basic HTML tags ONLY: <h4>, <p>, <ul>, <li>, <strong>.\n");
        sb.append("- Do NOT output Markdown code fences, backticks, ## headings, ** bold markers, or |---| tables.\n");
        sb.append("- Keep your answer direct, accurate to the live app state, and actionable.\n\n");
        if (sessionContext != null && !sessionContext.trim().isEmpty()) {
            sb.append("LIVE DAYPULSE SESSION CONTEXT:\n");
            sb.append(sessionContext.trim()).append("\n\n");
        }
        if (recentHistory != null && !recentHistory.trim().isEmpty()) {
            sb.append("RECENT CONVERSATION:\n");
            sb.append(recentHistory.trim()).append("\n\n");
        }
        sb.append("USER REQUEST:\n").append(userPrompt);
        return sb.toString();
    }

    private String buildRequestJson(String framedPrompt) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"contents\":[{\"role\":\"user\",\"parts\":[{\"text\":\"");
        sb.append(escapeJson(framedPrompt));
        sb.append("\"}]}]}");
        return sb.toString();
    }

    public static String escapeJson(String input) {
        if (input == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(input.length() + 16);
        int len = input.length();
        for (int i = 0; i < len; i++) {
            char ch = input.charAt(i);
            if (ch == '"') {
                out.append("\\\"");
            } else if (ch == '\\') {
                out.append("\\\\");
            } else if (ch == '\b') {
                out.append("\\b");
            } else if (ch == '\f') {
                out.append("\\f");
            } else if (ch == '\n') {
                out.append("\\n");
            } else if (ch == '\r') {
                out.append("\\r");
            } else if (ch == '\t') {
                out.append("\\t");
            } else if (ch < 0x20) {
                String hex = Integer.toHexString(ch);
                out.append("\\u");
                for (int pad = hex.length(); pad < 4; pad++) {
                    out.append('0');
                }
                out.append(hex);
            } else {
                out.append(ch);
            }
        }
        return out.toString();
    }

    /**
     * Extracts the assistant answer {@code "text"} field from a Gemini {@code generateContent}
     * JSON body using pure loop-based parsing (skips internal {@code "thought": true} parts).
     */
    public static String extractTextFromResponse(String json) {
        if (json == null || json.isEmpty()) {
            return "";
        }
        int partsPos = findJsonKeyValueStart(json, "parts", 0);
        if (partsPos < 0) {
            String direct = extractJsonStringValue(json, "text");
            if (direct == null) {
                return "";
            }
            return direct;
        }
        int arrayStart = skipWhitespace(json, partsPos);
        if (arrayStart >= json.length() || json.charAt(arrayStart) != '[') {
            String direct = extractJsonStringValue(json, "text");
            if (direct == null) {
                return "";
            }
            return direct;
        }

        int arrayEnd = findMatchingBracket(json, arrayStart, '[', ']');
        if (arrayEnd < 0) {
            arrayEnd = json.length();
        }

        StringBuilder visible = new StringBuilder();
        String fallbackLastText = "";
        int cursor = arrayStart + 1;
        while (cursor < arrayEnd) {
            cursor = skipWhitespace(json, cursor);
            if (cursor >= arrayEnd) {
                break;
            }
            char c = json.charAt(cursor);
            if (c == '{') {
                int objEnd = findMatchingBracket(json, cursor, '{', '}');
                if (objEnd < 0) {
                    break;
                }
                String partSlice = json.substring(cursor, objEnd + 1);
                boolean isThought = isJsonBooleanTrue(partSlice, "thought");
                String partText = extractJsonStringValue(partSlice, "text");
                if (partText != null && !partText.isEmpty()) {
                    fallbackLastText = partText;
                    if (!isThought) {
                        if (visible.length() > 0) {
                            visible.append('\n');
                        }
                        visible.append(partText);
                    }
                }
                cursor = objEnd + 1;
            } else {
                cursor++;
            }
        }
        if (visible.length() > 0) {
            return visible.toString();
        }
        return fallbackLastText;
    }

    private static String extractJsonStringValue(String json, String key) {
        int valStart = findJsonKeyValueStart(json, key, 0);
        if (valStart < 0) {
            return null;
        }
        int pos = skipWhitespace(json, valStart);
        if (pos >= json.length() || json.charAt(pos) != '"') {
            return null;
        }
        return readJsonString(json, pos);
    }

    private static boolean isJsonBooleanTrue(String json, String key) {
        int valStart = findJsonKeyValueStart(json, key, 0);
        if (valStart < 0) {
            return false;
        }
        int pos = skipWhitespace(json, valStart);
        return pos + 4 <= json.length() && json.startsWith("true", pos);
    }

    private static int findJsonKeyValueStart(String json, String targetKey, int fromIndex) {
        int len = json.length();
        int i = fromIndex;
        while (i < len) {
            char ch = json.charAt(i);
            if (ch == '"') {
                int strEnd = findStringEnd(json, i);
                if (strEnd < 0) {
                    return -1;
                }
                String keyName = decodeStringSlice(json, i + 1, strEnd);
                int afterKey = skipWhitespace(json, strEnd + 1);
                if (afterKey < len && json.charAt(afterKey) == ':') {
                    if (targetKey.equals(keyName)) {
                        return afterKey + 1;
                    }
                }
                i = strEnd + 1;
            } else {
                i++;
            }
        }
        return -1;
    }

    private static int findMatchingBracket(String json, int openIdx, char openCh, char closeCh) {
        int depth = 0;
        int len = json.length();
        int i = openIdx;
        while (i < len) {
            char ch = json.charAt(i);
            if (ch == '"') {
                int strEnd = findStringEnd(json, i);
                if (strEnd < 0) {
                    return -1;
                }
                i = strEnd + 1;
                continue;
            }
            if (ch == openCh) {
                depth++;
            } else if (ch == closeCh) {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
            i++;
        }
        return -1;
    }

    private static int findStringEnd(String s, int openQuoteIdx) {
        int len = s.length();
        int i = openQuoteIdx + 1;
        while (i < len) {
            char ch = s.charAt(i);
            if (ch == '\\') {
                i += 2;
            } else if (ch == '"') {
                return i;
            } else {
                i++;
            }
        }
        return -1;
    }

    private static String readJsonString(String json, int openQuoteIdx) {
        int endQuoteIdx = findStringEnd(json, openQuoteIdx);
        if (endQuoteIdx < 0) {
            return null;
        }
        return decodeStringSlice(json, openQuoteIdx + 1, endQuoteIdx);
    }

    private static String decodeStringSlice(String s, int start, int end) {
        StringBuilder out = new StringBuilder(Math.max(8, end - start));
        int i = start;
        while (i < end) {
            char ch = s.charAt(i);
            if (ch == '\\' && i + 1 < end) {
                char next = s.charAt(i + 1);
                if (next == '"' || next == '\\' || next == '/') {
                    out.append(next);
                    i += 2;
                } else if (next == 'n') {
                    out.append('\n');
                    i += 2;
                } else if (next == 'r') {
                    out.append('\r');
                    i += 2;
                } else if (next == 't') {
                    out.append('\t');
                    i += 2;
                } else if (next == 'b') {
                    out.append('\b');
                    i += 2;
                } else if (next == 'f') {
                    out.append('\f');
                    i += 2;
                } else if (next == 'u' && i + 5 < end) {
                    String hex = s.substring(i + 2, i + 6);
                    try {
                        int code = Integer.parseInt(hex, 16);
                        out.append((char) code);
                        i += 6;
                    } catch (NumberFormatException ex) {
                        out.append(next);
                        i += 2;
                    }
                } else {
                    out.append(next);
                    i += 2;
                }
            } else {
                out.append(ch);
                i++;
            }
        }
        return out.toString();
    }

    private static int skipWhitespace(String s, int index) {
        int i = index;
        int len = s.length();
        while (i < len) {
            char ch = s.charAt(i);
            if (ch != ' ' && ch != '\n' && ch != '\r' && ch != '\t') {
                break;
            }
            i++;
        }
        return i;
    }
}
