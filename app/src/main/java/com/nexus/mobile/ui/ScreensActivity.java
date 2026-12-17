package com.nexus.mobile.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.Base64;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TableLayout;

import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Catalogue;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.CommandIds;
import com.nexus.mobile.data.Runner;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * SCREENS : les écrans du PC dessinés à l'échelle, placés comme dans Windows. Toucher un
 * écran ouvre sa fiche ; SHOT capture cet écran seul.
 */
public class ScreensActivity extends ResultPage {

    private static final float MAP_HEIGHT_DP = 180;
    private static final float MAP_TOP_DP = 24;

    private final List<JSONObject> screens = new ArrayList<>();
    private JSONObject chosen;
    private ScreenMap map;
    private ActionZone zone;

    @Override
    String cmdId() {
        return CommandIds.SCREEN_LIST;
    }

    @Override
    String title() {
        return "Screens";
    }

    @Override
    void show(JSONObject result) {
        screens.clear();
        JSONArray list = result.optJSONArray("screens");
        for (int i = 0; list != null && i < list.length(); i++) if (list.optJSONObject(i) != null) screens.add(list.optJSONObject(i));
        subtitle.setText((agent.name + " · " + Format.plural(screens.size(), "screen")).toUpperCase(Locale.ROOT));
        content.removeAllViews();
        map = new ScreenMap(this);
        content.addView(map, Ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, MAP_HEIGHT_DP)), this, MAP_TOP_DP, 0));
        content.addView(Ui.mono(this, "drawn to scale, as arranged in Windows", TextSize.LEGEND, Palette.BRUME), Ui.fill());
        if (zone == null) {
            zone = new ActionZone(this);
            zone.setSimple(Session.simpleDisplay(this));
            zone.onTap(this::shoot);
            bottom.addView(zone.view(), Ui.fill());
        }
        for (JSONObject screen : screens) if (screen.optBoolean("primary")) choose(screen);
        if (chosen == null && !screens.isEmpty()) choose(screens.get(0));
    }

    private void choose(JSONObject screen) {
        chosen = screen;
        if (map != null) map.invalidate();
        TableLayout facts = openDetails();
        Blocks.fact(facts, "SCREEN", screen.optInt("number") + (screen.optBoolean("primary") ? " · main" : ""), false);
        Blocks.fact(facts, "RESOLUTION", screen.optInt("width") + " × " + screen.optInt("height"), false);
        if (screen.has("x")) Blocks.fact(facts, "POSITION", screen.optInt("x") + ", " + screen.optInt("y"), false);
        if (agent.commands.contains(CommandIds.SCREENSHOT)) zone.offer("SHOT", "Screenshot", false, "screenshot this screen");
        else zone.explain("this PC cannot take screenshots");
    }

    /** SHOT : la capture de l'écran choisi seulement, dans la visionneuse. */
    private void shoot() {
        if (chosen == null) return;
        Catalogue catalogue = Session.catalogue();
        Catalogue.Command def = catalogue == null ? null : catalogue.command(CommandIds.SCREENSHOT);
        Catalogue.Parameter param = def == null ? null : def.parameter(Catalogue.Parameter.SCREENS);
        JSONObject params = new JSONObject();
        try {
            if (param != null) params.put(param.name, String.valueOf(chosen.optInt("number")));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        zone.setBusy(true);
        zone.say("> capturing screen " + chosen.optInt("number"), false);
        Runner.run(this, agent.id, CommandIds.SCREENSHOT, params, (Command command, ApiException error) -> {
            zone.setBusy(false);
            if (error != null && handleRevoked(error)) return;
            if (command == null || command.isFailed() || !(command.result instanceof JSONObject)) {
                Sfx.failure(this);
                zone.say("> failed · " + Runner.why(command, error), true);
                return;
            }
            JSONObject result = (JSONObject) command.result;
            byte[] bytes = Base64.decode(result.optString("data"), Base64.DEFAULT);
            Bitmap image = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            zone.say("", false);
            if (image != null) showImage(image, result.optString("mime", "image/png"));
        });
    }

    /** Les écrans en rectangles, à l'échelle, centrés ; le choisi est plein. */
    private final class ScreenMap extends View {
        private static final float LINE_DP = 2;
        private static final float NUMBER_DP = 30;
        private static final float SIZE_DP = 10;
        /** Un petit écart entre deux écrans collés, pour les distinguer. */
        private static final float GAP_DP = 3;

        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint();
        private final Paint number = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint size = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final List<RectF> boxes = new ArrayList<>();

        ScreenMap(Context context) {
            super(context);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(Pixels.dp(context, LINE_DP));
            number.setTypeface(Ui.pixel(context));
            number.setTextSize(Pixels.dp(context, NUMBER_DP));
            number.setTextAlign(Paint.Align.CENTER);
            size.setTypeface(Ui.mono(context));
            size.setTextSize(Pixels.dp(context, SIZE_DP));
            size.setTextAlign(Paint.Align.CENTER);
            setContentDescription("Screens of the PC, tap one to see it");
        }

        @Override
        protected void onDraw(Canvas canvas) {
            boxes.clear();
            if (screens.isEmpty()) return;
            float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
            for (JSONObject s : screens) {
                minX = Math.min(minX, s.optInt("x"));
                minY = Math.min(minY, s.optInt("y"));
                maxX = Math.max(maxX, s.optInt("x") + s.optInt("width"));
                maxY = Math.max(maxY, s.optInt("y") + s.optInt("height"));
            }
            float scale = Math.min(getWidth() / (maxX - minX), getHeight() / (maxY - minY));
            float ox = (getWidth() - (maxX - minX) * scale) / 2f;
            float oy = (getHeight() - (maxY - minY) * scale) / 2f;
            float gap = Pixels.dp(getContext(), GAP_DP);
            for (JSONObject s : screens) {
                RectF box = new RectF(ox + (s.optInt("x") - minX) * scale + gap, oy + (s.optInt("y") - minY) * scale + gap,
                        ox + (s.optInt("x") + s.optInt("width") - minX) * scale - gap, oy + (s.optInt("y") + s.optInt("height") - minY) * scale - gap);
                boxes.add(box);
                boolean picked = s == chosen;
                if (picked) {
                    fill.setColor(Palette.CRAIE);
                    canvas.drawRect(box, fill);
                }
                line.setColor(Palette.CRAIE);
                canvas.drawRect(box, line);
                number.setColor(picked ? Palette.NOIR : Palette.CRAIE);
                size.setColor(picked ? Palette.NOIR : Palette.BRUME);
                canvas.drawText(String.valueOf(s.optInt("number")), box.centerX(), box.centerY(), number);
                canvas.drawText(s.optInt("width") + "×" + s.optInt("height"), box.centerX(), box.centerY() + size.getTextSize() * 2, size);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (event.getActionMasked() != MotionEvent.ACTION_UP) return true;
            for (int i = 0; i < boxes.size() && i < screens.size(); i++) {
                if (boxes.get(i).contains(event.getX(), event.getY())) {
                    Sfx.select(ScreensActivity.this);
                    choose(screens.get(i));
                    return true;
                }
            }
            return true;
        }
    }
}
