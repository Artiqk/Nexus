package com.nexus.mobile.ui;

import android.animation.ValueAnimator;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TableLayout;
import android.widget.TextView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.CommandIds;
import com.nexus.mobile.data.Runner;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.DeviceMap;
import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.HexLoader;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;
import com.nexus.mobile.widget.Timing;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * NETWORK SCAN : le réseau local vu depuis un PC : network_devices liste les appareils de son
 * sous-réseau privé (requêtes ARP, aucun port sondé). Le chargeur pendant le balayage, puis
 * la carte (DeviceMap) et la liste, qui se replie. L'appareil touché s'allume dans les deux.
 */
public class LanActivity extends NexusActivity {

    private static final float SIDE_DP = 20;
    private static final float WAIT_BAR_TOP_DP = 18;
    private static final float STATUS_TOP_DP = 10;
    private static final float BAR_DP = 40;
    private static final float BAR_PAD_DP = 12;
    private static final float ARROW_DP = 16;
    private static final float HALF_TURN = 180;

    public static final String EXTRA_ID = NexusActivity.EXTRA_AGENT;

    private Agent agent;
    private AgentLine header;
    private View waiting;
    private LoadBar loading;
    /** Le résultat : la carte et la liste, ou l'erreur. */
    private FrameLayout results;
    private TextView status;
    private HexLoader loader;
    private boolean busy;

    private final List<JSONObject> devices = new ArrayList<>();
    /** Ce que le balayage n'a pas pu voir. */
    private final List<String> notes = new ArrayList<>();
    private String gateway = "";
    /** L'adresse de l'appareil choisi, ou null. */
    private String chosen;
    private View chosenStrip;
    private DeviceMap map;
    private ResultBlock block;
    private ResultBody body;
    private ImageView arrow;
    private boolean folded;
    private float fold;
    private ValueAnimator folding;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        String id = getIntent().getStringExtra(EXTRA_ID);
        agent = id == null || !Session.open(this) ? null : Session.agent(id);
        if (agent == null) {
            startActivity(new Intent(this, BootActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            finish();
            return;
        }
        LinearLayout page = Ui.column(this);
        header = Chrome.header(this, agent);
        page.addView(header, Ui.fill());
        Chrome.addPath(this, page, CommandIds.NETWORK_DEVICES);

        FrameLayout body = new FrameLayout(this);
        LinearLayout wait = Ui.column(this);
        wait.setGravity(Gravity.CENTER_HORIZONTAL);
        loader = new HexLoader(this);
        LinearLayout.LayoutParams loaderParams = Ui.wrap();
        loaderParams.gravity = Gravity.CENTER_HORIZONTAL;
        wait.addView(loader, loaderParams);
        loading = new LoadBar(this, true);
        LinearLayout.LayoutParams barParams = Ui.margins(Ui.fill(), this, WAIT_BAR_TOP_DP, 0);
        barParams.leftMargin = Ui.dp(this, SIDE_DP);
        barParams.rightMargin = Ui.dp(this, SIDE_DP);
        wait.addView(loading.view(), barParams);
        waiting = wait;
        body.addView(wait, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        results = new FrameLayout(this);
        status = Ui.mono(this, "", TextSize.CAPTION, Palette.ALERTE_TEXTE);
        int pad = Ui.dp(this, SIDE_DP);
        status.setPadding(pad, Ui.dp(this, STATUS_TOP_DP), pad, 0);
        results.addView(status);
        body.addView(results, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        page.addView(body, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        new HexBackdrop(this).follow(page, loader, wait, body);
        setPage(page);
        // Lancé depuis la page de la commande : la liste est déjà là, pas de chargeur
        Command ready = Screens.ready(CommandIds.NETWORK_DEVICES, agent.id);
        if (ready != null && !ready.isFailed() && ready.result instanceof JSONObject) {
            waiting.setVisibility(View.GONE);
            results.setVisibility(View.VISIBLE);
            show((JSONObject) ready.result, ready.took());
        } else {
            scan();
        }
    }

    private void scan() {
        if (busy) return;
        busy = true;
        results.setVisibility(View.GONE);
        waiting.setVisibility(View.VISIBLE);
        loader.invalidate();
        loading.start(CommandIds.NETWORK_DEVICES, agent.name);
        Sfx.send(this);
        final long at = System.currentTimeMillis();
        Runner.run(this, agent.id, CommandIds.NETWORK_DEVICES, null, (Command command, ApiException error) -> {
            busy = false;
            loading.stop();
            if (error != null && handleRevoked(error)) return;
            waiting.setVisibility(View.GONE);
            results.setVisibility(View.VISIBLE);
            if (command != null && !command.isFailed() && command.result instanceof JSONObject) {
                Sfx.success(this);
                show((JSONObject) command.result, System.currentTimeMillis() - at);
            } else {
                Sfx.failure(this);
                status.setText("> scan failed\n> " + Runner.why(command, error));
            }
        });
    }

    private void show(JSONObject result, long took) {
        devices.clear();
        JSONArray list = result.optJSONArray("devices");
        for (int i = 0; list != null && i < list.length(); i++) if (list.optJSONObject(i) != null) devices.add(list.optJSONObject(i));
        // Ce PC d'abord, le reste dans l'ordre des adresses
        devices.sort((a, b) -> Boolean.compare(b.optBoolean("self"), a.optBoolean("self")));
        gateway = text(result, "gateway");
        // Un agent d'avant 1.1.0 ne dit ni la passerelle (on la cherche par son nom) ni la partie balayée
        for (JSONObject d : devices) if (gateway.isEmpty() && DeviceIcon.of(text(d, "name")).equals(DeviceIcon.ROUTER)) gateway = d.optString("ip");
        String subnet = text(result, "subnet");
        String scanned = text(result, "scanned");
        notes.clear();
        if (!scanned.isEmpty() && !scanned.equals(subnet)) {
            notes.add("> network too big to scan whole");
            notes.add("  only " + scanned + " was scanned");
        }
        if (result.optBoolean("partial")) notes.add("> time is up: some devices may be missing");
        header.setInfo(Format.plural(devices.size(), "device") + " · " + Format.duration(took), false);

        List<DeviceMap.Node> nodes = new ArrayList<>();
        DeviceMap.Node hub = null;
        for (JSONObject d : devices) {
            DeviceMap.Node node = new DeviceMap.Node(d.optString("ip"), name(d), icon(d), d.optBoolean("self"));
            if (d.optString("ip").equals(gateway)) hub = node;
            else nodes.add(node);
        }
        map = new DeviceMap(this, Ui.pixel(this), Ui.mono(this));
        map.show(hub, nodes, subnet, !notes.isEmpty());
        map.setListener(new DeviceMap.Listener() {
            @Override
            public void onDevice(String ip) {
                choose(ip, true);
            }

            @Override
            public void onMore() {
                fold(false);
            }
        });
        block = new ResultBlock(this);
        LinearLayout sheet = Ui.column(this);
        sheet.addView(bar(), new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, BAR_DP)));
        sheet.addView(block, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        body = new ResultBody(this, map, sheet, DeviceMap.REACH_DP, Ui.dp(this, BAR_DP));
        results.removeAllViews();
        results.addView(body);
        draw();
    }

    // --- La liste ---------------------------------------------------------------------------

    private void draw() {
        block.clear();
        for (String note : notes) block.note(note, true);
        if (devices.isEmpty()) block.note("> nobody answered", false);
        for (JSONObject d : devices) {
            String ip = d.optString("ip");
            String vendor = text(d, "vendor");
            boolean on = ip.equals(chosen);
            String name = name(d);
            String icon = icon(d);
            View strip = block.strip(block.key(icon, icon, d.optBoolean("self")), text(d, "name").isEmpty() && !vendor.isEmpty() ? name + " · " + vendor : name,
                    ip, TextSize.CAPTION, on ? Palette.CRAIE : Palette.BRUME, on, () -> choose(ip, false));
            if (!on) continue;
            TableLayout facts = block.facts(Palette.CRAIE);
            Blocks.fact(facts, "MAKER", vendor.isEmpty() ? "unknown" : vendor, false);
            Blocks.fact(facts, "MAC", text(d, "mac"), false);
            chosenStrip = strip;
        }
    }

    /** L'appareil touché s'allume sur la carte et dans la liste ; le toucher encore l'éteint. */
    private void choose(String ip, boolean fromMap) {
        chosen = ip.equals(chosen) ? null : ip;
        chosenStrip = null;
        map.choose(chosen);
        draw();
        if (fromMap && chosenStrip != null) block.reveal(chosenStrip);
    }

    /** La barre de la liste : un toucher ou un glissement la replie, ou la rouvre. */
    private View bar() {
        LinearLayout bar = Ui.row(this);
        bar.setBackground(Blocks.edged(this, Palette.TRAIT));
        bar.setPadding(Ui.dp(this, BAR_PAD_DP), 0, Ui.dp(this, BAR_PAD_DP), 0);
        bar.addView(Ui.title(this, Tags.of("LIST"), Blocks.TAG_SP, Palette.CRAIE), Ui.wrap());
        TextView count = Ui.mono(this, Format.plural(devices.size(), "device"), TextSize.LEGEND, Palette.BRUME);
        count.setPadding(Ui.dp(this, BAR_PAD_DP), 0, 0, 0);
        bar.addView(count, Ui.weight(1));
        arrow = Pixels.icon(this, "arrow", ARROW_DP);
        bar.addView(arrow);
        bar.setContentDescription("List of devices, tap to fold or open");
        bar.setOnClickListener(v -> fold(!folded));
        final float[] from = new float[1];
        int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        bar.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) from[0] = event.getRawY();
            if (event.getActionMasked() != MotionEvent.ACTION_UP) return false;
            float moved = event.getRawY() - from[0];
            if (Math.abs(moved) <= slop) return false;
            // Un glissement n'est pas un toucher : le clic est annulé
            v.setPressed(false);
            fold(moved > 0);
            return true;
        });
        return bar;
    }

    private void fold(boolean value) {
        if (value == folded) return;
        folded = value;
        Haptics.tick(body);
        if (folding != null) folding.cancel();
        folding = ValueAnimator.ofFloat(fold, value ? 1 : 0);
        folding.setDuration(Pixels.calm(this) ? 0 : Timing.LIST_FOLD_MS);
        folding.setInterpolator(Timing.IN_OUT);
        folding.addUpdateListener(a -> {
            fold = (float) a.getAnimatedValue();
            body.setFold(fold);
            map.setFold(fold);
            arrow.setRotation(HALF_TURN * fold);
            // Repliée, la liste n'est plus lue par TalkBack
            block.setVisibility(fold == 1 ? View.INVISIBLE : View.VISIBLE);
        });
        folding.start();
    }

    @Override
    protected void onDestroy() {
        if (folding != null) folding.cancel();
        super.onDestroy();
    }

    private String icon(JSONObject device) {
        if (device.optString("ip").equals(gateway)) return DeviceIcon.ROUTER;
        return device.optBoolean("self") ? DeviceIcon.COMPUTER : DeviceIcon.of(text(device, "name"));
    }

    private static String name(JSONObject device) {
        String name = text(device, "name");
        return name.isEmpty() ? "unknown" : name;
    }

    /** Un champ, ou "" s'il manque ou vaut null. */
    private static String text(JSONObject from, String field) {
        return from.isNull(field) ? "" : from.optString(field, "");
    }
}
