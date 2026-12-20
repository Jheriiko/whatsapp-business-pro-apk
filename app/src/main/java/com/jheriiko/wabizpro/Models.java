package com.jheriiko.wabizpro;

public final class Models {
    public static final long WINDOW_24H_SECONDS = 24L * 60L * 60L;

    public static class ChatItem {
        public String waId = "";
        public String name = "";
        public String mode = "manual"; // "ai" | "manual"
        public String label = "";      // "" | "Nuevo" | "Cotizado" | "Agendado" | "Cerrado"
        public String prompt = "";
        public int unread = 0;
        public boolean pinned = false;
        public boolean archived = false;
        public boolean muted = false;
        public long lastInboundTs = 0;
        public String lastMsg = "";
        public String lastRole = "";
        public String lastStatus = "";
        public long lastTs = 0;

        public String displayName() {
            return (name != null && !name.trim().isEmpty()) ? name.trim() : waId;
        }

        public boolean isWindowOpen() {
            if (lastInboundTs <= 0) return false;
            long now = System.currentTimeMillis() / 1000L;
            return (lastInboundTs + WINDOW_24H_SECONDS) > now;
        }

        public long windowSecondsLeft() {
            if (lastInboundTs <= 0) return 0;
            long now = System.currentTimeMillis() / 1000L;
            return Math.max(0L, (lastInboundTs + WINDOW_24H_SECONDS) - now);
        }
    }

    public static class MessageItem {
        public String waMsgId = "";
        public String chatId = "";
        public String role = "in";     // "in" | "me" | "ai" | "system"
        public String type = "text";   // "text" | "template" | "image" | "audio" | "document"
        public String text = "";
        public String replyTo = "";
        public String replyPreview = "";
        public String reaction = "";
        public String status = "sent"; // "pending" | "sent" | "delivered" | "read" | "failed"
        public String error = "";
        public long ts = 0;
    }

    public static class TemplateItem {
        public String name = "";
        public String language = "es";
        public String category = "";
        public String bodyPreview = "";
    }

    public static class ApiResult {
        public boolean ok;
        public String messageId = "";
        public String error = "";
        public int httpCode = 0;

        public static ApiResult success(String msgId) {
            ApiResult r = new ApiResult();
            r.ok = true;
            r.messageId = msgId != null ? msgId : "";
            return r;
        }

        public static ApiResult fail(int code, String err) {
            ApiResult r = new ApiResult();
            r.ok = false;
            r.httpCode = code;
            r.error = err != null ? err : "Error de red";
            return r;
        }
    }
}
