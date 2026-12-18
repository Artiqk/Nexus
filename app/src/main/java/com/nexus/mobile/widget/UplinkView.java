package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.text.TextPaint;
import android.view.View;

/**
 * Le trajet d'une commande : ce téléphone → le serveur → le PC. Les paquets suivent
 * l'état réel de la commande (envoyée, prise en charge, réussie ou échouée).
 */
public class UplinkView extends View {

    // Tailles, en dp
    private static final float ICON_DP = 28;
    private static final float TEXT_DP = 13;
    /** Sous les icônes : leurs noms. */
    private static final float LABEL_ROOM_DP = 26;
    private static final float LABEL_GAP_DP = 8;
    private static final float LABEL_BASELINE_DP = 18;
    /** Trois noms côte à côte : téléphone, serveur, PC. */
    private static final float NAMES = 3f;

    private static final String OUT = "OUT";
    private static final String RELAY = "RELAY";

    private final PacketLayer layer = new PacketLayer();
    private final Paint blit = new Paint();
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Rect box = new Rect();
    private final int scale;
    private String agentName = "PC";
    private boolean agentOffline;
    /** Le serveur ne répond plus : son icône passe en rouge. */
    private boolean serverDown;
    private int[] phone;
    private int[] server;
    private int[] agent;

    public UplinkView(Context context, Typeface font) {
        super(context);
        scale = Pixels.scale(context, ICON_DP);
        blit.setFilterBitmap(false);
        text.setTypeface(font);
        text.setTextSize(Pixels.dp(context, TEXT_DP));
        text.setColor(Palette.BRUME);
        text.setTextAlign(Paint.Align.CENTER);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void setServerDown(boolean value) {
        if (serverDown == value) return;
        serverDown = value;
        if (getWidth() > 0) buildRoutes(getWidth(), getHeight());
        invalidate();
    }

    public void setAgent(String name, boolean offline) {
        agentName = name;
        agentOffline = offline;
        if (getWidth() > 0) buildRoutes(getWidth(), getHeight());
        invalidate();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int height = Pixels.GRID * scale + Pixels.dp(getContext(), LABEL_ROOM_DP);
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), height);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        buildRoutes(w, h);
    }

    private void buildRoutes(int w, int h) {
        layer.resize(w, h, scale);
        int cells = w / scale;
        int middle = Pixels.GRID / 2;
        int side = Pixels.GRID / 2 + 1;
        phone = new int[]{side, middle};
        server = new int[]{cells / 2, middle};
        agent = new int[]{cells - side - 2, middle};
        layer.clearRoutes();
        layer.route(OUT, new int[]{phone[0] + side + 1, middle}, new int[]{server[0] - side - 1, middle}, serverDown ? PacketLayer.OFFLINE : PacketLayer.IDLE);
        layer.route(RELAY, new int[]{server[0] + side + 1, middle}, new int[]{agent[0] - side - 1, middle}, agentOffline ? PacketLayer.OFFLINE : PacketLayer.IDLE);
    }

    /** La commande part : téléphone → serveur, puis serveur → PC. */
    public void sent() {
        if (Pixels.calm(getContext()) || phone == null) return;
        layer.fly(OUT, false, 0, false, server);
        layer.fly(RELAY, false, layer.travel(OUT), false, agent);
        postInvalidateOnAnimation();
    }

    /** Le PC a pris la commande en charge. */
    public void running() {
        if (Pixels.calm(getContext()) || agent == null) return;
        layer.pulse(agent, false);
        postInvalidateOnAnimation();
    }

    /**
     * La réponse revient. silent : rien n'est venu du PC (délai dépassé, PC parti), c'est
     * le serveur qui a conclu.
     */
    public void finished(boolean failed, boolean silent) {
        if (Pixels.calm(getContext()) || phone == null) return;
        long delay = 0;
        if (!silent) {
            layer.fly(RELAY, true, 0, failed, server);
            delay = layer.travel(RELAY);
        }
        layer.fly(OUT, true, delay, failed, phone);
        postInvalidateOnAnimation();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        boolean again = layer.draw(canvas);
        if (phone != null) {
            icon(canvas, "provisoires/phone", phone, "This phone");
            icon(canvas, serverDown ? "server_red" : "provisoires/server", server, serverDown ? "Server unreachable" : "Server");
            icon(canvas, agentOffline ? "computer_off_red" : "computer", agent, agentName);
        }
        if (again) postInvalidateOnAnimation();
    }

    private void icon(Canvas canvas, String name, int[] at, String label) {
        Bitmap bitmap = Pixels.bitmap(getContext(), name);
        int left = (at[0] - Pixels.GRID / 2) * scale;
        int top = (at[1] - Pixels.GRID / 2) * scale;
        box.set(left, top, left + Pixels.GRID * scale, top + Pixels.GRID * scale);
        canvas.drawBitmap(bitmap, null, box, blit);
        float max = getWidth() / NAMES - Pixels.dp(getContext(), LABEL_GAP_DP);
        CharSequence fitted = TextUtils.ellipsize(label, text, max, TextUtils.TruncateAt.END);
        float x = Math.max(max / 2, Math.min(getWidth() - max / 2, box.centerX()));
        canvas.drawText(fitted, 0, fitted.length(), x, box.bottom + Pixels.dp(getContext(), LABEL_BASELINE_DP), text);
    }
}
