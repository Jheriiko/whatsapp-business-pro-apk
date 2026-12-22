package com.jheriiko.wabizpro;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

public class DbHelper extends SQLiteOpenHelper {
    private static final String DB_NAME = "wabiz_pro.db";
    private static final int DB_VERSION = 1;

    public DbHelper(Context ctx) {
        super(ctx, DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS chats (" +
                "wa_id TEXT PRIMARY KEY," +
                "name TEXT DEFAULT ''," +
                "mode TEXT DEFAULT 'manual'," +
                "label TEXT DEFAULT ''," +
                "prompt TEXT DEFAULT ''," +
                "unread INTEGER DEFAULT 0," +
                "pinned INTEGER DEFAULT 0," +
                "archived INTEGER DEFAULT 0," +
                "muted INTEGER DEFAULT 0," +
                "last_inbound_ts INTEGER DEFAULT 0," +
                "last_msg TEXT DEFAULT ''," +
                "last_role TEXT DEFAULT ''," +
                "last_status TEXT DEFAULT ''," +
                "last_ts INTEGER DEFAULT 0" +
            ")"
        );
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS messages (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "wa_msg_id TEXT UNIQUE," +
                "chat_id TEXT NOT NULL," +
                "role TEXT NOT NULL," +
                "type TEXT DEFAULT 'text'," +
                "text TEXT DEFAULT ''," +
                "reply_to TEXT DEFAULT ''," +
                "reply_preview TEXT DEFAULT ''," +
                "reaction TEXT DEFAULT ''," +
                "status TEXT DEFAULT 'sent'," +
                "error TEXT DEFAULT ''," +
                "ts INTEGER NOT NULL" +
            ")"
        );
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_msg_chat_ts ON messages(chat_id, ts)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // Futuras migraciones
    }

    @Override
    public void onOpen(SQLiteDatabase db) {
        super.onOpen(db);
        if (!db.isReadOnly()) {
            db.execSQL("UPDATE chats SET name = '' WHERE LOWER(TRIM(name)) = 'vectra bot'");
            db.execSQL("UPDATE messages SET role = 'ai' WHERE LOWER(TRIM(role)) IN ('out','assistant','bot')");
            db.execSQL("UPDATE chats SET last_role = 'ai' WHERE LOWER(TRIM(last_role)) IN ('out','assistant','bot')");
        }
    }

    private static boolean isBotName(String name) {
        return name != null && name.trim().equalsIgnoreCase("Vectra Bot");
    }

    public synchronized void ensureChat(String waId, String name) {
        if (isBotName(name)) name = "";
        SQLiteDatabase db = getWritableDatabase();
        long now = System.currentTimeMillis() / 1000L;
        Cursor c = db.rawQuery("SELECT name FROM chats WHERE wa_id = ?", new String[]{waId});
        boolean exists = c.moveToFirst();
        String existingName = exists ? c.getString(0) : "";
        c.close();

        if (!exists) {
            ContentValues cv = new ContentValues();
            cv.put("wa_id", waId);
            cv.put("name", name != null ? name : "");
            cv.put("last_ts", now);
            db.insert("chats", null, cv);
        } else if (name != null && !name.trim().isEmpty() && !name.equals(existingName)) {
            ContentValues cv = new ContentValues();
            cv.put("name", name.trim());
            db.update("chats", cv, "wa_id = ?", new String[]{waId});
        }
    }

    public synchronized void saveMessage(Models.MessageItem m, String contactName, boolean incUnread) {
        if (m.chatId == null || m.chatId.isEmpty()) return;
        if (m.ts <= 0) m.ts = System.currentTimeMillis() / 1000L;
        if (m.waMsgId == null || m.waMsgId.isEmpty()) {
            m.waMsgId = "local_" + System.currentTimeMillis() + "_" + (int) (Math.random() * 999);
        }

        ensureChat(m.chatId, ("in".equals(m.role) && !isBotName(contactName)) ? contactName : "");
        SQLiteDatabase db = getWritableDatabase();

        ContentValues cv = new ContentValues();
        cv.put("wa_msg_id", m.waMsgId);
        cv.put("chat_id", m.chatId);
        cv.put("role", m.role);
        cv.put("type", m.type);
        cv.put("text", m.text);
        cv.put("reply_to", m.replyTo != null ? m.replyTo : "");
        cv.put("reply_preview", m.replyPreview != null ? m.replyPreview : "");
        cv.put("reaction", m.reaction != null ? m.reaction : "");
        cv.put("status", m.status != null ? m.status : "sent");
        cv.put("error", m.error != null ? m.error : "");
        cv.put("ts", m.ts);
        long rowId = db.insertWithOnConflict("messages", null, cv, SQLiteDatabase.CONFLICT_IGNORE);

        if (rowId != -1) {
            if ("in".equals(m.role)) {
                db.execSQL(
                    "UPDATE chats SET last_inbound_ts = MAX(last_inbound_ts, ?), last_msg = ?, last_role = ?, " +
                        "last_status = ?, last_ts = MAX(last_ts, ?), unread = unread + ? WHERE wa_id = ?",
                    new Object[]{m.ts, m.text, m.role, m.status, m.ts, incUnread ? 1 : 0, m.chatId}
                );
            } else {
                db.execSQL(
                    "UPDATE chats SET last_msg = ?, last_role = ?, last_status = ?, last_ts = MAX(last_ts, ?) WHERE wa_id = ?",
                    new Object[]{m.text, m.role, m.status, m.ts, m.chatId}
                );
            }
        }
    }

    private static int statusRank(String st) {
        if (st == null) return 0;
        switch (st) {
            case "read": return 4;
            case "delivered": return 3;
            case "sent": return 2;
            case "pending": return 1;
            case "failed": return 1;
            default: return 0;
        }
    }

    public synchronized void updateMessageStatus(String waMsgId, String status, String error) {
        if (waMsgId == null || waMsgId.isEmpty()) return;
        SQLiteDatabase db = getWritableDatabase();
        String newSt = (status == null || status.isEmpty()) ? "delivered" : status.trim().toLowerCase();
        String curChatId = "";
        String curMsgSt = "";
        Cursor c = db.rawQuery("SELECT chat_id, status FROM messages WHERE wa_msg_id = ?", new String[]{waMsgId});
        if (c.moveToFirst()) {
            curChatId = c.getString(0);
            curMsgSt = c.getString(1);
        }
        c.close();

        if (!"failed".equals(newSt) && statusRank(newSt) < statusRank(curMsgSt)) {
            return;
        }

        ContentValues cv = new ContentValues();
        cv.put("status", newSt);
        cv.put("error", error != null ? error : "");
        db.update("messages", cv, "wa_msg_id = ?", new String[]{waMsgId});

        if (curChatId != null && !curChatId.isEmpty()) {
            String curChatSt = "";
            Cursor c2 = db.rawQuery("SELECT last_status FROM chats WHERE wa_id = ? AND last_role IN ('me','ai')", new String[]{curChatId});
            if (c2.moveToFirst()) curChatSt = c2.getString(0);
            c2.close();
            if ("failed".equals(newSt) || statusRank(newSt) >= statusRank(curChatSt)) {
                db.execSQL(
                    "UPDATE chats SET last_status = ? WHERE wa_id = ? AND last_role IN ('me','ai')",
                    new Object[]{newSt, curChatId}
                );
            }
        }
    }

    public synchronized void updateReaction(String waMsgId, String emoji) {
        if (waMsgId == null || waMsgId.isEmpty()) return;
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("reaction", emoji != null ? emoji : "");
        db.update("messages", cv, "wa_msg_id = ?", new String[]{waMsgId});
    }

    public synchronized void deleteMessage(String waMsgId) {
        if (waMsgId == null || waMsgId.isEmpty()) return;
        getWritableDatabase().delete("messages", "wa_msg_id = ?", new String[]{waMsgId});
    }

    public synchronized void setChatFlag(String waId, String column, int value) {
        ContentValues cv = new ContentValues();
        cv.put(column, value);
        getWritableDatabase().update("chats", cv, "wa_id = ?", new String[]{waId});
    }

    public synchronized void setChatText(String waId, String column, String value) {
        ContentValues cv = new ContentValues();
        cv.put(column, value != null ? value : "");
        getWritableDatabase().update("chats", cv, "wa_id = ?", new String[]{waId});
    }

    public synchronized void deleteChat(String waId) {
        SQLiteDatabase db = getWritableDatabase();
        db.delete("messages", "chat_id = ?", new String[]{waId});
        db.delete("chats", "wa_id = ?", new String[]{waId});
    }

    public synchronized Models.ChatItem getChat(String waId) {
        Cursor c = getReadableDatabase().rawQuery("SELECT * FROM chats WHERE wa_id = ?", new String[]{waId});
        Models.ChatItem item = null;
        if (c.moveToFirst()) item = readChat(c);
        c.close();
        return item;
    }

    public synchronized List<Models.ChatItem> getChats(String filter, String query) {
        List<Models.ChatItem> out = new ArrayList<>();
        String q = query != null ? query.trim().toLowerCase() : "";
        Cursor c = getReadableDatabase().rawQuery(
            "SELECT * FROM chats ORDER BY pinned DESC, last_ts DESC", null
        );
        while (c.moveToNext()) {
            Models.ChatItem ch = readChat(c);
            if ("archivados".equals(filter)) {
                if (!ch.archived) continue;
            } else {
                if (ch.archived) continue;
                if ("no_leidos".equals(filter) && ch.unread <= 0) continue;
                if ("fijados".equals(filter) && !ch.pinned) continue;
                if ("ia".equals(filter) && !"ai".equals(ch.mode)) continue;
                if (filter != null && filter.startsWith("lbl_") && !filter.substring(4).equalsIgnoreCase(ch.label)) continue;
            }
            if (!q.isEmpty()) {
                boolean match = ch.displayName().toLowerCase().contains(q)
                    || ch.waId.toLowerCase().contains(q)
                    || ch.lastMsg.toLowerCase().contains(q)
                    || ch.label.toLowerCase().contains(q);
                if (!match) continue;
            }
            out.add(ch);
        }
        c.close();
        return out;
    }

    public synchronized List<Models.MessageItem> getMessages(String chatId) {
        List<Models.MessageItem> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
            "SELECT * FROM messages WHERE chat_id = ? ORDER BY ts ASC, id ASC",
            new String[]{chatId}
        );
        while (c.moveToNext()) {
            Models.MessageItem m = new Models.MessageItem();
            m.waMsgId = c.getString(c.getColumnIndexOrThrow("wa_msg_id"));
            m.chatId = c.getString(c.getColumnIndexOrThrow("chat_id"));
            m.role = c.getString(c.getColumnIndexOrThrow("role"));
            m.type = c.getString(c.getColumnIndexOrThrow("type"));
            m.text = c.getString(c.getColumnIndexOrThrow("text"));
            m.replyTo = c.getString(c.getColumnIndexOrThrow("reply_to"));
            m.replyPreview = c.getString(c.getColumnIndexOrThrow("reply_preview"));
            m.reaction = c.getString(c.getColumnIndexOrThrow("reaction"));
            m.status = c.getString(c.getColumnIndexOrThrow("status"));
            m.error = c.getString(c.getColumnIndexOrThrow("error"));
            m.ts = c.getLong(c.getColumnIndexOrThrow("ts"));
            out.add(m);
        }
        c.close();
        return out;
    }


    public synchronized List<Models.ChatItem> getAllChatsRaw() {
        List<Models.ChatItem> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery("SELECT * FROM chats ORDER BY last_ts DESC", null);
        while (c.moveToNext()) out.add(readChat(c));
        c.close();
        return out;
    }

    public synchronized List<Models.MessageItem> getAllMessagesRaw() {
        List<Models.MessageItem> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery("SELECT * FROM messages ORDER BY ts ASC, id ASC", null);
        while (c.moveToNext()) {
            Models.MessageItem m = new Models.MessageItem();
            m.waMsgId = c.getString(c.getColumnIndexOrThrow("wa_msg_id"));
            m.chatId = c.getString(c.getColumnIndexOrThrow("chat_id"));
            m.role = c.getString(c.getColumnIndexOrThrow("role"));
            m.type = c.getString(c.getColumnIndexOrThrow("type"));
            m.text = c.getString(c.getColumnIndexOrThrow("text"));
            m.replyTo = c.getString(c.getColumnIndexOrThrow("reply_to"));
            m.replyPreview = c.getString(c.getColumnIndexOrThrow("reply_preview"));
            m.reaction = c.getString(c.getColumnIndexOrThrow("reaction"));
            m.status = c.getString(c.getColumnIndexOrThrow("status"));
            m.error = c.getString(c.getColumnIndexOrThrow("error"));
            m.ts = c.getLong(c.getColumnIndexOrThrow("ts"));
            out.add(m);
        }
        c.close();
        return out;
    }

    private Models.ChatItem readChat(Cursor c) {
        Models.ChatItem ch = new Models.ChatItem();
        ch.waId = c.getString(c.getColumnIndexOrThrow("wa_id"));
        ch.name = c.getString(c.getColumnIndexOrThrow("name"));
        ch.mode = c.getString(c.getColumnIndexOrThrow("mode"));
        ch.label = c.getString(c.getColumnIndexOrThrow("label"));
        ch.prompt = c.getString(c.getColumnIndexOrThrow("prompt"));
        ch.unread = c.getInt(c.getColumnIndexOrThrow("unread"));
        ch.pinned = c.getInt(c.getColumnIndexOrThrow("pinned")) == 1;
        ch.archived = c.getInt(c.getColumnIndexOrThrow("archived")) == 1;
        ch.muted = c.getInt(c.getColumnIndexOrThrow("muted")) == 1;
        ch.lastInboundTs = c.getLong(c.getColumnIndexOrThrow("last_inbound_ts"));
        ch.lastMsg = c.getString(c.getColumnIndexOrThrow("last_msg"));
        ch.lastRole = c.getString(c.getColumnIndexOrThrow("last_role"));
        ch.lastStatus = c.getString(c.getColumnIndexOrThrow("last_status"));
        ch.lastTs = c.getLong(c.getColumnIndexOrThrow("last_ts"));
        return ch;
    }
}
