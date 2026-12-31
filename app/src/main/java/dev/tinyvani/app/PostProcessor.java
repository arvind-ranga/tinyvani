package dev.tinyvani.app;

import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Scanner;

/**
 * Optional post-processing for a dictation result.
 *
 * Order is always: raw text first, then the chosen step. Any network failure
 * falls back to the local cleanup, so text is never lost when a provider or
 * the connection is down. Network use happens only for profiles that carry a
 * user-supplied API key; that is the only reason the app asks for INTERNET.
 */
public final class PostProcessor {

    private PostProcessor() {
    }

    /** Runs on a background thread (never the engine thread, never the UI). */
    public static String apply(Profiles.Profile profile, String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return "";
        }
        String replaced = applyReplacements(profile == null ? "" : profile.replacements, raw);
        if (profile == null || Profiles.POST_NONE.equals(profile.postMode)) {
            return replaced.trim();
        }
        raw = replaced;
        if (Profiles.POST_REGEX.equals(profile.postMode) || !profile.usesNetwork()) {
            return regex(raw);
        }
        try {
            String out = Profiles.POST_GEMINI.equals(profile.postMode)
                    ? gemini(profile, raw)
                    : openAiCompatible(profile, raw);
            if (out != null && !out.trim().isEmpty()) {
                return out.trim();
            }
        } catch (Throwable t) {
            Log.w("tinyvani", "post-processing failed, using local cleanup", t);
        }
        return regex(raw);
    }

    /** Local find => replace rules (';' or newline separated), applied first. */
    public static String applyReplacements(String rules, String text) {
        if (rules == null || rules.trim().isEmpty() || text == null) {
            return text == null ? "" : text;
        }
        String out = text;
        for (String part : rules.split("[;\\n]")) {
            String rule = part.trim();
            if (rule.isEmpty()) {
                continue;
            }
            int arrow = rule.indexOf("=>");
            if (arrow < 0) {
                arrow = rule.indexOf("->");
            }
            if (arrow < 0) {
                continue;
            }
            String from = rule.substring(0, arrow).trim();
            String to = rule.substring(arrow + 2).trim();
            if (!from.isEmpty()) {
                out = out.replace(from, to);
            }
        }
        return out;
    }

    /** Conservative offline cleanup: spacing, sentence casing, final full stop. */
    public static String regex(String raw) {
        String s = raw.replaceAll("\\s+", " ").trim();
        s = s.replaceAll("\\s+([,.!?])", "$1");
        s = s.replaceAll("([.!?])\\s*([a-z])", "$1 $2");
        if (!s.isEmpty()) {
            StringBuilder sb = new StringBuilder(s);
            sb.setCharAt(0, Character.toUpperCase(sb.charAt(0)));
            // Capitalise the first letter after ". " / "! " / "? " when lower-case.
            for (int i = 1; i + 1 < sb.length(); i++) {
                char c = sb.charAt(i);
                if ((c == '.' || c == '!' || c == '?') && sb.charAt(i + 1) == ' ') {
                    int j = i + 2;
                    if (j < sb.length() && Character.isLowerCase(sb.charAt(j))) {
                        sb.setCharAt(j, Character.toUpperCase(sb.charAt(j)));
                    }
                }
            }
            s = sb.toString();
        }
        return s;
    }

    private static String openAiCompatible(Profiles.Profile p, String text) throws Exception {
        String endpoint = p.endpoint == null || p.endpoint.trim().isEmpty()
                ? "https://api.openai.com/v1/chat/completions" : p.endpoint.trim();
        JSONObject body = new JSONObject();
        body.put("model", p.model == null || p.model.trim().isEmpty() ? "gpt-4o-mini" : p.model.trim());
        body.put("temperature", 0.2);
        JSONArray msgs = new JSONArray();
        msgs.put(new JSONObject()
                .put("role", "system")
                .put("content", promptOf(p)));
        msgs.put(new JSONObject()
                .put("role", "user")
                .put("content", text));
        body.put("messages", msgs);

        JSONObject root = postJson(endpoint, body.toString(), p.apiKey.trim());
        JSONArray choices = root.optJSONArray("choices");
        if (choices == null || choices.length() == 0) {
            return null;
        }
        JSONObject msg = choices.getJSONObject(0).optJSONObject("message");
        return msg == null ? null : msg.optString("content", null);
    }

    private static String gemini(Profiles.Profile p, String text) throws Exception {
        String model = p.model == null || p.model.trim().isEmpty()
                ? "gemini-2.0-flash" : p.model.trim();
        String endpoint = "https://generativelanguage.googleapis.com/v1beta/models/"
                + model + ":generateContent?key=" + p.apiKey.trim();
        JSONObject part = new JSONObject().put("text", promptOf(p) + "\n\n" + text);
        JSONObject content = new JSONObject().put("parts", new JSONArray().put(part));
        JSONObject body = new JSONObject().put("contents", new JSONArray().put(content));

        JSONObject root = postJson(endpoint, body.toString(), null);
        JSONArray candidates = root.optJSONArray("candidates");
        if (candidates == null || candidates.length() == 0) {
            return null;
        }
        JSONObject c0 = candidates.getJSONObject(0).optJSONObject("content");
        if (c0 == null) {
            return null;
        }
        JSONArray parts = c0.optJSONArray("parts");
        if (parts == null || parts.length() == 0) {
            return null;
        }
        return parts.getJSONObject(0).optString("text", null);
    }

    private static String promptOf(Profiles.Profile p) {
        String prompt = p.prompt == null ? "" : p.prompt.trim();
        return prompt.isEmpty()
                ? "Improve punctuation and casing. Don't paraphrase. Return only the cleaned text."
                : prompt;
    }

    private static JSONObject postJson(String endpoint, String json, String bearer) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(endpoint).openConnection();
        try {
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(30000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            if (bearer != null && !bearer.isEmpty()) {
                conn.setRequestProperty("Authorization", "Bearer " + bearer);
            }
            try (OutputStream os = conn.getOutputStream()) {
                os.write(json.getBytes(StandardCharsets.UTF_8));
            }
            int code = conn.getResponseCode();
            java.io.InputStream in = code >= 200 && code < 300
                    ? conn.getInputStream() : conn.getErrorStream();
            String response = readAll(in);
            if (code < 200 || code >= 300) {
                throw new IllegalStateException("provider returned HTTP " + code);
            }
            return new JSONObject(response);
        } finally {
            conn.disconnect();
        }
    }

    private static String readAll(java.io.InputStream in) throws Exception {
        if (in == null) {
            return "";
        }
        try (Scanner sc = new Scanner(in, "UTF-8")) {
            sc.useDelimiter("\\A");
            return sc.hasNext() ? sc.next() : "";
        }
    }
}
