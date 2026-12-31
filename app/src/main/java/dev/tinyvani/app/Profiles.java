package dev.tinyvani.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Workflow profiles: a language pack + language choice plus an optional
 * post-processing step. A profile with no API key never touches the network;
 * the local regex cleanup is the offline fallback.
 */
public final class Profiles {

    public static final String POST_NONE = "none";
    public static final String POST_REGEX = "regex";
    public static final String POST_OPENAI = "openai";   // any OpenAI-compatible endpoint
    public static final String POST_GEMINI = "gemini";

    public static final class Profile {
        public String id = UUID.randomUUID().toString();
        public String name = "Profile";
        /** File name of the .tzf pack, or "" for the remembered/first pack. */
        public String packName = "";
        /** Language code, or "auto". */
        public String lang = "auto";
        public String postMode = POST_NONE;
        public String endpoint = "";
        public String model = "";
        public String apiKey = "";
        public String prompt = "";
        public boolean trailingSpace = true;
        /** IME/toolbar: press Enter after inserting. */
        public boolean autoSend = false;
        /** Local find => replace rules, one per line (';' also separates). */
        public String replacements = "";

        public boolean usesNetwork() {
            return (POST_OPENAI.equals(postMode) || POST_GEMINI.equals(postMode))
                    && !apiKey.trim().isEmpty();
        }

        JSONObject toJson() throws Exception {
            JSONObject o = new JSONObject();
            o.put("id", id);
            o.put("name", name);
            o.put("pack", packName);
            o.put("lang", lang);
            o.put("post", postMode);
            o.put("endpoint", endpoint);
            o.put("model", model);
            o.put("key", apiKey);
            o.put("prompt", prompt);
            o.put("trailing", trailingSpace);
            o.put("send", autoSend);
            o.put("rules", replacements);
            return o;
        }

        static Profile fromJson(JSONObject o) {
            Profile p = new Profile();
            p.id = o.optString("id", p.id);
            p.name = o.optString("name", "Profile");
            p.packName = o.optString("pack", "");
            p.lang = o.optString("lang", "auto");
            p.postMode = o.optString("post", POST_NONE);
            p.endpoint = o.optString("endpoint", "");
            p.model = o.optString("model", "");
            p.apiKey = o.optString("key", "");
            p.prompt = o.optString("prompt", "");
            p.trailingSpace = o.optBoolean("trailing", true);
            p.autoSend = o.optBoolean("send", false);
            p.replacements = o.optString("rules", "");
            return p;
        }
    }

    private static final String PREFS = "tinyvani_profiles";
    private static final String KEY_LIST = "list";
    private static final String KEY_ACTIVE = "active";

    private final SharedPreferences prefs;

    public Profiles(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public List<Profile> all() {
        List<Profile> out = new ArrayList<>();
        String raw = prefs.getString(KEY_LIST, null);
        if (raw == null) {
            out.add(builtinRaw());
            out.add(builtinClean());
            out.add(builtinHinglish());
            out.add(builtinMeeting());
            save(out);
            return out;
        }
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                out.add(Profile.fromJson(arr.getJSONObject(i)));
            }
        } catch (Exception ignored) {
            // fall through: caller gets built-ins below if empty
        }
        if (out.isEmpty()) {
            out.add(builtinRaw());
        }
        return out;
    }

    public void save(List<Profile> list) {
        try {
            JSONArray arr = new JSONArray();
            for (Profile p : list) {
                arr.put(p.toJson());
            }
            prefs.edit().putString(KEY_LIST, arr.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    public Profile active() {
        List<Profile> list = all();
        String id = prefs.getString(KEY_ACTIVE, null);
        for (Profile p : list) {
            if (p.id.equals(id)) {
                return p;
            }
        }
        return list.get(0);
    }

    public void setActive(Profile p) {
        prefs.edit().putString(KEY_ACTIVE, p.id).apply();
    }

    /** Moves the active selection to the next profile and returns it. */
    public Profile cycle() {
        List<Profile> list = all();
        Profile cur = active();
        int idx = list.indexOf(cur);
        Profile next = list.get((idx + 1) % list.size());
        setActive(next);
        return next;
    }

    public void upsert(Profile p) {
        List<Profile> list = all();
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(p.id)) {
                list.set(i, p);
                save(list);
                return;
            }
        }
        list.add(p);
        save(list);
    }

    // --- built-ins -----------------------------------------------------------

    public static Profile builtinRaw() {
        Profile p = new Profile();
        p.id = "builtin-raw";
        p.name = "Raw dictation";
        p.postMode = POST_NONE;
        return p;
    }

    public static Profile builtinClean() {
        Profile p = new Profile();
        p.id = "builtin-clean";
        p.name = "Clean punctuation & casing";
        p.postMode = POST_REGEX;
        p.prompt = "Improve punctuation and casing. Don't paraphrase.";
        return p;
    }

    public static Profile builtinHinglish() {
        Profile p = new Profile();
        p.id = "builtin-hinglish";
        p.name = "Hinglish (Hindi + English)";
        p.packName = "hi-mr-ur.tzf";
        p.lang = "auto";
        p.postMode = POST_REGEX;
        p.prompt = "Clean up Hinglish: keep Hindi in Devanagari and English words as spoken. "
                + "Fix punctuation and casing only. Don't translate or paraphrase.";
        return p;
    }

    public static Profile builtinMeeting() {
        Profile p = new Profile();
        p.id = "builtin-meeting";
        p.name = "Meeting notes";
        p.postMode = POST_REGEX;
        p.prompt = "Turn the transcript into tidy notes: short sentences, one idea per line. "
                + "Keep names and numbers exactly as spoken.";
        return p;
    }

    /** Template the user fills with their own key (Groq shown as the example). */
    public static Profile templateGroq() {
        Profile p = new Profile();
        p.name = "AI clean-up (Groq)";
        p.postMode = POST_OPENAI;
        p.endpoint = "https://api.groq.com/openai/v1/chat/completions";
        p.model = "llama-3.3-70b-versatile";
        p.prompt = "Improve punctuation and casing. Don't paraphrase. Return only the cleaned text.";
        return p;
    }

    public static Profile templateOpenAi() {
        Profile p = new Profile();
        p.name = "AI clean-up (OpenAI)";
        p.postMode = POST_OPENAI;
        p.endpoint = "https://api.openai.com/v1/chat/completions";
        p.model = "gpt-4o-mini";
        p.prompt = "Improve punctuation and casing. Don't paraphrase. Return only the cleaned text.";
        return p;
    }

    public static Profile templateGemini() {
        Profile p = new Profile();
        p.name = "AI clean-up (Gemini)";
        p.postMode = POST_GEMINI;
        p.endpoint = "";
        p.model = "gemini-2.0-flash";
        p.prompt = "Improve punctuation and casing. Don't paraphrase. Return only the cleaned text.";
        return p;
    }

    // --- prompt library & provider presets (Whisperian-style) ----------------

    /** Built-in post-processing prompts the user can pick from. */
    public static final String[] PROMPT_LIBRARY = {
            "Improve punctuation and casing. Don't paraphrase.",
            "Fix obvious transcription mistakes, but do not change the meaning.",
            "Keep the output verbatim. Preserve filler words and self-corrections for context.",
            "Remove filler words (um, uh, er), but keep the original tone and meaning.",
            "Turn this into a clean, friendly email with a short greeting and sign-off.",
            "Rewrite as a concise Slack/Teams message. Keep it direct.",
            "Turn this into tidy meeting notes: short sentences, one idea per line.",
            "Clean up Hinglish: keep Hindi in Devanagari and English words as spoken. Fix punctuation and casing only. Don't translate or paraphrase.",
    };

    public static final class Provider {
        public final String name;
        public final String endpoint;
        public final String model;
        public final String mode;
        public final String tag;

        Provider(String name, String endpoint, String model, String mode, String tag) {
            this.name = name;
            this.endpoint = endpoint;
            this.model = model;
            this.mode = mode;
            this.tag = tag;
        }
    }

    /** OpenAI-compatible post-processing presets (bring your own key). */
    public static final Provider[] PROVIDERS = {
            new Provider("Groq",
                    "https://api.groq.com/openai/v1/chat/completions",
                    "llama-3.3-70b-versatile", POST_OPENAI, "Post-processing"),
            new Provider("OpenAI",
                    "https://api.openai.com/v1/chat/completions",
                    "gpt-4o-mini", POST_OPENAI, "Post-processing"),
            new Provider("Gemini",
                    "",
                    "gemini-2.0-flash", POST_GEMINI, "Post-processing"),
            new Provider("Cerebras",
                    "https://api.cerebras.ai/v1/chat/completions",
                    "llama-3.3-70b", POST_OPENAI, "Post-processing"),
            new Provider("OpenRouter",
                    "https://openrouter.ai/api/v1/chat/completions",
                    "openai/gpt-4o-mini", POST_OPENAI, "Post-processing"),
            new Provider("Custom (OpenAI-compatible)",
                    "https://api.openai.com/v1/chat/completions",
                    "gpt-4o-mini", POST_OPENAI, "Post-processing"),
    };
}
