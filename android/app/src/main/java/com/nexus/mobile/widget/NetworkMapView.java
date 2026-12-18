package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.data.Agent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * La carte du réseau, en version verticale pour le téléphone : ce téléphone en haut,
 * le serveur au milieu, les PC en dessous. Chaque requête réelle de l'application y
 * passe sous forme de paquet.
 */
public class NetworkMapView extends ViewGroup {

    // Tailles, en dp (et sp pour les textes)
    private static final float NODE_PAD_DP = 8;
    private static final float NODE_STEP_DP = 3;
    private static final float NODE_ICON_DP = 36;
    private static final float NODE_NAME_SP = 24;
    private static final float NODE_DETAIL_SP = 14;
    private static final float ROW_DP = 124;
    private static final float MARGIN_DP = 12;
    private static final float EMPTY_SP = 15;
    private static final float NODE_MAX_WIDTH_DP = 156;
    private static final float NODE_GAP_DP = 8;
    /** La grille des paquets suit la taille des icônes de 36 dp. */
    private static final float PACKET_CELL_DP = 36;
    /** La branche d'un PC part trois cases au-dessus de lui. */
    private static final int BRANCH_ABOVE_CELLS = 3;
    /** Le téléphone et le serveur occupent les deux premières lignes. */
    private static final int TOP_ROWS = 2;

    public interface Listener {
        void onAgent(Agent agent);

        void onServer();
    }

    public static final String PHONE = "PHONE";
    public static final String SERVER = "SERVER";


    private final PacketLayer layer = new PacketLayer();
    private final Map<String, Node> nodes = new LinkedHashMap<>();
    private final Map<String, Agent> agents = new LinkedHashMap<>();
    private final TextView empty;
    private final Typeface title;
    private final Typeface body;
    private final int row;
    private final int margin;
    private Listener listener;
    private boolean serverOk = true;

    /** Un appareil de la carte : icône, nom, détail. */
    private final class Node extends LinearLayout {
        final ImageView icon;
        final TextView name;
        final TextView detail;

        Node(Context context, String iconName) {
            super(context);
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER_HORIZONTAL);
            int pad = Pixels.dp(context, NODE_PAD_DP);
            setPadding(pad / 2, pad, pad / 2, pad);
            setBackground(CoinDrawable.pressable(Palette.TRANSPARENT, Palette.ACIER, Pixels.dp(context, NODE_STEP_DP)));
            icon = Pixels.icon(context, iconName, NODE_ICON_DP);
            addView(icon);
            name = new TextView(context);
            name.setTypeface(title);
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, NODE_NAME_SP);
            name.setTextColor(Palette.CRAIE);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setGravity(Gravity.CENTER_HORIZONTAL);
            name.setIncludeFontPadding(false);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            params.topMargin = pad / 2 + pad / 4;
            addView(name, params);
            detail = new TextView(context);
            detail.setTypeface(body);
            detail.setTextSize(TypedValue.COMPLEX_UNIT_SP, NODE_DETAIL_SP);
            detail.setSingleLine(true);
            detail.setGravity(Gravity.CENTER_HORIZONTAL);
            addView(detail, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        }

        void show(String iconName, String text, String info, boolean alert) {
            Pixels.set(icon, iconName);
            name.setText(text);
            detail.setText(info);
            detail.setTextColor(alert ? Palette.ALERTE_TEXTE : Palette.BRUME);
            setContentDescription(text + ", " + info);
        }
    }

    public NetworkMapView(Context context, Typeface title, Typeface body) {
        super(context);
        this.title = title;
        this.body = body;
        setWillNotDraw(false);
        setClipChildren(false);
        row = Pixels.dp(context, ROW_DP);
        margin = Pixels.dp(context, MARGIN_DP);

        empty = new TextView(context);
        empty.setTypeface(body);
        empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, EMPTY_SP);
        empty.setTextColor(Palette.BRUME);
        empty.setGravity(Gravity.CENTER);
        empty.setText("No PC yet. Pair an agent from the dashboard: it shows up here as soon as it connects.");
        addView(empty);

        Node phone = new Node(context, "provisoires/phone");
        phone.setClickable(false);
        nodes.put(PHONE, phone);
        addView(phone);
        Node server = new Node(context, "provisoires/server");
        server.setOnClickListener(v -> {
            if (listener != null) listener.onServer();
        });
        nodes.put(SERVER, server);
        addView(server);
    }

    public void setListener(Listener value) {
        listener = value;
    }

    /** Met à jour toute la carte. Les nœuds existants sont réutilisés. */
    public void show(String phoneName, String serverName, boolean reachable, List<Agent> list) {
        serverOk = reachable;
        nodes.get(PHONE).show("provisoires/phone", phoneName, "This phone", false);
        nodes.get(SERVER).show(reachable ? "provisoires/server" : "server_red", serverName, reachable ? "Running" : "Unreachable", !reachable);

        Set<String> seen = new HashSet<>();
        agents.clear();
        for (final Agent agent : list) {
            seen.add(agent.id);
            agents.put(agent.id, agent);
            Node node = nodes.get(agent.id);
            if (node == null) {
                node = new Node(getContext(), "computer");
                nodes.put(agent.id, node);
                addView(node);
            }
            node.setOnClickListener(v -> {
                Agent current = agents.get(agent.id);
                if (listener != null && current != null) listener.onAgent(current);
            });
            boolean offline = !agent.isOnline() || !reachable;
            node.show(offline ? "computer_off_red" : "computer", agent.name, detail(agent), offline);
        }
        List<String> gone = new ArrayList<>();
        for (String id : nodes.keySet()) if (!id.equals(PHONE) && !id.equals(SERVER) && !seen.contains(id)) gone.add(id);
        for (String id : gone) removeView(nodes.remove(id));
        empty.setVisibility(list.isEmpty() ? VISIBLE : GONE);
        requestLayout();
        invalidate();
    }

    private static String detail(Agent agent) {
        if (!agent.isOnline()) return "Offline";
        if (agent.activeCommands > 0) return agent.activeCommands + " running";
        if (agent.latencyMs < 0) return "Online";
        return (agent.latencyMs < 1 ? "< 1" : String.valueOf(agent.latencyMs)) + " ms";
    }

    /** Une requête de ce téléphone vers le serveur vient de partir. */
    public void requestSent() {
        if (Pixels.calm(getContext())) return;
        layer.fly(PHONE, false, 0, false, anchor(SERVER, true));
        postInvalidateOnAnimation();
    }

    /** Sa réponse est arrivée (rouge si le serveur n'a pas répondu correctement). */
    public void answered(boolean ok) {
        if (Pixels.calm(getContext())) return;
        layer.fly(PHONE, true, 0, !ok, anchor(PHONE, false));
        postInvalidateOnAnimation();
    }

    /**
     * Toujours deux colonnes : le tronc qui descend du serveur passe dans l'allée centrale,
     * sans jamais traverser un PC.
     */
    private static final int COLUMNS = 2;

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int columns = COLUMNS;
        int agentRows = Math.max(1, (agents.size() + columns - 1) / columns);
        int height = margin * 2 + row * (TOP_ROWS + agentRows);
        int nodeWidth = Math.min(Pixels.dp(getContext(), NODE_MAX_WIDTH_DP), width / columns - Pixels.dp(getContext(), NODE_GAP_DP));
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child == empty) {
                child.measure(MeasureSpec.makeMeasureSpec(width - margin * 4, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            } else {
                child.measure(MeasureSpec.makeMeasureSpec(nodeWidth, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(row, MeasureSpec.AT_MOST));
            }
        }
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int width = r - l;
        int columns = COLUMNS;
        place(nodes.get(PHONE), width / 2, margin);
        place(nodes.get(SERVER), width / 2, margin + row);
        int index = 0;
        for (String id : agents.keySet()) {
            int column = index % columns;
            int line = index / columns;
            place(nodes.get(id), width * (2 * column + 1) / (2 * columns), margin + row * (TOP_ROWS + line));
            index++;
        }
        empty.layout(margin * 2, margin + row * 2 + row / 4, margin * 2 + empty.getMeasuredWidth(), margin + row * 2 + row / 4 + empty.getMeasuredHeight());
        buildRoutes(width, b - t);
    }

    private void place(View child, int centerX, int top) {
        int w = child.getMeasuredWidth();
        child.layout(centerX - w / 2, top, centerX + w / 2, top + child.getMeasuredHeight());
    }

    /** Point de départ (bas) ou d'arrivée (haut) d'un trajet, en cases. */
    private int[] anchor(String id, boolean top) {
        Node node = nodes.get(id);
        if (node == null) return null;
        int px = layer.scale();
        int x = (node.getLeft() + node.getRight()) / 2 / px;
        int y = top ? node.getTop() / px - 2 : node.getBottom() / px + 1;
        return new int[]{x, y};
    }

    private void buildRoutes(int width, int height) {
        layer.resize(width, height, Pixels.scale(getContext(), PACKET_CELL_DP));
        layer.clearRoutes();
        layer.route(PHONE, anchor(PHONE, false), anchor(SERVER, true), serverOk ? PacketLayer.IDLE : PacketLayer.OFFLINE);
        for (Agent agent : agents.values()) {
            int style = !serverOk || !agent.isOnline() ? PacketLayer.OFFLINE : agent.activeCommands > 0 ? PacketLayer.ACTIVE : PacketLayer.IDLE;
            // Tronc central, puis une branche horizontale juste au-dessus du PC.
            int[] from = anchor(SERVER, false);
            int[] to = anchor(agent.id, true);
            int branch = to[1] - BRANCH_ABOVE_CELLS;
            layer.path(agent.id, new int[][]{from, {from[0], branch}, {to[0], branch}, to}, style);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (layer.draw(canvas)) postInvalidateOnAnimation();
    }
}
