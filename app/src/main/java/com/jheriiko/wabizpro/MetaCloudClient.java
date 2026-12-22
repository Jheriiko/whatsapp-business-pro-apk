package com.jheriiko.wabizpro;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Cliente directo HTTPS hacia Meta WhatsApp Business Cloud API (sin Termux).
 * Los tokens se configuran dentro de la app y se guardan solo localmente en el dispositivo.
 */
public class MetaCloudClient {
    private static final String GRAPH_BASE = "https://graph.facebook.com/v21.0";

    private final String phoneNumberId;
    private final String wabaId;
    private final String accessToken;

    public MetaCloudClient(String phoneNumberId, String wabaId, String accessToken) {
        this.phoneNumberId = phoneNumberId != null ? phoneNumberId.trim() : "";
        this.wabaId = wabaId != null ? wabaId.trim() : "";
        this.accessToken = accessToken != null ? accessToken.trim() : "";
    }

    public boolean isConfigured() {
        return !phoneNumberId.isEmpty() && !accessToken.isEmpty();
    }

    public Models.ApiResult sendText(String toWaId, String bodyText, String replyToMsgId) {
        if (!isConfigured()) {
            return Models.ApiResult.fail(0, "Configura Phone Number ID y Access Token en Ajustes.");
        }
        try {
            JSONObject payload = new JSONObject();
            payload.put("messaging_product", "whatsapp");
            payload.put("recipient_type", "individual");
            putRecipient(payload, toWaId);
            payload.put("type", "text");
            JSONObject textObj = new JSONObject();
            textObj.put("preview_url", true);
            textObj.put("body", bodyText);
            payload.put("text", textObj);

            if (replyToMsgId != null && !replyToMsgId.isEmpty() && !replyToMsgId.startsWith("local_")) {
                JSONObject ctx = new JSONObject();
                ctx.put("message_id", replyToMsgId);
                payload.put("context", ctx);
            }
            return postMessage(payload);
        } catch (Exception e) {
            return Models.ApiResult.fail(0, e.getMessage());
        }
    }

    public Models.ApiResult sendReaction(String toWaId, String targetMsgId, String emoji) {
        if (!isConfigured()) return Models.ApiResult.fail(0, "API no configurada");
        if (targetMsgId == null || targetMsgId.startsWith("local_")) {
            return Models.ApiResult.success(targetMsgId);
        }
        try {
            JSONObject payload = new JSONObject();
            payload.put("messaging_product", "whatsapp");
            putRecipient(payload, toWaId);
            payload.put("type", "reaction");
            JSONObject rx = new JSONObject();
            rx.put("message_id", targetMsgId);
            rx.put("emoji", emoji != null ? emoji : "");
            payload.put("reaction", rx);
            return postMessage(payload);
        } catch (Exception e) {
            return Models.ApiResult.fail(0, e.getMessage());
        }
    }

    public Models.ApiResult sendTemplate(String toWaId, String templateName, String langCode) {
        if (!isConfigured()) {
            return Models.ApiResult.fail(0, "Configura Phone Number ID y Access Token en Ajustes.");
        }
        try {
            JSONObject payload = new JSONObject();
            payload.put("messaging_product", "whatsapp");
            putRecipient(payload, toWaId);
            payload.put("type", "template");
            JSONObject tpl = new JSONObject();
            tpl.put("name", templateName);
            JSONObject lang = new JSONObject();
            lang.put("code", (langCode == null || langCode.isEmpty()) ? "es" : langCode);
            tpl.put("language", lang);
            payload.put("template", tpl);
            return postMessage(payload);
        } catch (Exception e) {
            return Models.ApiResult.fail(0, e.getMessage());
        }
    }

    public List<Models.TemplateItem> fetchApprovedTemplates() throws Exception {
        List<Models.TemplateItem> out = new ArrayList<>();
        if (wabaId.isEmpty() || accessToken.isEmpty()) return out;
        String urlStr = GRAPH_BASE + "/" + wabaId + "/message_templates?status=APPROVED&limit=50";
        HttpURLConnection conn = openConn(urlStr, "GET");
        int code = conn.getResponseCode();
        String resp = readStream(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
        if (code >= 400) throw new Exception("HTTP " + code + ": " + extractMetaError(resp));

        JSONObject root = new JSONObject(resp);
        JSONArray data = root.optJSONArray("data");
        if (data == null) return out;
        for (int i = 0; i < data.length(); i++) {
            JSONObject t = data.getJSONObject(i);
            Models.TemplateItem item = new Models.TemplateItem();
            item.name = t.optString("name", "");
            item.language = t.optString("language", "es");
            item.category = t.optString("category", "");
            JSONArray comps = t.optJSONArray("components");
            if (comps != null) {
                for (int j = 0; j < comps.length(); j++) {
                    JSONObject comp = comps.getJSONObject(j);
                    if ("BODY".equalsIgnoreCase(comp.optString("type"))) {
                        item.bodyPreview = comp.optString("text", "");
                        break;
                    }
                }
            }
            if (!item.name.isEmpty()) out.add(item);
        }
        return out;
    }

    /**
     * Sincronización opcional contra un webhook en la nube (por ejemplo Cloudflare Worker).
     * Debe responder JSON: { "messages": [...], "statuses": [...] }
     */
    public JSONObject syncFromCloudWebhook(String syncUrl, String apiKey, long sinceTs) throws Exception {
        if (syncUrl == null || syncUrl.trim().isEmpty()) return null;
        String sep = syncUrl.contains("?") ? "&" : "?";
        String fullUrl = syncUrl.trim() + sep + "since=" + sinceTs;
        HttpURLConnection conn = (HttpURLConnection) new URL(fullUrl).openConnection();
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(12000);
        conn.setReadTimeout(12000);
        if (apiKey != null && !apiKey.trim().isEmpty()) {
            conn.setRequestProperty("Authorization", "Bearer " + apiKey.trim());
        }
        int code = conn.getResponseCode();
        String resp = readStream(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
        if (code >= 400) throw new Exception("Sync HTTP " + code);
        return new JSONObject(resp);
    }

    private Models.ApiResult postMessage(JSONObject payload) throws Exception {
        String urlStr = GRAPH_BASE + "/" + phoneNumberId + "/messages";
        HttpURLConnection conn = openConn(urlStr, "POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        byte[] bytes = payload.toString().getBytes(StandardCharsets.UTF_8);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(bytes);
        }
        int code = conn.getResponseCode();
        String resp = readStream(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
        if (code >= 400) {
            return Models.ApiResult.fail(code, extractMetaError(resp));
        }
        JSONObject obj = new JSONObject(resp);
        JSONArray msgs = obj.optJSONArray("messages");
        String id = (msgs != null && msgs.length() > 0) ? msgs.getJSONObject(0).optString("id", "") : "";
        return Models.ApiResult.success(id);
    }

    private HttpURLConnection openConn(String urlStr, String method) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setRequestMethod(method);
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(15000);
        conn.setRequestProperty("Authorization", "Bearer " + accessToken);
        return conn;
    }

    private static String readStream(InputStream is) throws Exception {
        if (is == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
        }
        return sb.toString();
    }

    private static String extractMetaError(String raw) {
        try {
            JSONObject obj = new JSONObject(raw);
            JSONObject err = obj.optJSONObject("error");
            if (err != null) return err.optString("message", raw);
        } catch (Exception ignored) {}
        return raw;
    }

    public static boolean isBsuid(String input) {
        if (input == null) return false;
        return input.trim().matches("^[A-Za-z]{2}\\.[A-Za-z0-9]+$");
    }

    public static String normalizeRecipient(String input) {
        if (input == null) return "";
        String t = input.trim();
        if (isBsuid(t)) {
            return t.substring(0, 2).toUpperCase(java.util.Locale.ROOT) + t.substring(2);
        }
        return sanitizePhone(t);
    }

    private static void putRecipient(JSONObject payload, String raw) throws Exception {
        String norm = normalizeRecipient(raw);
        if (isBsuid(norm)) payload.put("recipient", norm);
        else payload.put("to", norm);
    }

    public static String sanitizePhone(String input) {
        if (input == null) return "";
        return input.replaceAll("[^0-9]", "");
    }
}
