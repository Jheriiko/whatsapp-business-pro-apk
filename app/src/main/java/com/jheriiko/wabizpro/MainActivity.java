package com.jheriiko.wabizpro;
import android.widget.ImageView;
import java.util.Set;
import java.util.HashSet;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.net.Uri;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.io.ByteArrayOutputStream;
import java.io.InputStreamReader;
import java.io.BufferedReader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    // Paleta oficial oscura estilo WhatsApp
    private static final int C_BG        = Color.parseColor("#0B141A");
    private static final int C_HEADER    = Color.parseColor("#1F2C34");
    private static final int C_PANEL     = Color.parseColor("#202C33");
    private static final int C_IN_BUB    = Color.parseColor("#202C33");
    private static final int C_ME_BUB    = Color.parseColor("#005C4B");
    private static final int C_AI_BUB    = Color.parseColor("#0E4F46");
    private static final int C_ACCENT    = Color.parseColor("#00A884");
    private static final int C_TEXT      = Color.parseColor("#E9EDEF");
    private static final int C_SUB       = Color.parseColor("#8696A0");
    private static final int C_TICK_READ = Color.parseColor("#53BDEB");
    private static final int C_WARN      = Color.parseColor("#E5A00D");
    private static final int C_ERR       = Color.parseColor("#F15C6D");
    private static final int C_DIV       = Color.parseColor("#222E35");
    private static final int C_CHIP_BG   = Color.parseColor("#182229");
    private static final int[] AVATAR_COLORS = {
        Color.parseColor("#00A884"), Color.parseColor("#0284C7"),
        Color.parseColor("#7C3AED"), Color.parseColor("#DB2777"),
        Color.parseColor("#EA580C"), Color.parseColor("#059669")
    };

    private static final int REQ_EXPORT_JSON = 7105;
    private static final int REQ_IMPORT_JSON = 7106;
    private static final int REQ_EXPORT_VCF  = 7107;
    private static final int REQ_EXPORT_CSV  = 7108;
    private static final String PREFS = "wabiz_pro_prefs";
    private static final String K_PHONE_ID = "meta_phone_id";
    private static final String K_WABA_ID  = "meta_waba_id";
    private static final String K_TOKEN    = "meta_token";
    private static final String K_SYNC_URL = "cloud_sync_url";
    private static final String K_SYNC_KEY = "cloud_sync_key";
    private static final String K_SYNC_TS  = "cloud_last_ts";
    private static final String K_PROMPT   = "global_ai_prompt";

    private DbHelper db;
    private SharedPreferences prefs;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());

    private FrameLayout root;
    private View listScreen;
    private View chatScreen;

    // List screen refs
    private TextView statusBanner;
    private EditText searchBox;
    private LinearLayout filterBar;
    private LinearLayout chatsContainer;
    private String currentFilter = "todos";
    private String searchQuery = "";

    // Chat screen refs
    private TextView chatAvatar;
    private TextView chatTitle;
    private TextView chatSubtitle;
    private TextView btnModeToggle;
    private TextView windowBanner;
    private ScrollView msgScroll;
    private LinearLayout msgContainer;
    private LinearLayout replyBar;
    private TextView replyBarText;
    private EditText inputBox;

    private String activeChatId = null;
    private Models.MessageItem pendingReply = null;
    private boolean inChat = false;

    private final Runnable syncPoller = new Runnable() {
        @Override
        public void run() {
            String syncUrl = prefs.getString(K_SYNC_URL, "").trim();
            if (!syncUrl.isEmpty()) {
                runCloudSync(false);
            }
            ui.postDelayed(this, 3000L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        db = new DbHelper(this);
        prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE);

        root = new FrameLayout(this);
        root.setBackgroundColor(C_BG);

        listScreen = buildListScreen();
        chatScreen = buildChatScreen();
        root.addView(listScreen, matchParent());
        root.addView(chatScreen, matchParent());
        setContentView(root);

        showList();
        ui.postDelayed(syncPoller, 2500L);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ui.removeCallbacks(syncPoller);
        io.shutdownNow();
    }

    @Override
    public void onBackPressed() {
        if (inChat) {
            showList();
        } else {
            super.onBackPressed();
        }
    }

    // ==================== PANTALLA LISTA DE CHATS ====================

    private View buildListScreen() {
        FrameLayout wrapper = new FrameLayout(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(C_BG);

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setBackgroundColor(C_HEADER);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(12), dp(10), dp(12));

        TextView title = new TextView(this);
        title.setText("WhatsApp Pro");
        title.setTextColor(C_TEXT);
        title.setTextSize(20);
        title.setTypeface(null, Typeface.BOLD);
        title.setOnClickListener(v -> openVaultPrompt());
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView btnSync = makeHeaderIcon("↻", v -> runCloudSync(true));
        TextView btnMyProfile = makeHeaderIcon("👤", v -> openMyProfileDialog());
        header.addView(btnMyProfile);
        TextView btnSettings = makeHeaderIcon("⚙", v -> openSettingsDialog());
        header.addView(btnSync);
        header.addView(btnSettings);
        col.addView(header);

        // Status banner (configuración / conexión)
        statusBanner = new TextView(this);
        statusBanner.setTextSize(12);
        statusBanner.setPadding(dp(14), dp(7), dp(14), dp(7));
        statusBanner.setTextColor(C_TEXT);
        statusBanner.setOnClickListener(v -> openSettingsDialog());
        col.addView(statusBanner);

        // Buscador
        LinearLayout searchWrap = new LinearLayout(this);
        searchWrap.setPadding(dp(12), dp(8), dp(12), dp(6));
        searchBox = new EditText(this);
        searchBox.setHint("Buscar chat, número o etiqueta...");
        searchBox.setHintTextColor(C_SUB);
        searchBox.setTextColor(C_TEXT);
        searchBox.setTextSize(14);
        searchBox.setSingleLine(true);
        searchBox.setPadding(dp(16), dp(10), dp(16), dp(10));
        searchBox.setBackground(roundRect(C_PANEL, dp(22)));
        searchBox.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s != null ? s.toString() : "";
                renderChats();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        searchWrap.addView(searchBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        col.addView(searchWrap);

        // Chips de filtro
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        filterBar = new LinearLayout(this);
        filterBar.setOrientation(LinearLayout.HORIZONTAL);
        filterBar.setPadding(dp(12), dp(2), dp(12), dp(8));
        hsv.addView(filterBar);
        col.addView(hsv);
        renderFilterChips();

        // Lista scrolleable
        ScrollView sv = new ScrollView(this);
        chatsContainer = new LinearLayout(this);
        chatsContainer.setOrientation(LinearLayout.VERTICAL);
        chatsContainer.setPadding(0, 0, 0, dp(88));
        sv.addView(chatsContainer);
        col.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        wrapper.addView(col, matchParent());

        // FAB Nuevo chat
        TextView fab = new TextView(this);
        fab.setText("+");
        fab.setTextColor(Color.WHITE);
        fab.setTextSize(28);
        fab.setGravity(Gravity.CENTER);
        fab.setBackground(circle(C_ACCENT));
        fab.setElevation(dp(6));
        fab.setOnClickListener(v -> openNewChatDialog());
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.BOTTOM | Gravity.END);
        flp.setMargins(0, 0, dp(18), dp(20));
        wrapper.addView(fab, flp);

        return wrapper;
    }

    private void renderFilterChips() {
        filterBar.removeAllViews();
        String[][] defs = {
            {"todos", "Todos"},
            {"no_leidos", "No leídos"},
            {"fijados", "Fijados"},
            {"ia", "IA Activa"},
            {"lbl_Nuevo", "Nuevo"},
            {"lbl_Cotizado", "Cotizado"},
            {"lbl_Agendado", "Agendado"},
            {"lbl_Cerrado", "Cerrado"},
            {"archivados", "Archivados"}
        };
        for (String[] d : defs) {
            final String key = d[0];
            boolean active = key.equals(currentFilter);
            TextView chip = new TextView(this);
            chip.setText(d[1]);
            chip.setTextSize(12);
            chip.setTypeface(null, active ? Typeface.BOLD : Typeface.NORMAL);
            chip.setTextColor(active ? C_BG : C_TEXT);
            chip.setPadding(dp(14), dp(6), dp(14), dp(6));
            chip.setBackground(roundRect(active ? C_ACCENT : C_PANEL, dp(16)));
            chip.setOnClickListener(v -> {
                currentFilter = key;
                renderFilterChips();
                renderChats();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, dp(8), 0);
            filterBar.addView(chip, lp);
        }
    }

    private void showList() {
        inChat = false;
        activeChatId = null;
        pendingReply = null;
        chatScreen.setVisibility(View.GONE);
        listScreen.setVisibility(View.VISIBLE);
        updateStatusBanner();
        renderChats();
    }

    private void updateStatusBanner() {
        boolean configured = getClient().isConfigured();
        String syncUrl = prefs.getString(K_SYNC_URL, "").trim();
        if (!configured) {
            statusBanner.setVisibility(View.VISIBLE);
            statusBanner.setBackgroundColor(Color.parseColor("#3B2F0B"));
            statusBanner.setText("Configura tu Phone Number ID y Access Token de Meta aquí ⚙");
        } else if (syncUrl.isEmpty()) {
            statusBanner.setVisibility(View.VISIBLE);
            statusBanner.setBackgroundColor(Color.parseColor("#132A24"));
            statusBanner.setText("Cloud API activa (solo envío directo). Añade URL de webhook en ⚙ para recibir en vivo.");
        } else {
            statusBanner.setVisibility(View.GONE);
        }
    }

    private void renderChats() {
        chatsContainer.removeAllViews();
        List<Models.ChatItem> chats = db.getChats(currentFilter, searchQuery);
        if (chats.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("Sin conversaciones aquí.\nPulsa + para escribir a un número por WhatsApp Business Cloud API.");
            empty.setTextColor(C_SUB);
            empty.setTextSize(14);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(28), dp(52), dp(28), dp(20));
            chatsContainer.addView(empty);
            return;
        }
        for (Models.ChatItem ch : chats) {
            if (isInVault(ch.waId)) continue;
            chatsContainer.addView(buildChatRow(ch));
            View div = new View(this);
            div.setBackgroundColor(C_DIV);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
            dlp.setMargins(dp(74), 0, dp(12), 0);
            chatsContainer.addView(div, dlp);
        }
    }

    private View buildChatRow(final Models.ChatItem ch) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        row.setOnClickListener(v -> openChat(ch.waId));
        row.setOnLongClickListener(v -> {
            openChatOptionsDialog(ch);
            return true;
        });

        TextView av = makeAvatar(ch.displayName(), ch.waId, 48);
        row.addView(av);

        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mlp.setMargins(dp(12), 0, dp(8), 0);

        // Fila superior: Nombre + Hora
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView nameTv = new TextView(this);
        String prefix = ch.pinned ? "📌 " : "";
        nameTv.setText(prefix + ch.displayName());
        nameTv.setTextColor(C_TEXT);
        nameTv.setTextSize(16);
        nameTv.setTypeface(null, Typeface.BOLD);
        nameTv.setSingleLine(true);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(nameTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView timeTv = new TextView(this);
        timeTv.setText(formatShortTime(ch.lastTs));
        timeTv.setTextColor(ch.unread > 0 ? C_ACCENT : C_SUB);
        timeTv.setTextSize(12);
        top.addView(timeTv);
        mid.addView(top);

        // Fila inferior: Ticks + Preview + Badge IA/Etiqueta + No leídos
        LinearLayout bot = new LinearLayout(this);
        bot.setOrientation(LinearLayout.HORIZONTAL);
        bot.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(3);

        TextView msgTv = new TextView(this);
        boolean isMine = "me".equals(ch.lastRole) || "ai".equals(ch.lastRole);
        String bodyPreview = ch.lastMsg != null ? ch.lastMsg : "";
        if (isMine) {
            String sym = tickSymbol(ch.lastStatus);
            String full = sym + " " + bodyPreview;
            android.text.SpannableString sp = new android.text.SpannableString(full);
            int tickColor = C_SUB;
            if ("read".equals(ch.lastStatus)) tickColor = C_TICK_READ;
            else if ("failed".equals(ch.lastStatus)) tickColor = android.graphics.Color.parseColor("#FF5C5C");
            sp.setSpan(new android.text.style.ForegroundColorSpan(tickColor), 0, sym.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            msgTv.setTextColor(C_SUB);
            msgTv.setText(sp);
        } else {
            msgTv.setTextColor(C_SUB);
            msgTv.setText(bodyPreview);
        }
        msgTv.setTextSize(13);
        msgTv.setSingleLine(true);
        msgTv.setEllipsize(TextUtils.TruncateAt.END);
        bot.addView(msgTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (!ch.label.isEmpty()) {
            TextView lbl = makeMiniTag(ch.label, Color.parseColor("#1D3549"));
            bot.addView(lbl);
        }
        if ("ai".equals(ch.mode)) {
            bot.addView(makeMiniTag("IA", C_ME_BUB));
        }
        if (ch.muted) {
            TextView mTv = new TextView(this);
            mTv.setText("🔇");
            mTv.setTextSize(11);
            mTv.setPadding(dp(4), 0, 0, 0);
            bot.addView(mTv);
        }
        if (ch.unread > 0) {
            TextView badge = new TextView(this);
            badge.setText(String.valueOf(ch.unread));
            badge.setTextColor(C_BG);
            badge.setTextSize(11);
            badge.setTypeface(null, Typeface.BOLD);
            badge.setGravity(Gravity.CENTER);
            badge.setBackground(roundRect(C_ACCENT, dp(12)));
            badge.setPadding(dp(6), dp(2), dp(6), dp(2));
            LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ulp.leftMargin = dp(6);
            bot.addView(badge, ulp);
        }

        mid.addView(bot, blp);
        row.addView(mid, mlp);
        return row;
    }

    // ==================== PANTALLA CONVERSACIÓN ====================

    private View buildChatScreen() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(C_BG);

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setBackgroundColor(C_HEADER);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(6), dp(8), dp(8), dp(8));

        TextView back = makeHeaderIcon("←", v -> showList());
        header.addView(back);

        chatAvatar = makeAvatar("?", "0", 38);
        chatAvatar.setOnClickListener(v -> {
            if (activeChatId != null) openContactProfileDialog(activeChatId);
        });
        chatAvatar.setOnLongClickListener(v -> {
            if (activeChatId != null) {
                File f = getAvatarFile(activeChatId);
                if (f.exists()) f.delete();
                refreshChatHeader();
                renderChats();
                toast("Foto de perfil restaurada");
            }
            return true;
        });
        header.addView(chatAvatar);

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ilp.setMargins(dp(10), 0, dp(6), 0);

        chatTitle = new TextView(this);
        chatTitle.setTextColor(C_TEXT);
        chatTitle.setTextSize(16);
        chatTitle.setTypeface(null, Typeface.BOLD);
        chatTitle.setSingleLine(true);
        chatTitle.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(chatTitle);

        chatSubtitle = new TextView(this);
        chatSubtitle.setTextColor(C_SUB);
        chatSubtitle.setTextSize(11);
        info.addView(chatSubtitle);
        info.setOnClickListener(v -> {
            if (activeChatId != null) openContactProfileDialog(activeChatId);
        });
        header.addView(info, ilp);

        btnModeToggle = new TextView(this);
        btnModeToggle.setTextSize(11);
        btnModeToggle.setTypeface(null, Typeface.BOLD);
        btnModeToggle.setTextColor(C_TEXT);
        btnModeToggle.setPadding(dp(10), dp(6), dp(10), dp(6));
        btnModeToggle.setBackground(roundRect(C_PANEL, dp(14)));
        btnModeToggle.setOnClickListener(v -> toggleActiveChatMode());
        header.addView(btnModeToggle);

        TextView btnTemplates = makeHeaderIcon("📋", v -> openTemplatePicker());
        header.addView(btnTemplates);
        col.addView(header);

        // Banner ventana 24h
        windowBanner = new TextView(this);
        windowBanner.setTextSize(12);
        windowBanner.setGravity(Gravity.CENTER);
        windowBanner.setPadding(dp(10), dp(6), dp(10), dp(6));
        windowBanner.setOnClickListener(v -> openTemplatePicker());
        col.addView(windowBanner);

        // Mensajes
        msgScroll = new ScrollView(this);
        msgContainer = new LinearLayout(this);
        msgContainer.setOrientation(LinearLayout.VERTICAL);
        msgContainer.setPadding(dp(10), dp(8), dp(10), dp(10));
        msgScroll.setFillViewport(true);
        msgScroll.addView(msgContainer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        col.addView(msgScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Barra de cita (reply preview)
        replyBar = new LinearLayout(this);
        replyBar.setOrientation(LinearLayout.HORIZONTAL);
        replyBar.setBackgroundColor(C_HEADER);
        replyBar.setGravity(Gravity.CENTER_VERTICAL);
        replyBar.setPadding(dp(12), dp(6), dp(8), dp(6));
        replyBar.setVisibility(View.GONE);

        View barAccent = new View(this);
        barAccent.setBackgroundColor(C_ACCENT);
        replyBar.addView(barAccent, new LinearLayout.LayoutParams(dp(4), dp(30)));

        replyBarText = new TextView(this);
        replyBarText.setTextColor(C_TEXT);
        replyBarText.setTextSize(12);
        replyBarText.setMaxLines(2);
        replyBarText.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        rlp.setMargins(dp(10), 0, dp(6), 0);
        replyBar.addView(replyBarText, rlp);

        TextView closeReply = makeHeaderIcon("×", v -> clearReply());
        replyBar.addView(closeReply);
        col.addView(replyBar);

        // Composer inferior estilo WhatsApp
        LinearLayout composer = new LinearLayout(this);
        composer.setOrientation(LinearLayout.HORIZONTAL);
        composer.setGravity(Gravity.BOTTOM);
        composer.setPadding(dp(8), dp(6), dp(8), dp(8));
        composer.setBackgroundColor(C_BG);

        inputBox = new EditText(this);
        inputBox.setHint("Mensaje");
        inputBox.setHintTextColor(C_SUB);
        inputBox.setTextColor(C_TEXT);
        inputBox.setTextSize(15);
        inputBox.setMaxLines(5);
        inputBox.setPadding(dp(16), dp(10), dp(16), dp(10));
        inputBox.setBackground(roundRect(C_PANEL, dp(24)));
        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        boxLp.rightMargin = dp(8);
        composer.addView(inputBox, boxLp);

        TextView sendBtn = new TextView(this);
        sendBtn.setText("➤");
        sendBtn.setTextColor(Color.WHITE);
        sendBtn.setTextSize(18);
        sendBtn.setGravity(Gravity.CENTER);
        sendBtn.setBackground(circle(C_ACCENT));
        sendBtn.setOnClickListener(v -> sendCurrentMessage());
        sendBtn.setOnLongClickListener(v -> {
            openScheduleDialog();
            return true;
        });
        composer.addView(sendBtn, new LinearLayout.LayoutParams(dp(46), dp(46)));

        col.addView(composer);
        return col;
    }

    private void openChat(String waId) {
        activeChatId = waId;
        inChat = true;
        clearReply();
        db.setChatFlag(waId, "unread", 0);

        listScreen.setVisibility(View.GONE);
        chatScreen.setVisibility(View.VISIBLE);
        applyChatWallpaper();
        refreshChatHeader();
        renderMessages(true);
    }

    private void refreshChatHeader() {
        if (activeChatId == null) return;
        Models.ChatItem ch = db.getChat(activeChatId);
        if (ch == null) return;
        styleAvatar(chatAvatar, ch.displayName(), ch.waId);
        chatTitle.setText(ch.displayName());

        boolean isAi = "ai".equals(ch.mode);
        btnModeToggle.setText(isAi ? "IA ON" : "Manual");
        btnModeToggle.setBackground(roundRect(isAi ? C_ME_BUB : C_PANEL, dp(14)));

        if (ch.isWindowOpen()) {
            long hrs = Math.max(1L, ch.windowSecondsLeft() / 3600L);
            chatSubtitle.setText("+" + ch.waId + " • Ventana 24h: " + hrs + "h");
            windowBanner.setVisibility(View.GONE);
        } else {
            chatSubtitle.setText("+" + ch.waId + " • Sin ventana 24h");
            windowBanner.setVisibility(View.VISIBLE);
            windowBanner.setBackgroundColor(Color.parseColor("#3B2F0B"));
            windowBanner.setTextColor(C_TEXT);
            windowBanner.setText("Fuera de ventana 24h: pulsa aquí para enviar plantilla aprobada 📋");
        }
    }

    private void renderMessages(boolean scrollToBottom) {
        if (activeChatId == null) return;
        msgContainer.removeAllViews();
        List<Models.MessageItem> msgs = db.getMessages(activeChatId);
        if (msgs.isEmpty()) {
            TextView hint = new TextView(this);
            hint.setText("Conversación nueva. Escribe un mensaje o pulsa 📋 para usar una plantilla aprobada de Meta.");
            hint.setTextColor(C_SUB);
            hint.setTextSize(13);
            hint.setGravity(Gravity.CENTER);
            hint.setPadding(dp(24), dp(36), dp(24), dp(20));
            msgContainer.addView(hint);
            return;
        }
        String lastDate = "";
        for (Models.MessageItem m : msgs) {
            String dLabel = formatDateChip(m.ts);
            if (!dLabel.equals(lastDate)) {
                addDateChip(dLabel);
                lastDate = dLabel;
            }
            addMessageBubble(m);
        }
        if (scrollToBottom) {
            msgScroll.post(() -> msgScroll.fullScroll(View.FOCUS_DOWN));
        }
    }

    private void addDateChip(String text) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setGravity(Gravity.CENTER);
        wrap.setPadding(0, dp(8), 0, dp(6));
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(C_SUB);
        tv.setTextSize(11);
        tv.setPadding(dp(12), dp(4), dp(12), dp(4));
        tv.setBackground(roundRect(C_CHIP_BG, dp(10)));
        wrap.addView(tv);
        msgContainer.addView(wrap);
    }

    private void addMessageBubble(final Models.MessageItem m) {
        String roleLow = m.role != null ? m.role.trim().toLowerCase() : "in";
        boolean isAi = "ai".equals(roleLow) || "assistant".equals(roleLow) || "bot".equals(roleLow) || "out".equals(roleLow);
        boolean outgoing = "me".equals(roleLow) || isAi;
        int bgColor = isAi ? C_AI_BUB : (outgoing ? C_ME_BUB : C_IN_BUB);

        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setGravity(outgoing ? Gravity.END : Gravity.START);
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        olp.topMargin = dp(3);
        olp.bottomMargin = dp(2);

        LinearLayout bubble = new LinearLayout(this);
        bubble.setOrientation(LinearLayout.VERTICAL);
        bubble.setBackground(roundRect(bgColor, dp(12)));
        bubble.setPadding(dp(10), dp(7), dp(10), dp(6));
        bubble.setOnLongClickListener(v -> {
            openMessageActionsDialog(m);
            return true;
        });

        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.gravity = outgoing ? Gravity.END : Gravity.START;
        blp.setMargins(outgoing ? dp(56) : dp(2), 0, outgoing ? dp(2) : dp(56), 0);



        if (m.replyPreview != null && !m.replyPreview.isEmpty()) {
            TextView quote = new TextView(this);
            quote.setText(m.replyPreview);
            quote.setTextColor(C_SUB);
            quote.setTextSize(12);
            quote.setMaxLines(2);
            quote.setEllipsize(TextUtils.TruncateAt.END);
            quote.setBackground(roundRect(Color.parseColor("#26000000"), dp(6)));
            quote.setPadding(dp(8), dp(4), dp(8), dp(4));
            LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            qlp.bottomMargin = dp(4);
            bubble.addView(quote, qlp);
        }

        TextView body = new TextView(this);
        body.setText(m.text);
        body.setTextColor(C_TEXT);
        body.setTextSize(15);
        int maxBubbleW = (int) (getResources().getDisplayMetrics().widthPixels * 0.76f);
        body.setMaxWidth(maxBubbleW);
        bubble.setMinimumWidth(dp(72));
        bubble.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Meta: hora + ticks
        LinearLayout meta = new LinearLayout(this);
        meta.setOrientation(LinearLayout.HORIZONTAL);
        meta.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ml.gravity = Gravity.END;
        ml.topMargin = dp(2);

        TextView timeTv = new TextView(this);
        timeTv.setText(formatClock(m.ts));
        timeTv.setTextColor(Color.parseColor("#B0BEC5"));
        timeTv.setTextSize(10);
        meta.addView(timeTv);

        if (outgoing) {
            TextView tickTv = new TextView(this);
            tickTv.setText(" " + tickSymbol(m.status));
            tickTv.setTextSize(11);
            if ("read".equals(m.status)) tickTv.setTextColor(C_TICK_READ);
            else if ("failed".equals(m.status)) tickTv.setTextColor(C_ERR);
            else tickTv.setTextColor(Color.parseColor("#B0BEC5"));
            meta.addView(tickTv);
        }
        bubble.addView(meta, ml);
        outer.addView(bubble, blp);

        if (m.reaction != null && !m.reaction.isEmpty()) {
            TextView rx = new TextView(this);
            rx.setText(m.reaction);
            rx.setTextSize(12);
            rx.setBackground(roundRect(C_PANEL, dp(10)));
            rx.setPadding(dp(6), dp(2), dp(6), dp(2));
            LinearLayout.LayoutParams rxlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rxlp.topMargin = dp(-4);
            rxlp.setMargins(outgoing ? 0 : dp(10), dp(-4), outgoing ? dp(10) : 0, 0);
            outer.addView(rx, rxlp);
        }

        if ("failed".equals(m.status) && m.error != null && !m.error.isEmpty()) {
            TextView errTv = new TextView(this);
            errTv.setText(m.error);
            errTv.setTextColor(C_ERR);
            errTv.setTextSize(10);
            errTv.setPadding(dp(6), dp(1), dp(6), 0);
            outer.addView(errTv);
        }

        msgContainer.addView(outer, olp);
    }

    // ==================== ACCIONES Y API META ====================

    private MetaCloudClient getClient() {
        return new MetaCloudClient(
            prefs.getString(K_PHONE_ID, ""),
            prefs.getString(K_WABA_ID, ""),
            prefs.getString(K_TOKEN, "")
        );
    }

    private void sendCurrentMessage() {
        if (activeChatId == null) return;
        String text = inputBox.getText().toString().trim();
        if (text.isEmpty()) return;

        final String chatId = activeChatId;
        final String replyId = pendingReply != null ? pendingReply.waMsgId : "";
        final String replyPrev = pendingReply != null ? pendingReply.text : "";

        inputBox.setText("");
        clearReply();

        final Models.MessageItem localMsg = new Models.MessageItem();
        localMsg.waMsgId = "local_" + System.currentTimeMillis();
        localMsg.chatId = chatId;
        localMsg.role = "me";
        localMsg.type = "text";
        localMsg.text = text;
        localMsg.replyTo = replyId;
        localMsg.replyPreview = replyPrev;
        localMsg.status = "pending";
        localMsg.ts = System.currentTimeMillis() / 1000L;

        db.saveMessage(localMsg, "", false);
        renderMessages(true);

        io.execute(() -> {
            Models.ApiResult res = getClient().sendText(chatId, text, replyId);
            if (res.ok) {
                db.deleteMessage(localMsg.waMsgId);
                localMsg.waMsgId = res.messageId.isEmpty() ? localMsg.waMsgId : res.messageId;
                localMsg.status = "sent";
                localMsg.error = "";
                db.saveMessage(localMsg, "", false);
            } else {
                db.updateMessageStatus(localMsg.waMsgId, "failed", res.error);
            }
            ui.post(() -> {
                if (chatId.equals(activeChatId)) renderMessages(true);
                else renderChats();
                if (!res.ok) toast("No enviado: " + res.error);
            });
        });
    }

    private void toggleActiveChatMode() {
        if (activeChatId == null) return;
        Models.ChatItem ch = db.getChat(activeChatId);
        if (ch == null) return;
        String next = "ai".equals(ch.mode) ? "manual" : "ai";
        db.setChatText(activeChatId, "mode", next);
        refreshChatHeader();
        toast("ai".equals(next) ? "Modo IA activado en este chat" : "Modo manual activado");
    }

    private void clearReply() {
        pendingReply = null;
        replyBar.setVisibility(View.GONE);
        replyBarText.setText("");
    }

    private void runCloudSync(boolean notify) {
        processScheduledMessages();
        String syncUrl = prefs.getString(K_SYNC_URL, "").trim();
        String syncKey = prefs.getString(K_SYNC_KEY, "").trim();
        if (syncUrl.isEmpty()) {
            if (notify) toast("Añade tu URL de webhook en Ajustes ⚙ para sincronizar entrantes");
            return;
        }
        long since = prefs.getLong(K_SYNC_TS, 0L);
        io.execute(() -> {
            try {
                long querySince = Math.max(0L, since - 600L);
                JSONObject res = getClient().syncFromCloudWebhook(syncUrl, syncKey, querySince);
                if (res == null) return;
                int newCount = 0;
                long maxTs = since;
                JSONArray msgs = res.optJSONArray("messages");
                if (msgs != null) {
                    for (int i = 0; i < msgs.length(); i++) {
                        JSONObject o = msgs.getJSONObject(i);
                        Models.MessageItem m = new Models.MessageItem();
                        m.waMsgId = o.optString("id", "");
                        m.chatId = MetaCloudClient.sanitizePhone(o.optString("chat", o.optString("from", "")));
                        String rawRole = o.optString("role", "in").trim().toLowerCase();
                        if ("out".equals(rawRole) || "assistant".equals(rawRole) || "bot".equals(rawRole)) m.role = "ai";
                        else if ("user".equals(rawRole)) m.role = "in";
                        else m.role = rawRole;
                        m.type = o.optString("type", "text");
                        m.text = o.optString("text", "");
                        m.replyTo = o.optString("reply_to", "");
                        m.status = o.optString("status", "delivered");
                        m.ts = o.optLong("ts", System.currentTimeMillis() / 1000L);
                        String cname = o.optString("name", "");
                        if (m.ts > maxTs) maxTs = m.ts;
                        String safeName = ("in".equals(m.role) && !cname.trim().equalsIgnoreCase("Vectra Bot")) ? cname : "";
                        db.saveMessage(m, safeName, !m.chatId.equals(activeChatId));
                        newCount++;
                    }
                }
                JSONArray statuses = res.optJSONArray("statuses");
                if (statuses != null) {
                    for (int i = 0; i < statuses.length(); i++) {
                        JSONObject st = statuses.getJSONObject(i);
                        db.updateMessageStatus(
                            st.optString("id", ""),
                            st.optString("status", "delivered"),
                            st.optString("error", "")
                        );
                    }
                }
                prefs.edit().putLong(K_SYNC_TS, maxTs).apply();
                final int count = newCount;
                final boolean hasChanges = newCount > 0 || (statuses != null && statuses.length() > 0);
                ui.post(() -> {
                    if (notify || hasChanges) {
                        if (inChat) {
                            refreshChatHeader();
                            renderMessages(count > 0);
                        } else {
                            renderChats();
                        }
                    }
                    if (notify) toast("Sincronizado: " + count + " mensajes");
                });
            } catch (Exception e) {
                if (notify) ui.post(() -> toast("Error sync: " + e.getMessage()));
            }
        });
    }

    // ==================== DIÁLOGOS ====================


    private void openVcfPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
            "text/vcard", "text/x-vcard", "application/vcard", "text/plain"
        });
        try {
            startActivityForResult(intent, REQ_PICK_VCF);
        } catch (Exception e) {
            Intent fallback = new Intent(Intent.ACTION_GET_CONTENT);
            fallback.addCategory(Intent.CATEGORY_OPENABLE);
            fallback.setType("*/*");
            startActivityForResult(Intent.createChooser(fallback, "Selecciona un archivo .vcf"), REQ_PICK_VCF);
        }
    }

    private void importVcfContacts(final Uri uri) {
        toast("Importando contactos...");
        io.execute(() -> {
            int imported = 0;
            int skipped = 0;
            Set<String> seen = new HashSet<>();
            try (InputStream is = getContentResolver().openInputStream(uri)) {
                if (is == null) throw new Exception("No se pudo abrir el archivo");
                BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
                java.util.ArrayList<String> lines = new java.util.ArrayList<>();
                String line;
                while ((line = br.readLine()) != null) {
                    if ((line.startsWith(" ") || line.startsWith("\t")) && !lines.isEmpty()) {
                        int last = lines.size() - 1;
                        String prev = lines.get(last);
                        if (prev.endsWith("=") && prev.toUpperCase(Locale.ROOT).contains("QUOTED-PRINTABLE")) {
                            lines.set(last, prev.substring(0, prev.length() - 1) + line.trim());
                        } else {
                            lines.set(last, prev + line.substring(1));
                        }
                    } else {
                        lines.add(line);
                    }
                }
                boolean inCard = false;
                String fn = "";
                String nName = "";
                java.util.ArrayList<String> phones = new java.util.ArrayList<>();
                for (String raw : lines) {
                    String up = raw.trim().toUpperCase(Locale.ROOT);
                    if (up.equals("BEGIN:VCARD")) {
                        inCard = true; fn = ""; nName = ""; phones.clear();
                        continue;
                    }
                    if (up.equals("END:VCARD") && inCard) {
                        String displayName = !fn.isEmpty() ? fn : nName;
                        if (phones.isEmpty()) { skipped++; }
                        for (String ph : phones) {
                            String clean = MetaCloudClient.sanitizePhone(ph);
                            if (clean.length() == 10 && clean.startsWith("3")) clean = "57" + clean;
                            if (clean.length() < 8) { skipped++; continue; }
                            if (!seen.add(clean)) { continue; }
                            db.ensureChat(clean, displayName);
                            imported++;
                        }
                        inCard = false;
                        continue;
                    }
                    if (!inCard) continue;
                    int colon = raw.indexOf(':');
                    if (colon <= 0) continue;
                    String keyPart = raw.substring(0, colon);
                    String valPart = raw.substring(colon + 1).trim();
                    String keyUpper = keyPart.toUpperCase(Locale.ROOT);
                    boolean isQp = keyUpper.contains("QUOTED-PRINTABLE");
                    if (isQp) valPart = decodeQuotedPrintableUtf8(valPart);
                    String propName = keyUpper.split(";")[0];
                    if (propName.equals("FN") && !valPart.isEmpty()) {
                        fn = valPart;
                    } else if (propName.equals("N") && nName.isEmpty() && !valPart.isEmpty()) {
                        String[] parts = valPart.split(";");
                        StringBuilder sb = new StringBuilder();
                        for (int i = parts.length - 1; i >= 0; i--) {
                            String part = parts[i].trim();
                            if (!part.isEmpty()) {
                                if (sb.length() > 0) sb.append(" ");
                                sb.append(part);
                            }
                        }
                        nName = sb.toString();
                    } else if (propName.equals("TEL") && !valPart.isEmpty()) {
                        phones.add(valPart);
                    }
                }
                final int fi = imported, fs = skipped;
                ui.post(() -> {
                    renderChats();
                    toast("Importados: " + fi + " contactos" + (fs > 0 ? " (" + fs + " omitidos)" : ""));
                });
            } catch (Exception e) {
                ui.post(() -> toast("Error al importar VCF: " + e.getMessage()));
            }
        });
    }

    private static String decodeQuotedPrintableUtf8(String s) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c == '=' && i + 2 < s.length()) {
                    String hex = s.substring(i + 1, i + 3);
                    try {
                        out.write(Integer.parseInt(hex, 16));
                        i += 2;
                        continue;
                    } catch (NumberFormatException ignored) {}
                }
                out.write((byte) c);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return s;
        }
    }

    private void openNewChatDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(12), dp(18), dp(6));

        EditText phone = makeDialogInput("Número (573001234567) o BSUID (CO.xxxx...)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        EditText name = makeDialogInput("Nombre del contacto (opcional)", InputType.TYPE_CLASS_TEXT);
        box.addView(phone);
        box.addView(name);

        new AlertDialog.Builder(this)
            .setTitle("Nuevo chat de WhatsApp")
            .setView(box)
            .setPositiveButton("Abrir", (d, w) -> {
                String raw = phone.getText().toString().trim();
                boolean isBsuid = raw.matches("^[A-Za-z]{2}\\.[A-Za-z0-9]+$");
                String clean = isBsuid
                    ? (raw.substring(0, 2).toUpperCase(java.util.Locale.ROOT) + raw.substring(2))
                    : MetaCloudClient.sanitizePhone(raw);
                if (!isBsuid && clean.length() < 8) {
                    toast("Escribe un número válido o BSUID (ej: CO.12345...)");
                    return;
                }
                db.ensureChat(clean, name.getText().toString().trim());
                openChat(clean);
            })
            .setNeutralButton("Importar .vcf", (d, w) -> openVcfPicker())
            .setNegativeButton("Cancelar", null)
            .show();
    }

    private void openChatOptionsDialog(final Models.ChatItem ch) {
        String[] opts = {
            ch.pinned ? "Desfijar chat" : "Fijar chat",
            ch.unread > 0 ? "Marcar como leído" : "Marcar como no leído",
            "Etiqueta CRM (" + (ch.label.isEmpty() ? "Ninguna" : ch.label) + ")",
            ch.muted ? "Activar notificaciones" : "Silenciar",
            ch.archived ? "Desarchivar" : "Archivar",
            "Prompt IA de este chat",
            "Eliminar chat local"
        };
        new AlertDialog.Builder(this)
            .setTitle(ch.displayName())
            .setItems(opts, (d, which) -> {
                switch (which) {
                    case 0: db.setChatFlag(ch.waId, "pinned", ch.pinned ? 0 : 1); break;
                    case 1: db.setChatFlag(ch.waId, "unread", ch.unread > 0 ? 0 : 1); break;
                    case 2: openLabelPicker(ch); return;
                    case 3: db.setChatFlag(ch.waId, "muted", ch.muted ? 0 : 1); break;
                    case 4: db.setChatFlag(ch.waId, "archived", ch.archived ? 0 : 1); break;
                    case 5: openChatPromptDialog(ch.waId); return;
                    case 6: db.deleteChat(ch.waId); break;
                }
                renderChats();
            })
            .show();
    }

    private void openLabelPicker(final Models.ChatItem ch) {
        final String[] labels = {"Nuevo", "Cotizado", "Agendado", "Cerrado", "Quitar etiqueta"};
        new AlertDialog.Builder(this)
            .setTitle("Etiqueta CRM")
            .setItems(labels, (d, w) -> {
                db.setChatText(ch.waId, "label", w == 4 ? "" : labels[w]);
                renderChats();
            })
            .show();
    }

    private void openMessageActionsDialog(final Models.MessageItem m) {
        final String[] opts = {"Responder (cita)", "Reaccionar", "Copiar texto", "Eliminar local"};
        new AlertDialog.Builder(this)
            .setItems(opts, (d, w) -> {
                if (w == 0) {
                    pendingReply = m;
                    replyBarText.setText(m.text);
                    replyBar.setVisibility(View.VISIBLE);
                } else if (w == 1) {
                    openReactionPicker(m);
                } else if (w == 2) {
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("msg", m.text));
                    toast("Copiado");
                } else if (w == 3) {
                    db.deleteMessage(m.waMsgId);
                    renderMessages(false);
                }
            })
            .show();
    }

    private void openReactionPicker(final Models.MessageItem m) {
        final String[] emojis = {"👍", "❤️", "😂", "😮", "🙏", "✅", "Quitar"};
        new AlertDialog.Builder(this)
            .setTitle("Reaccionar")
            .setItems(emojis, (d, w) -> {
                final String emoji = (w == 6) ? "" : emojis[w];
                db.updateReaction(m.waMsgId, emoji);
                renderMessages(false);
                io.execute(() -> getClient().sendReaction(m.chatId, m.waMsgId, emoji));
            })
            .show();
    }

    private void openTemplatePicker() {
        if (activeChatId == null) return;
        if (!getClient().isConfigured() || prefs.getString(K_WABA_ID, "").trim().isEmpty()) {
            toast("Configura WABA ID y Access Token en Ajustes ⚙ para listar plantillas");
            return;
        }
        toast("Consultando plantillas aprobadas...");
        io.execute(() -> {
            try {
                final List<Models.TemplateItem> list = getClient().fetchApprovedTemplates();
                ui.post(() -> {
                    if (list.isEmpty()) {
                        toast("No se encontraron plantillas aprobadas");
                        return;
                    }
                    String[] names = new String[list.size()];
                    for (int i = 0; i < list.size(); i++) {
                        Models.TemplateItem t = list.get(i);
                        names[i] = t.name + " (" + t.language + ")";
                    }
                    new AlertDialog.Builder(this)
                        .setTitle("Plantillas aprobadas de Meta")
                        .setItems(names, (d, w) -> sendTemplate(list.get(w)))
                        .show();
                });
            } catch (Exception e) {
                ui.post(() -> toast("Error plantillas: " + e.getMessage()));
            }
        });
    }

    private void sendTemplate(final Models.TemplateItem tpl) {
        if (activeChatId == null) return;
        final String chatId = activeChatId;
        io.execute(() -> {
            Models.ApiResult res = getClient().sendTemplate(chatId, tpl.name, tpl.language);
            Models.MessageItem m = new Models.MessageItem();
            m.waMsgId = res.ok && !res.messageId.isEmpty() ? res.messageId : "local_" + System.currentTimeMillis();
            m.chatId = chatId;
            m.role = "me";
            m.type = "template";
            m.text = "[Plantilla: " + tpl.name + "]" + (tpl.bodyPreview.isEmpty() ? "" : "\n" + tpl.bodyPreview);
            m.status = res.ok ? "sent" : "failed";
            m.error = res.error;
            m.ts = System.currentTimeMillis() / 1000L;
            db.saveMessage(m, "", false);
            ui.post(() -> {
                renderMessages(true);
                if (!res.ok) toast("Error plantilla: " + res.error);
            });
        });
    }

    private void openChatPromptDialog(final String chatId) {
        Models.ChatItem ch = db.getChat(chatId);
        if (ch == null) return;
        EditText et = makeDialogInput("Instrucciones IA para este chat...", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        et.setMinLines(4);
        et.setText(ch.prompt.isEmpty() ? prefs.getString(K_PROMPT, "") : ch.prompt);
        new AlertDialog.Builder(this)
            .setTitle("Prompt IA: " + ch.displayName())
            .setView(wrapDialog(et))
            .setPositiveButton("Guardar", (d, w) -> {
                db.setChatText(chatId, "prompt", et.getText().toString().trim());
                toast("Prompt guardado");
            })
            .setNegativeButton("Cancelar", null)
            .show();
    }

    private static final int REQ_PICK_AVATAR = 7101;
    private static final int REQ_PICK_VCF = 7104;
    private static final int REQ_PICK_WALLPAPER = 7102;
    private static final int REQ_PICK_MY_AVATAR = 7103;

    private TextView makeFieldLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.parseColor("#25D366"));
        tv.setTextSize(12);
        tv.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        lp.bottomMargin = dp(2);
        tv.setLayoutParams(lp);
        return tv;
    }

    private void pickImage(int reqCode) {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("image/*");
            i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/jpeg","image/png","image/webp","image/gif","image/heic","image/heif"});
            startActivityForResult(i, reqCode);
        } catch (Exception e) {
            toast("No se pudo abrir la galería: " + e.getMessage());
        }
    }

    private File getAvatarFile(String waId) {
        File dir = new File(getFilesDir(), "avatars");
        if (!dir.exists()) dir.mkdirs();
        String safe = (waId != null ? waId : "0").replaceAll("[^a-zA-Z0-9_]", "_");
        return new File(dir, safe + ".png");
    }

    private File getWallpaperFile() {
        return new File(getFilesDir(), "chat_wallpaper.jpg");
    }

    private void applyChatWallpaper() {
        if (msgScroll == null) return;
        File wf = getWallpaperFile();
        if (wf.exists()) {
            Bitmap bm = BitmapFactory.decodeFile(wf.getAbsolutePath());
            if (bm != null) {
                BitmapDrawable bd = new BitmapDrawable(getResources(), bm);
                bd.setAlpha(95);
                msgScroll.setBackgroundColor(C_BG);
                msgScroll.setBackground(bd);
                return;
            }
        }
        msgScroll.setBackgroundColor(C_BG);
    }

    private Bitmap makeCircularBitmap(Bitmap src, int size) {
        int w = src.getWidth(), h = src.getHeight();
        int dim = Math.min(w, h);
        Bitmap sq = Bitmap.createBitmap(src, (w - dim) / 2, (h - dim) / 2, dim, dim);
        Bitmap scaled = Bitmap.createScaledBitmap(sq, size, size, true);
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint);
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
        canvas.drawBitmap(scaled, new Rect(0, 0, size, size), new Rect(0, 0, size, size), paint);
        return out;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (requestCode == REQ_PICK_VCF) {
            importVcfContacts(uri);
            return;
        }
        if (requestCode == REQ_EXPORT_JSON) { exportJsonBackup(uri); return; }
        if (requestCode == REQ_IMPORT_JSON) { importJsonBackup(uri); return; }
        if (requestCode == REQ_EXPORT_VCF)  { exportVcfContacts(uri); return; }
        if (requestCode == REQ_EXPORT_CSV)  { exportCsvReport(uri); return; }
        try (InputStream is = getContentResolver().openInputStream(uri)) {
            if (is == null) return;
            Bitmap bm = BitmapFactory.decodeStream(is);
            if (bm == null) return;
            if (requestCode == REQ_PICK_AVATAR && activeChatId != null) {
                saveRawUriBytes(uri, getAvatarFullFile(activeChatId));
                Bitmap circ = makeCircularBitmap(bm, 256);
                try (FileOutputStream fos = new FileOutputStream(getAvatarFile(activeChatId))) {
                    circ.compress(Bitmap.CompressFormat.PNG, 92, fos);
                }
                refreshChatHeader();
                renderChats();
                toast("Foto de perfil actualizada");
            } else if (requestCode == REQ_PICK_MY_AVATAR) {
                saveRawUriBytes(uri, getMyAvatarFullFile());
                Bitmap circ = makeCircularBitmap(bm, 320);
                try (FileOutputStream fos = new FileOutputStream(getMyAvatarFile())) {
                    circ.compress(Bitmap.CompressFormat.PNG, 92, fos);
                }
                toast("Tu foto de perfil se actualizó");
                openMyProfileDialog();
            } else if (requestCode == REQ_PICK_WALLPAPER) {
                int maxW = 1080;
                if (bm.getWidth() > maxW) {
                    int nh = (int) (bm.getHeight() * (maxW / (float) bm.getWidth()));
                    bm = Bitmap.createScaledBitmap(bm, maxW, nh, true);
                }
                try (FileOutputStream fos = new FileOutputStream(getWallpaperFile())) {
                    bm.compress(Bitmap.CompressFormat.JPEG, 82, fos);
                }
                applyChatWallpaper();
                toast("Fondo de chat actualizado");
            }
        } catch (Exception e) {
            toast("Error al guardar imagen: " + e.getMessage());
        }
    }

    private File getMyAvatarFullFile() {
        return new File(getFilesDir(), "my_profile_full.jpg");
    }

    private File getAvatarFullFile(String waId) {
        File dir = new File(getFilesDir(), "avatars");
        if (!dir.exists()) dir.mkdirs();
        String safe = (waId != null ? waId : "0").replaceAll("[^a-zA-Z0-9_]", "_");
        return new File(dir, safe + "_full.jpg");
    }

    private void saveRawUriBytes(Uri uri, File outFile) {
        try (InputStream ris = getContentResolver().openInputStream(uri);
             FileOutputStream fos = new FileOutputStream(outFile)) {
            if (ris == null) return;
            byte[] buf = new byte[8192];
            int n;
            while ((n = ris.read(buf)) != -1) fos.write(buf, 0, n);
        } catch (Exception ignored) {}
    }

    private void saveFullResCopy(Bitmap src, File outFile) {
        try {
            int maxDim = 1280;
            Bitmap b = src;
            int w = b.getWidth(), h = b.getHeight();
            if (w > maxDim || h > maxDim) {
                float scale = Math.min(maxDim / (float) w, maxDim / (float) h);
                b = Bitmap.createScaledBitmap(b, Math.round(w * scale), Math.round(h * scale), true);
            }
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                b.compress(Bitmap.CompressFormat.JPEG, 90, fos);
            }
        } catch (Exception ignored) {}
    }

    private void openFullscreenPhoto(File imgFile, String title) {
        android.graphics.drawable.Drawable animDrawable = null;
        Bitmap bm = null;
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            try {
                android.graphics.ImageDecoder.Source src = android.graphics.ImageDecoder.createSource(imgFile);
                animDrawable = android.graphics.ImageDecoder.decodeDrawable(src);
            } catch (Exception ignored) {}
        }
        if (animDrawable == null) {
            bm = BitmapFactory.decodeFile(imgFile.getAbsolutePath());
            if (bm == null) {
                toast("No se pudo abrir la imagen");
                return;
            }
        }
        final android.app.Dialog dlg = new android.app.Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setBackgroundColor(Color.parseColor("#CC000000"));
        top.setPadding(dp(8), dp(12), dp(12), dp(12));

        TextView back = makeHeaderIcon("←", v -> dlg.dismiss());
        top.addView(back);

        TextView ttl = new TextView(this);
        ttl.setText(title != null ? title : "");
        ttl.setTextColor(Color.WHITE);
        ttl.setTextSize(17);
        ttl.setTypeface(null, Typeface.BOLD);
        ttl.setSingleLine(true);
        ttl.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(ttl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(top);

        ImageView iv = new ImageView(this);
        if (animDrawable != null) {
            iv.setImageDrawable(animDrawable);
            if (android.os.Build.VERSION.SDK_INT >= 28 && animDrawable instanceof android.graphics.drawable.AnimatedImageDrawable) {
                ((android.graphics.drawable.AnimatedImageDrawable) animDrawable).start();
            }
        } else {
            iv.setImageBitmap(bm);
        }
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setOnClickListener(v -> dlg.dismiss());
        root.addView(iv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        dlg.setContentView(root);
        dlg.show();
    }

    private void uploadOfficialProfilePhotoToMeta() {
        final String phoneId = prefs.getString(K_PHONE_ID, "").trim();
        final String token = prefs.getString(K_TOKEN, "").trim();
        if (phoneId.isEmpty() || token.isEmpty()) {
            toast("Configura Phone Number ID y Access Token en Ajustes");
            return;
        }
        File srcFile = getMyAvatarFullFile().exists() ? getMyAvatarFullFile() : getMyAvatarFile();
        if (!srcFile.exists()) {
            toast("Primero elige una foto en Cambiar foto");
            return;
        }
        Bitmap raw = BitmapFactory.decodeFile(srcFile.getAbsolutePath());
        if (raw == null) {
            toast("No se pudo leer la imagen para Meta");
            return;
        }
        int w = raw.getWidth(), h = raw.getHeight();
        int dim = Math.min(w, h);
        Bitmap sq = Bitmap.createBitmap(raw, (w - dim) / 2, (h - dim) / 2, dim, dim);
        Bitmap scaled = Bitmap.createScaledBitmap(sq, 640, 640, true);
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        scaled.compress(Bitmap.CompressFormat.PNG, 100, bos);
        final byte[] imgBytes = bos.toByteArray();

        toast("Subiendo foto oficial (PNG) a Meta...");
        io.execute(() -> {
            try {
                String appId = "1517405263784526";
                // Paso 1: crear sesion de subida (PNG 640x640 con file_name)
                java.net.URL u1 = new java.net.URL("https://graph.facebook.com/v21.0/" + appId
                    + "/uploads?file_name=profile.png&file_length=" + imgBytes.length + "&file_type=image/png");
                java.net.HttpURLConnection c1 = (java.net.HttpURLConnection) u1.openConnection();
                c1.setRequestMethod("POST");
                c1.setRequestProperty("Authorization", "OAuth " + token);
                String r1 = readHttpResp(c1);
                JSONObject j1 = new JSONObject(r1);
                String sessionId = j1.optString("id", "");
                if (sessionId.isEmpty()) {
                    showMetaErrorDialog("Error Paso 1 (uploads)", r1);
                    return;
                }

                // Paso 2: subir bytes PNG
                java.net.URL u2 = new java.net.URL("https://graph.facebook.com/v21.0/" + sessionId);
                java.net.HttpURLConnection c2 = (java.net.HttpURLConnection) u2.openConnection();
                c2.setRequestMethod("POST");
                c2.setDoOutput(true);
                c2.setRequestProperty("Authorization", "OAuth " + token);
                c2.setRequestProperty("file_offset", "0");
                c2.setRequestProperty("Content-Type", "image/png");
                try (java.io.OutputStream os = c2.getOutputStream()) {
                    os.write(imgBytes);
                }
                String r2 = readHttpResp(c2);
                JSONObject j2 = new JSONObject(r2);
                String handle = j2.optString("h", "");
                if (handle.isEmpty()) {
                    showMetaErrorDialog("Error Paso 2 (subida bytes)", r2);
                    return;
                }

                // Paso 3: asignar handle como foto oficial del numero de WhatsApp Business
                java.net.URL u3 = new java.net.URL("https://graph.facebook.com/v21.0/" + phoneId + "/whatsapp_business_profile");
                java.net.HttpURLConnection c3 = (java.net.HttpURLConnection) u3.openConnection();
                c3.setRequestMethod("POST");
                c3.setDoOutput(true);
                c3.setRequestProperty("Authorization", "Bearer " + token);
                c3.setRequestProperty("Content-Type", "application/json");
                JSONObject body = new JSONObject();
                body.put("messaging_product", "whatsapp");
                body.put("profile_picture_handle", handle);
                try (java.io.OutputStream os = c3.getOutputStream()) {
                    os.write(body.toString().getBytes("UTF-8"));
                }
                String r3 = readHttpResp(c3);
                JSONObject j3 = new JSONObject(r3);
                boolean ok = j3.optBoolean("success", false);
                if (ok) {
                    ui.post(() -> toast("Foto oficial publicada en WhatsApp!"));
                } else {
                    showMetaErrorDialog("Error Paso 3 (perfil WA)", r3 + "\n\nHandle usado: " + handle.substring(0, Math.min(40, handle.length())) + "...");
                }
            } catch (Exception e) {
                showMetaErrorDialog("Excepción subida Meta", String.valueOf(e.getMessage()));
            }
        });
    }

    private void showMetaErrorDialog(final String title, final String detail) {
        ui.post(() -> new AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(detail)
            .setPositiveButton("Cerrar", null)
            .show());
    }

    private static String readHttpResp(java.net.HttpURLConnection conn) throws Exception {
        int code = conn.getResponseCode();
        InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        if (is == null) return "";
        java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(is, "UTF-8"));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line);
        br.close();
        return sb.toString();
    }

    private File getMyAvatarFile() {
        return new File(getFilesDir(), "my_profile_avatar.png");
    }

    private void openMyProfileDialog() {
        ScrollView sv = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(20), dp(16), dp(20), dp(10));

        TextView preview = makeAvatar(prefs.getString("my_profile_name", "J"), "me", 110);
        preview.setTextSize(40);
        File mf = getMyAvatarFile();
        if (mf.exists()) {
            Bitmap bm = BitmapFactory.decodeFile(mf.getAbsolutePath());
            if (bm != null) {
                preview.setText("");
                preview.setBackground(new BitmapDrawable(getResources(), bm));
            }
        }
        preview.setOnClickListener(v -> {
            File full = getMyAvatarFullFile();
            File fallback = getMyAvatarFile();
            if (full.exists() || fallback.exists()) {
                openFullscreenPhoto(full.exists() ? full : fallback, prefs.getString("my_profile_name", "Mi Perfil"));
            } else {
                pickImage(REQ_PICK_MY_AVATAR);
            }
        });
        box.addView(preview);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brlp.topMargin = dp(12);
        brlp.bottomMargin = dp(10);

        TextView btnChange = new TextView(this);
        btnChange.setText("Cambiar foto");
        btnChange.setTextColor(Color.WHITE);
        btnChange.setTextSize(13);
        btnChange.setGravity(Gravity.CENTER);
        btnChange.setBackground(roundRect(Color.parseColor("#00A884"), dp(10)));
        btnChange.setPadding(dp(12), dp(9), dp(12), dp(9));
        btnChange.setOnClickListener(v -> pickImage(REQ_PICK_MY_AVATAR));
        LinearLayout.LayoutParams c1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        c1.rightMargin = dp(6);
        btnRow.addView(btnChange, c1);

        TextView btnClear = new TextView(this);
        btnClear.setText("Quitar foto");
        btnClear.setTextColor(C_TEXT);
        btnClear.setTextSize(13);
        btnClear.setGravity(Gravity.CENTER);
        btnClear.setBackground(roundRect(C_PANEL, dp(10)));
        btnClear.setPadding(dp(12), dp(9), dp(12), dp(9));
        btnClear.setOnClickListener(v -> {
            if (mf.exists()) mf.delete();
            File mfull = getMyAvatarFullFile();
            if (mfull.exists()) mfull.delete();
            toast("Foto eliminada");
            openMyProfileDialog();
        });
        btnRow.addView(btnClear, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(btnRow, brlp);

        TextView btnPubMeta = new TextView(this);
        btnPubMeta.setText("Publicar foto oficial en Meta (WhatsApp real)");
        btnPubMeta.setTextColor(Color.WHITE);
        btnPubMeta.setTextSize(12);
        btnPubMeta.setGravity(Gravity.CENTER);
        btnPubMeta.setBackground(roundRect(Color.parseColor("#005C4B"), dp(10)));
        btnPubMeta.setPadding(dp(12), dp(9), dp(12), dp(9));
        btnPubMeta.setOnClickListener(v -> uploadOfficialProfilePhotoToMeta());
        LinearLayout.LayoutParams pmlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pmlp.bottomMargin = dp(8);
        box.addView(btnPubMeta, pmlp);

        EditText myName = makeDialogInput("Tu nombre (ej: Janet)", InputType.TYPE_CLASS_TEXT);
        myName.setText(prefs.getString("my_profile_name", "Janet"));
        EditText myAbout = makeDialogInput("Estado / Info (ej: Disponible)", InputType.TYPE_CLASS_TEXT);
        myAbout.setText(prefs.getString("my_profile_about", "Disponible"));

        box.addView(makeFieldLabel("Nombre visible"));
        box.addView(myName);
        box.addView(makeFieldLabel("Info / Estado"));
        box.addView(myAbout);
        sv.addView(box);

        new AlertDialog.Builder(this)
            .setTitle("Mi Perfil")
            .setView(sv)
            .setPositiveButton("Guardar", (d, w) -> {
                prefs.edit()
                    .putString("my_profile_name", myName.getText().toString().trim())
                    .putString("my_profile_about", myAbout.getText().toString().trim())
                    .apply();
                toast("Perfil guardado");
            })
            .setNegativeButton("Cerrar", null)
            .show();
    }

    private void openContactProfileDialog(final String waId) {
        Models.ChatItem ch = db.getChat(waId);
        if (ch == null) return;
        ScrollView sv = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(20), dp(16), dp(20), dp(10));

        TextView preview = makeAvatar(ch.displayName(), waId, 110);
        preview.setTextSize(40);
        preview.setOnClickListener(v -> {
            File full = getAvatarFullFile(waId);
            File fallback = getAvatarFile(waId);
            if (full.exists() || fallback.exists()) {
                openFullscreenPhoto(full.exists() ? full : fallback, ch.displayName());
            } else {
                pickImage(REQ_PICK_AVATAR);
            }
        });
        box.addView(preview);

        TextView phoneTv = new TextView(this);
        phoneTv.setText("+" + waId);
        phoneTv.setTextColor(C_SUB);
        phoneTv.setTextSize(14);
        phoneTv.setPadding(0, dp(8), 0, dp(8));
        box.addView(phoneTv);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brlp.bottomMargin = dp(10);

        TextView btnChange = new TextView(this);
        btnChange.setText("Cambiar foto");
        btnChange.setTextColor(Color.WHITE);
        btnChange.setTextSize(13);
        btnChange.setGravity(Gravity.CENTER);
        btnChange.setBackground(roundRect(Color.parseColor("#00A884"), dp(10)));
        btnChange.setPadding(dp(12), dp(9), dp(12), dp(9));
        btnChange.setOnClickListener(v -> pickImage(REQ_PICK_AVATAR));
        LinearLayout.LayoutParams c1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        c1.rightMargin = dp(6);
        btnRow.addView(btnChange, c1);

        TextView btnClear = new TextView(this);
        btnClear.setText("Quitar foto");
        btnClear.setTextColor(C_TEXT);
        btnClear.setTextSize(13);
        btnClear.setGravity(Gravity.CENTER);
        btnClear.setBackground(roundRect(C_PANEL, dp(10)));
        btnClear.setPadding(dp(12), dp(9), dp(12), dp(9));
        btnClear.setOnClickListener(v -> {
            File af = getAvatarFile(waId);
            if (af.exists()) af.delete();
            File afull = getAvatarFullFile(waId);
            if (afull.exists()) afull.delete();
            refreshChatHeader();
            renderChats();
            toast("Foto del contacto restaurada");
        });
        btnRow.addView(btnClear, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(btnRow, brlp);

        EditText nameEt = makeDialogInput("Nombre personalizado", InputType.TYPE_CLASS_TEXT);
        nameEt.setText(ch.name != null ? ch.name : "");
        box.addView(makeFieldLabel("Nombre del contacto"));
        box.addView(nameEt);

        EditText notesEt = makeDialogInput("Notas internas (solo visibles para ti)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        notesEt.setMinLines(2);
        notesEt.setText(prefs.getString("note_" + waId, ""));
        box.addView(makeFieldLabel("Notas internas (no se envían)"));
        box.addView(notesEt);

        TextView btnPrompt = new TextView(this);
        btnPrompt.setText("Editar Prompt IA de este chat");
        btnPrompt.setTextColor(Color.parseColor("#8CF0D5"));
        btnPrompt.setTextSize(13);
        btnPrompt.setPadding(0, dp(8), 0, dp(4));
        btnPrompt.setOnClickListener(v -> openChatPromptDialog(waId));
        TextView btnVault = new TextView(this);
        boolean inV = isInVault(waId);
        btnVault.setText(inV ? "Sacar de Bóveda secreta" : "Mover a Bóveda secreta");
        btnVault.setTextColor(Color.parseColor("#FFB74D"));
        btnVault.setTextSize(13);
        btnVault.setPadding(0, dp(8), 0, dp(4));
        btnVault.setOnClickListener(v -> {
            toggleVault(waId);
            renderChats();
            toast(isInVault(waId) ? "Chat movido a Bóveda secreta" : "Chat restaurado a la lista");
        });
        box.addView(btnPrompt);
        box.addView(btnVault);
        sv.addView(box);

        new AlertDialog.Builder(this)
            .setTitle("Info del contacto")
            .setView(sv)
            .setPositiveButton("Guardar", (d, w) -> {
                String newName = nameEt.getText().toString().trim();
                db.setChatText(waId, "name", newName);
                prefs.edit().putString("note_" + waId, notesEt.getText().toString().trim()).apply();
                refreshChatHeader();
                renderChats();
                toast("Contacto actualizado");
            })
            .setNegativeButton("Cerrar", null)
            .show();
    }

    // ==================== BÓVEDA SECRETA Y PROGRAMADOR ====================

    private Set<String> getVaultSet() {
        String raw = prefs.getString("vault_ids", "");
        Set<String> set = new HashSet<>();
        if (raw != null && !raw.trim().isEmpty()) {
            for (String id : raw.split(",")) {
                if (!id.trim().isEmpty()) set.add(id.trim());
            }
        }
        return set;
    }

    private boolean isInVault(String waId) {
        return waId != null && getVaultSet().contains(waId);
    }

    private void toggleVault(String waId) {
        Set<String> set = getVaultSet();
        if (set.contains(waId)) set.remove(waId);
        else set.add(waId);
        StringBuilder sb = new StringBuilder();
        for (String id : set) {
            if (sb.length() > 0) sb.append(",");
            sb.append(id);
        }
        prefs.edit().putString("vault_ids", sb.toString()).apply();
    }

    private void openVaultPrompt() {
        String savedPin = prefs.getString("vault_pin", "");
        EditText et = makeDialogInput(savedPin.isEmpty() ? "Crea tu PIN (4 dígitos)" : "Ingresa tu PIN", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        new AlertDialog.Builder(this)
            .setTitle(savedPin.isEmpty() ? "Crear Bóveda secreta" : "Bóveda secreta")
            .setView(et)
            .setPositiveButton("Abrir", (d, w) -> {
                String pin = et.getText().toString().trim();
                if (pin.length() < 4) {
                    toast("El PIN debe tener al menos 4 dígitos");
                    return;
                }
                if (savedPin.isEmpty()) {
                    prefs.edit().putString("vault_pin", pin).apply();
                    toast("PIN creado");
                    showVaultChatsDialog();
                } else if (pin.equals(savedPin)) {
                    showVaultChatsDialog();
                } else {
                    toast("PIN incorrecto");
                }
            })
            .setNegativeButton("Cancelar", null)
            .show();
    }

    private void showVaultChatsDialog() {
        Set<String> ids = getVaultSet();
        if (ids.isEmpty()) {
            toast("La bóveda está vacía. Mueve un chat desde Info del contacto.");
            return;
        }
        final String[] idArr = ids.toArray(new String[0]);
        final String[] labels = new String[idArr.length];
        for (int i = 0; i < idArr.length; i++) {
            Models.ChatItem ch = db.getChat(idArr[i]);
            labels[i] = ch != null ? ch.displayName() : ("+" + idArr[i]);
        }
        new AlertDialog.Builder(this)
            .setTitle("Chats en Bóveda (" + idArr.length + ")")
            .setItems(labels, (d, which) -> openChat(idArr[which]))
            .setNegativeButton("Cerrar", null)
            .show();
    }

    private void openScheduleDialog() {
        if (activeChatId == null) return;
        final String chatId = activeChatId;
        final String initial = inputBox.getText().toString().trim();
        EditText msgEt = makeDialogInput("Mensaje a programar", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        msgEt.setMinLines(2);
        msgEt.setText(initial);
        final String[] opts = {"En 1 minuto", "En 5 minutos", "En 15 minutos", "En 30 minutos", "En 1 hora", "En 3 horas", "En 24 horas"};
        final long[] secs = {60L, 300L, 900L, 1800L, 3600L, 10800L, 86400L};
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(10), dp(18), dp(4));
        box.addView(msgEt);
        new AlertDialog.Builder(this)
            .setTitle("Programar mensaje")
            .setView(box)
            .setItems(opts, (d, which) -> {
                String txt = msgEt.getText().toString().trim();
                if (txt.isEmpty()) {
                    toast("Escribe el mensaje primero");
                    return;
                }
                long dueTs = (System.currentTimeMillis() / 1000L) + secs[which];
                try {
                    JSONArray arr = new JSONArray(prefs.getString("scheduled_msgs", "[]"));
                    JSONObject o = new JSONObject();
                    o.put("chat", chatId);
                    o.put("text", txt);
                    o.put("due", dueTs);
                    arr.put(o);
                    prefs.edit().putString("scheduled_msgs", arr.toString()).apply();
                    inputBox.setText("");
                    toast("Programado: " + opts[which]);
                } catch (Exception e) {
                    toast("Error: " + e.getMessage());
                }
            })
            .setNegativeButton("Cancelar", null)
            .show();
    }

    private void processScheduledMessages() {
        try {
            String raw = prefs.getString("scheduled_msgs", "[]");
            JSONArray arr = new JSONArray(raw);
            if (arr.length() == 0) return;
            long now = System.currentTimeMillis() / 1000L;
            JSONArray keep = new JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                long due = o.optLong("due", Long.MAX_VALUE);
                if (due <= now) {
                    final String chatId = o.optString("chat", "");
                    final String txt = o.optString("text", "");
                    if (!chatId.isEmpty() && !txt.isEmpty()) {
                        io.execute(() -> {
                            Models.ApiResult res = getClient().sendText(chatId, txt, "");
                            Models.MessageItem m = new Models.MessageItem();
                            m.waMsgId = res.messageId != null && !res.messageId.isEmpty() ? res.messageId : ("sched_" + System.currentTimeMillis());
                            m.chatId = chatId;
                            m.role = "me";
                            m.type = "text";
                            m.text = txt;
                            m.status = res.ok ? "sent" : "failed";
                            m.error = res.ok ? "" : res.error;
                            m.ts = System.currentTimeMillis() / 1000L;
                            db.saveMessage(m, "", false);
                            ui.post(() -> {
                                if (chatId.equals(activeChatId)) renderMessages(true);
                                else renderChats();
                                toast(res.ok ? "Mensaje programado enviado" : ("Falló programado: " + res.error));
                            });
                        });
                    }
                } else {
                    keep.put(o);
                }
            }
            if (keep.length() != arr.length()) {
                prefs.edit().putString("scheduled_msgs", keep.toString()).apply();
            }
        } catch (Exception ignored) {}
    }

    private void openSettingsDialog() {
        ScrollView sv = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(12), dp(18), dp(8));

        EditText phoneId = makeDialogInput("Ej: 1475957302277833", InputType.TYPE_CLASS_TEXT);
        phoneId.setText(prefs.getString(K_PHONE_ID, ""));
        EditText wabaId = makeDialogInput("Ej: 1496126519334109", InputType.TYPE_CLASS_TEXT);
        wabaId.setText(prefs.getString(K_WABA_ID, ""));
        EditText token = makeDialogInput("EAA...", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        token.setText(prefs.getString(K_TOKEN, ""));
        EditText syncUrl = makeDialogInput("https://.../sync", InputType.TYPE_TEXT_VARIATION_URI);
        syncUrl.setText(prefs.getString(K_SYNC_URL, ""));
        EditText syncKey = makeDialogInput("sync_...", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        syncKey.setText(prefs.getString(K_SYNC_KEY, ""));
        EditText prompt = makeDialogInput("Prompt IA global por defecto", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        prompt.setMinLines(3);
        prompt.setText(prefs.getString(K_PROMPT, "Eres un asistente comercial amable y directo en español."));

        final boolean[] secretsVisible = {true};
        TextView toggleVis = new TextView(this);
        toggleVis.setText("Ocultar Token y Sync Key");
        toggleVis.setTextColor(Color.parseColor("#8CF0D5"));
        toggleVis.setTextSize(12);
        toggleVis.setPadding(0, dp(4), 0, dp(8));
        toggleVis.setOnClickListener(v -> {
            secretsVisible[0] = !secretsVisible[0];
            int mode = secretsVisible[0]
                ? (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
                : (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            token.setInputType(mode);
            syncKey.setInputType(mode);
            token.setSelection(token.getText().length());
            syncKey.setSelection(syncKey.getText().length());
            toggleVis.setText(secretsVisible[0] ? "Ocultar Token y Sync Key" : "Mostrar Token y Sync Key");
        });

        LinearLayout wallRow = new LinearLayout(this);
        wallRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView btnPickWall = new TextView(this);
        btnPickWall.setText("Elegir fondo de chat");
        btnPickWall.setTextColor(Color.WHITE);
        btnPickWall.setTextSize(12);
        btnPickWall.setGravity(Gravity.CENTER);
        btnPickWall.setBackground(roundRect(C_ME_BUB, dp(10)));
        btnPickWall.setPadding(dp(12), dp(8), dp(12), dp(8));
        btnPickWall.setOnClickListener(v -> pickImage(REQ_PICK_WALLPAPER));
        LinearLayout.LayoutParams wlp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        wlp1.rightMargin = dp(6);
        wallRow.addView(btnPickWall, wlp1);

        TextView btnResetWall = new TextView(this);
        btnResetWall.setText("Restaurar fondo");
        btnResetWall.setTextColor(C_TEXT);
        btnResetWall.setTextSize(12);
        btnResetWall.setGravity(Gravity.CENTER);
        btnResetWall.setBackground(roundRect(C_PANEL, dp(10)));
        btnResetWall.setPadding(dp(12), dp(8), dp(12), dp(8));
        btnResetWall.setOnClickListener(v -> {
            File wf = getWallpaperFile();
            if (wf.exists()) wf.delete();
            applyChatWallpaper();
            toast("Fondo restaurado");
        });
        wallRow.addView(btnResetWall, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        box.addView(makeFieldLabel("Meta Phone Number ID"));
        box.addView(phoneId);
        box.addView(makeFieldLabel("Meta WABA ID (plantillas)"));
        box.addView(wabaId);
        box.addView(makeFieldLabel("Meta Access Token"));
        box.addView(token);
        box.addView(makeFieldLabel("URL Webhook Sync HTTPS"));
        box.addView(syncUrl);
        box.addView(makeFieldLabel("API Key del Webhook Sync"));
        box.addView(syncKey);
        box.addView(toggleVis);
        TextView btnOpenProfile = new TextView(this);
        TextView btnBackup = new TextView(this);
        btnBackup.setText("Respaldo y datos (JSON / CSV / VCF)");
        btnBackup.setTextColor(Color.WHITE);
        btnBackup.setTextSize(13);
        btnBackup.setGravity(Gravity.CENTER);
        btnBackup.setBackground(roundRect(Color.parseColor("#1D3549"), dp(10)));
        btnBackup.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams bklp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bklp.bottomMargin = dp(8);
        btnBackup.setOnClickListener(v -> openBackupMenuDialog());
        box.addView(btnBackup, bklp);
        TextView btnStats = new TextView(this);
        btnStats.setText("Panel CRM y estadisticas");
        btnStats.setTextColor(Color.WHITE);
        btnStats.setTextSize(13);
        btnStats.setGravity(Gravity.CENTER);
        btnStats.setBackground(roundRect(Color.parseColor("#2A4D3E"), dp(10)));
        btnStats.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stlp.bottomMargin = dp(8);
        btnStats.setOnClickListener(v -> openStatsDialog());
        box.addView(btnStats, stlp);

        TextView btnQuick = new TextView(this);
        btnQuick.setText("Respuestas rapidas");
        btnQuick.setTextColor(Color.WHITE);
        btnQuick.setTextSize(13);
        btnQuick.setGravity(Gravity.CENTER);
        btnQuick.setBackground(roundRect(Color.parseColor("#3B3A5E"), dp(10)));
        btnQuick.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams qrlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qrlp.bottomMargin = dp(8);
        btnQuick.setOnClickListener(v -> openQuickRepliesDialog());
        box.addView(btnQuick, qrlp);
        btnOpenProfile.setText("Mi perfil (foto, nombre y estado)");
        btnOpenProfile.setTextColor(Color.WHITE);
        btnOpenProfile.setTextSize(13);
        btnOpenProfile.setGravity(Gravity.CENTER);
        btnOpenProfile.setBackground(roundRect(Color.parseColor("#005C4B"), dp(10)));
        btnOpenProfile.setPadding(dp(12), dp(10), dp(12), dp(10));
        btnOpenProfile.setOnClickListener(v -> openMyProfileDialog());
        LinearLayout.LayoutParams oplp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        oplp.bottomMargin = dp(8);
        box.addView(makeFieldLabel("Personalización"));
        box.addView(btnOpenProfile, oplp);
        box.addView(wallRow);
        box.addView(makeFieldLabel("Prompt IA global por defecto"));
        box.addView(prompt);
        sv.addView(box);

        new AlertDialog.Builder(this)
            .setTitle("Ajustes Meta Cloud API")
            .setView(sv)
            .setPositiveButton("Guardar", (d, w) -> {
                prefs.edit()
                    .putString(K_PHONE_ID, phoneId.getText().toString().trim())
                    .putString(K_WABA_ID, wabaId.getText().toString().trim())
                    .putString(K_TOKEN, token.getText().toString().trim())
                    .putString(K_SYNC_URL, syncUrl.getText().toString().trim())
                    .putString(K_SYNC_KEY, syncKey.getText().toString().trim())
                    .putString(K_PROMPT, prompt.getText().toString().trim())
                    .apply();
                updateStatusBanner();
                toast("Configuración guardada localmente");
            })
            .setNegativeButton("Cancelar", null)
            .show();
    }

    // ==================== UTILIDADES UI ====================

    private TextView makeHeaderIcon(String icon, View.OnClickListener l) {
        TextView tv = new TextView(this);
        tv.setText(icon);
        tv.setTextColor(C_TEXT);
        tv.setTextSize(20);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(10), dp(6), dp(10), dp(6));
        tv.setOnClickListener(l);
        return tv;
    }

    private TextView makeMiniTag(String text, int bgColor) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(C_TEXT);
        tv.setTextSize(10);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setBackground(roundRect(bgColor, dp(6)));
        tv.setPadding(dp(5), dp(1), dp(5), dp(1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(5);
        tv.setLayoutParams(lp);
        return tv;
    }

    private TextView makeAvatar(String name, String seed, int sizeDp) {
        TextView tv = new TextView(this);
        tv.setGravity(Gravity.CENTER);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(sizeDp >= 44 ? 18 : 15);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        styleAvatar(tv, name, seed);
        return tv;
    }

    private void styleAvatar(TextView tv, String name, String seed) {
        if (seed != null && !seed.isEmpty() && !"0".equals(seed)) {
            File af = getAvatarFile(seed);
            if (af.exists()) {
                Bitmap bm = BitmapFactory.decodeFile(af.getAbsolutePath());
                if (bm != null) {
                    tv.setText("");
                    tv.setBackground(new BitmapDrawable(getResources(), bm));
                    return;
                }
            }
        }
        String initial = "?";
        if (name != null && !name.trim().isEmpty()) {
            initial = name.trim().substring(0, 1).toUpperCase(Locale.getDefault());
        }
        int idx = Math.abs((seed != null ? seed : "0").hashCode()) % AVATAR_COLORS.length;
        tv.setText(initial);
        tv.setBackground(circle(AVATAR_COLORS[idx]));
    }

    private EditText makeDialogInput(String hint, int inputType) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setInputType(inputType);
        et.setTextSize(14);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        et.setLayoutParams(lp);
        return et;
    }

    private View wrapDialog(View v) {
        LinearLayout box = new LinearLayout(this);
        box.setPadding(dp(18), dp(12), dp(18), dp(4));
        box.addView(v, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return box;
    }

    private String tickSymbol(String status) {
        if ("pending".equals(status)) return "◷";
        if ("failed".equals(status)) return "!";
        if ("delivered".equals(status) || "read".equals(status)) return "✓✓";
        return "✓";
    }

    private String formatClock(long tsSec) {
        if (tsSec <= 0) return "";
        return new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(tsSec * 1000L));
    }

    private String formatShortTime(long tsSec) {
        if (tsSec <= 0) return "";
        String day = formatDateChip(tsSec);
        if ("Hoy".equals(day)) return formatClock(tsSec);
        return day;
    }

    private String formatDateChip(long tsSec) {
        Calendar cal = Calendar.getInstance();
        int todayY = cal.get(Calendar.YEAR);
        int todayD = cal.get(Calendar.DAY_OF_YEAR);
        cal.setTimeInMillis(tsSec * 1000L);
        int y = cal.get(Calendar.YEAR);
        int d = cal.get(Calendar.DAY_OF_YEAR);
        if (y == todayY && d == todayD) return "Hoy";
        if (y == todayY && d == todayD - 1) return "Ayer";
        return new SimpleDateFormat("dd MMM", Locale.getDefault()).format(new Date(tsSec * 1000L));
    }

    private GradientDrawable roundRect(int color, int radiusPx) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(color);
        gd.setCornerRadius(radiusPx);
        return gd;
    }

    private GradientDrawable circle(int color) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.OVAL);
        gd.setColor(color);
        return gd;
    }

    private FrameLayout.LayoutParams matchParent() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private void openBackupMenuDialog() {
        String[] options = new String[] {
            "Exportar respaldo completo (JSON)",
            "Importar respaldo (JSON)",
            "Exportar contactos (VCF)",
            "Exportar reporte (CSV)"
        };
        new AlertDialog.Builder(this)
            .setTitle("Respaldo y datos")
            .setItems(options, (dialog, which) -> {
                if (which == 0) {
                    Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("application/json");
                    i.putExtra(Intent.EXTRA_TITLE, "vectra_backup.json");
                    startActivityForResult(i, REQ_EXPORT_JSON);
                } else if (which == 1) {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    startActivityForResult(i, REQ_IMPORT_JSON);
                } else if (which == 2) {
                    Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("text/vcard");
                    i.putExtra(Intent.EXTRA_TITLE, "vectra_contactos.vcf");
                    startActivityForResult(i, REQ_EXPORT_VCF);
                } else if (which == 3) {
                    Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("text/csv");
                    i.putExtra(Intent.EXTRA_TITLE, "vectra_reporte.csv");
                    startActivityForResult(i, REQ_EXPORT_CSV);
                }
            })
            .setNegativeButton("Cerrar", null)
            .show();
    }

    private void exportJsonBackup(Uri uri) {
        try {
            JSONObject root = new JSONObject();
            root.put("version", 1);
            root.put("exportedAt", System.currentTimeMillis() / 1000L);

            JSONArray chatsArr = new JSONArray();
            for (Models.ChatItem ch : db.getAllChatsRaw()) {
                JSONObject o = new JSONObject();
                o.put("waId", ch.waId);
                o.put("name", ch.name);
                o.put("mode", ch.mode);
                o.put("label", ch.label);
                o.put("prompt", ch.prompt);
                o.put("unread", ch.unread);
                o.put("pinned", ch.pinned);
                o.put("archived", ch.archived);
                o.put("muted", ch.muted);
                o.put("lastInboundTs", ch.lastInboundTs);
                o.put("lastMsg", ch.lastMsg);
                o.put("lastRole", ch.lastRole);
                o.put("lastStatus", ch.lastStatus);
                o.put("lastTs", ch.lastTs);
                chatsArr.put(o);
            }
            root.put("chats", chatsArr);

            JSONArray msgsArr = new JSONArray();
            for (Models.MessageItem msg : db.getAllMessagesRaw()) {
                JSONObject o = new JSONObject();
                o.put("waMsgId", msg.waMsgId);
                o.put("chatId", msg.chatId);
                o.put("role", msg.role);
                o.put("type", msg.type);
                o.put("text", msg.text);
                o.put("replyTo", msg.replyTo);
                o.put("replyPreview", msg.replyPreview);
                o.put("reaction", msg.reaction);
                o.put("status", msg.status);
                o.put("error", msg.error);
                o.put("ts", msg.ts);
                msgsArr.put(o);
            }
            root.put("messages", msgsArr);

            try (OutputStream os = getContentResolver().openOutputStream(uri);
                 OutputStreamWriter w = new OutputStreamWriter(os, java.nio.charset.StandardCharsets.UTF_8)) {
                w.write(root.toString(2));
            }
            toast("Respaldo JSON exportado (" + chatsArr.length() + " chats, " + msgsArr.length() + " mensajes)");
        } catch (Exception e) {
            toast("Error exportando JSON: " + e.getMessage());
        }
    }

    private void importJsonBackup(Uri uri) {
        try (InputStream is = getContentResolver().openInputStream(uri);
             BufferedReader br = new BufferedReader(new InputStreamReader(is, java.nio.charset.StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            JSONObject root = new JSONObject(sb.toString());

            java.util.Map<String, String> names = new java.util.HashMap<>();
            JSONArray chatsArr = root.optJSONArray("chats");
            if (chatsArr != null) {
                for (int i = 0; i < chatsArr.length(); i++) {
                    JSONObject o = chatsArr.optJSONObject(i);
                    if (o == null) continue;
                    String waId = o.optString("waId", "");
                    String name = o.optString("name", "");
                    if (!waId.isEmpty()) names.put(waId, name);
                }
            }

            int imported = 0;
            JSONArray msgsArr = root.optJSONArray("messages");
            if (msgsArr != null) {
                for (int i = 0; i < msgsArr.length(); i++) {
                    JSONObject o = msgsArr.optJSONObject(i);
                    if (o == null) continue;
                    Models.MessageItem msg = new Models.MessageItem();
                    msg.waMsgId = o.optString("waMsgId", "");
                    msg.chatId = o.optString("chatId", "");
                    msg.role = o.optString("role", "in");
                    msg.type = o.optString("type", "text");
                    msg.text = o.optString("text", "");
                    msg.replyTo = o.optString("replyTo", "");
                    msg.replyPreview = o.optString("replyPreview", "");
                    msg.reaction = o.optString("reaction", "");
                    msg.status = o.optString("status", "sent");
                    msg.error = o.optString("error", "");
                    msg.ts = o.optLong("ts", System.currentTimeMillis() / 1000L);
                    if (!msg.chatId.isEmpty()) {
                        db.saveMessage(msg, names.getOrDefault(msg.chatId, ""), false);
                        imported++;
                    }
                }
            }
            renderChats();
            if (activeChatId != null) refreshChatHeader();
            toast("Importacion completada: " + imported + " mensajes");
        } catch (Exception e) {
            toast("Error importando JSON: " + e.getMessage());
        }
    }

    private void exportVcfContacts(Uri uri) {
        try {
            StringBuilder sb = new StringBuilder();
            int count = 0;
            for (Models.ChatItem ch : db.getAllChatsRaw()) {
                String waId = ch.waId != null ? ch.waId.trim() : "";
                if (waId.isEmpty()) continue;
                String fn = ch.displayName().replace("\n", " ").replace("\r", " ");
                String phone = waId.startsWith("+") ? waId : ("+" + waId);
                sb.append("BEGIN:VCARD\r\n");
                sb.append("VERSION:3.0\r\n");
                sb.append("FN:").append(fn).append("\r\n");
                sb.append("TEL;TYPE=CELL:").append(phone).append("\r\n");
                sb.append("END:VCARD\r\n");
                count++;
            }
            try (OutputStream os = getContentResolver().openOutputStream(uri);
                 OutputStreamWriter w = new OutputStreamWriter(os, java.nio.charset.StandardCharsets.UTF_8)) {
                w.write(sb.toString());
            }
            toast("Contactos VCF exportados: " + count);
        } catch (Exception e) {
            toast("Error exportando VCF: " + e.getMessage());
        }
    }

    private static String csvEsc(String v) {
        if (v == null) return "";
        String s = v.replace("\r", " ").replace("\n", " ").replace("\"", "\"\"");
        return "\"" + s + "\"";
    }

    private void exportCsvReport(Uri uri) {
        try {
            StringBuilder sb = new StringBuilder();
            sb.append("\uFEFF");
            sb.append("wa_id,nombre,modo,etiqueta,no_leidos,fijado,archivado,silenciado,ventana_24h,ultimo_ts,ultimo_mensaje\r\n");
            int count = 0;
            for (Models.ChatItem ch : db.getAllChatsRaw()) {
                sb.append(csvEsc(ch.waId)).append(",");
                sb.append(csvEsc(ch.displayName())).append(",");
                sb.append(csvEsc(ch.mode)).append(",");
                sb.append(csvEsc(ch.label)).append(",");
                sb.append(ch.unread).append(",");
                sb.append(ch.pinned ? "si" : "no").append(",");
                sb.append(ch.archived ? "si" : "no").append(",");
                sb.append(ch.muted ? "si" : "no").append(",");
                sb.append(ch.isWindowOpen() ? "abierta" : "cerrada").append(",");
                sb.append(ch.lastTs).append(",");
                sb.append(csvEsc(ch.lastMsg)).append("\r\n");
                count++;
            }
            try (OutputStream os = getContentResolver().openOutputStream(uri);
                 OutputStreamWriter w = new OutputStreamWriter(os, java.nio.charset.StandardCharsets.UTF_8)) {
                w.write(sb.toString());
            }
            toast("Reporte CSV exportado: " + count + " chats");
        } catch (Exception e) {
            toast("Error exportando CSV: " + e.getMessage());
        }
    }

    private void openStatsDialog() {
        try {
            java.util.List<Models.ChatItem> chats = db.getAllChatsRaw();
            java.util.List<Models.MessageItem> msgs = db.getAllMessagesRaw();

            int totalChats = chats.size();
            int winOpen = 0, aiMode = 0, manualMode = 0, unreadTotal = 0, pinned = 0, archived = 0;
            int lblNuevo = 0, lblCotizado = 0, lblAgendado = 0, lblCerrado = 0, lblSin = 0;

            for (Models.ChatItem ch : chats) {
                if (ch.isWindowOpen()) winOpen++;
                if ("ai".equalsIgnoreCase(ch.mode)) aiMode++; else manualMode++;
                unreadTotal += Math.max(0, ch.unread);
                if (ch.pinned) pinned++;
                if (ch.archived) archived++;
                String lb = ch.label != null ? ch.label.trim().toLowerCase() : "";
                if (lb.equals("nuevo")) lblNuevo++;
                else if (lb.equals("cotizado")) lblCotizado++;
                else if (lb.equals("agendado")) lblAgendado++;
                else if (lb.equals("cerrado")) lblCerrado++;
                else lblSin++;
            }

            int mIn = 0, mAi = 0, mMe = 0, mFail = 0;
            for (Models.MessageItem mg : msgs) {
                if ("in".equalsIgnoreCase(mg.role)) mIn++;
                else if ("ai".equalsIgnoreCase(mg.role)) mAi++;
                else if ("me".equalsIgnoreCase(mg.role)) mMe++;
                if ("failed".equalsIgnoreCase(mg.status)) mFail++;
            }

            String summary =
                "CHATS TOTALES: " + totalChats + "\n" +
                "• Ventana 24h abierta: " + winOpen + " / cerrada: " + (totalChats - winOpen) + "\n" +
                "• Modo IA ON: " + aiMode + " | Manual: " + manualMode + "\n" +
                "• No leidos: " + unreadTotal + " | Fijados: " + pinned + " | Archivados: " + archived + "\n\n" +
                "EMBUDO POR ETIQUETA\n" +
                "• Nuevo: " + lblNuevo + "\n" +
                "• Cotizado: " + lblCotizado + "\n" +
                "• Agendado: " + lblAgendado + "\n" +
                "• Cerrado: " + lblCerrado + "\n" +
                "• Sin etiqueta: " + lblSin + "\n\n" +
                "MENSAJES (" + msgs.size() + ")\n" +
                "• Entrantes: " + mIn + "\n" +
                "• Respondidos por IA: " + mAi + "\n" +
                "• Respondidos manual: " + mMe + "\n" +
                "• Fallidos: " + mFail;

            new AlertDialog.Builder(this)
                .setTitle("Panel CRM y estadisticas")
                .setMessage(summary)
                .setPositiveButton("Exportar CSV", (d, w) -> {
                    Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("text/csv");
                    i.putExtra(Intent.EXTRA_TITLE, "reporte_crm.csv");
                    startActivityForResult(i, REQ_EXPORT_CSV);
                })
                .setNegativeButton("Cerrar", null)
                .show();
        } catch (Exception e) {
            toast("Error cargando estadisticas: " + e.getMessage());
        }
    }

    private JSONArray loadQuickReplies() {
        try {
            String raw = prefs.getString("quick_replies_json", "[]");
            return new JSONArray(raw);
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    private void saveQuickReplies(JSONArray arr) {
        prefs.edit().putString("quick_replies_json", arr.toString()).apply();
    }

    private void openQuickReplyEditor(final int editIdx) {
        JSONArray arr = loadQuickReplies();
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(18), dp(12), dp(18), dp(8));

        EditText etTitle = new EditText(this);
        etTitle.setHint("Titulo (ej: Saludo, Horario, Precios)");
        EditText etBody = new EditText(this);
        etBody.setHint("Texto de la respuesta rapida");
        etBody.setMinLines(3);

        if (editIdx >= 0 && editIdx < arr.length()) {
            JSONObject cur = arr.optJSONObject(editIdx);
            if (cur != null) {
                etTitle.setText(cur.optString("title", ""));
                etBody.setText(cur.optString("body", ""));
            }
        }
        form.addView(etTitle);
        form.addView(etBody);

        AlertDialog.Builder b = new AlertDialog.Builder(this)
            .setTitle(editIdx >= 0 ? "Editar respuesta rapida" : "Nueva respuesta rapida")
            .setView(form)
            .setPositiveButton("Guardar", (d, w) -> {
                try {
                    String t = etTitle.getText().toString().trim();
                    String body = etBody.getText().toString().trim();
                    if (t.isEmpty() || body.isEmpty()) {
                        toast("Completa titulo y texto");
                        return;
                    }
                    JSONObject item = new JSONObject();
                    item.put("title", t);
                    item.put("body", body);
                    if (editIdx >= 0 && editIdx < arr.length()) {
                        arr.put(editIdx, item);
                    } else {
                        arr.put(item);
                    }
                    saveQuickReplies(arr);
                    toast("Respuesta guardada");
                    openQuickRepliesDialog();
                } catch (Exception e) {
                    toast("Error guardando: " + e.getMessage());
                }
            })
            .setNegativeButton("Cancelar", null);

        if (editIdx >= 0 && editIdx < arr.length()) {
            b.setNeutralButton("Eliminar", (d, w) -> {
                JSONArray next = new JSONArray();
                for (int i = 0; i < arr.length(); i++) {
                    if (i != editIdx) next.put(arr.opt(i));
                }
                saveQuickReplies(next);
                toast("Respuesta eliminada");
                openQuickRepliesDialog();
            });
        }
        b.show();
    }

    private void openQuickRepliesDialog() {
        JSONArray arr = loadQuickReplies();
        String[] items = new String[arr.length() + 1];
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            items[i] = o != null ? o.optString("title", "Sin titulo") : "Sin titulo";
        }
        items[arr.length()] = "+ Nueva respuesta rapida";

        new AlertDialog.Builder(this)
            .setTitle("Respuestas rapidas")
            .setItems(items, (d, which) -> {
                if (which == arr.length()) {
                    openQuickReplyEditor(-1);
                    return;
                }
                JSONObject o = arr.optJSONObject(which);
                if (o == null) return;
                String title = o.optString("title", "");
                String body = o.optString("body", "");
                new AlertDialog.Builder(this)
                    .setTitle(title)
                    .setMessage(body)
                    .setPositiveButton("Copiar", (d2, w2) -> {
                        android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                        if (cm != null) {
                            cm.setPrimaryClip(android.content.ClipData.newPlainText("respuesta", body));
                        }
                        toast("Copiada al portapapeles");
                    })
                    .setNeutralButton("Editar", (d2, w2) -> openQuickReplyEditor(which))
                    .setNegativeButton("Cerrar", null)
                    .show();
            })
            .setNegativeButton("Cerrar", null)
            .show();
    }
}
