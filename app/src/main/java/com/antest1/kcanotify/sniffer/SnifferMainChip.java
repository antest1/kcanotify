package com.antest1.kcanotify.sniffer;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.ColorFilter;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;

import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.content.ContextCompat;

import com.antest1.kcanotify.R;
import com.antest1.kcanotify.activity.SnifferStatusActivity;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

/**
 * The sniffer chip on the main screen: fine, waiting, service off or needs a look, and hidden
 * while the sniffer is off or in passive mode. Opens the sniffer status screen.
 */
public final class SnifferMainChip {
    public static final int HIDDEN = 0;
    public static final int OK = 1;
    public static final int WAITING = 2;
    public static final int PROBLEM = 3;
    // the sniffer is on and the service is off: gray, and red once the game app is online
    public static final int SERVICE_OFF = 4;
    public static final int SERVICE_OFF_PROBLEM = 5;

    private static final long PERIOD_MS = 1000;
    // below this the toggles and the chips share a short screen, as on a phone held sideways
    private static final int ROW_MIN_HEIGHT_DP = 480;

    private final Activity activity;
    private final Chip chip;
    /** The row under the toggles; null when the chip sits with the bottom chips. */
    private final View row;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::tick;
    private int shown = -1;

    public SnifferMainChip(Activity activity, Chip chip, View row, ChipGroup bottomChips) {
        this.activity = activity;
        this.chip = chip;
        if (activity.getResources().getConfiguration().screenHeightDp < ROW_MIN_HEIGHT_DP) {
            ((ViewGroup) chip.getParent()).removeView(chip);
            bottomChips.addView(chip, 0, new ChipGroup.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            row.setVisibility(View.GONE);
            this.row = null;
        } else {
            this.row = row;
        }
        chip.setOnClickListener(v -> activity.startActivity(new Intent(activity, SnifferStatusActivity.class)));
        show(HIDDEN);
    }

    /** While the main screen is visible. */
    public void start() {
        handler.removeCallbacks(tick);
        tick();
    }

    public void stop() {
        handler.removeCallbacks(tick);
    }

    private void tick() {
        show(stateOf(SnifferVerdict.of(KcaSnifferLog.get().snapshot(), SnifferEnv.read(activity))));
        handler.postDelayed(tick, PERIOD_MS);
    }

    public static int stateOf(SnifferVerdict v) {
        if (SnifferVerdict.OFF.equals(v.code) || SnifferVerdict.PASSIVE.equals(v.code)) return HIDDEN;
        boolean serviceOff = SnifferVerdict.SVC_OFF.equals(v.code);
        if (v.tone == SnifferVerdict.Tone.PROBLEM) return serviceOff ? SERVICE_OFF_PROBLEM : PROBLEM;
        if (serviceOff) return SERVICE_OFF;
        if (SnifferVerdict.OK.equals(v.code)) return OK;
        return WAITING;
    }

    private void show(int state) {
        if (state == shown) return;
        shown = state;
        int visibility = state == HIDDEN ? View.GONE : View.VISIBLE;
        chip.setVisibility(visibility);
        if (row != null) row.setVisibility(visibility);
        if (state == HIDDEN) return;

        boolean problem = state == PROBLEM || state == SERVICE_OFF_PROBLEM;
        int text, icon, back, fore;
        if (problem) {
            text = state == PROBLEM ? R.string.sniffer_chip_problem : R.string.sniffer_chip_service_off;
            icon = R.drawable.ic_du_error;
            back = R.color.snifferChipProblem;
            fore = R.color.snifferChipProblemText;
        } else if (state == OK) {
            text = R.string.sniffer_chip_ok;
            icon = R.drawable.ic_du_check_circle;
            back = R.color.snifferChipOk;
            fore = R.color.snifferChipOkText;
        } else if (state == SERVICE_OFF) {
            text = R.string.sniffer_chip_service_off;
            icon = R.drawable.ic_du_error;
            back = R.color.snifferChipWaiting;
            fore = R.color.snifferChipWaitingText;
        } else {
            text = R.string.sniffer_chip_waiting;
            icon = R.drawable.ic_sniffer_waiting;
            back = R.color.snifferChipWaiting;
            fore = R.color.snifferChipWaitingText;
        }
        int foreColor = ContextCompat.getColor(activity, fore);
        chip.setText(text);
        chip.setTextColor(foreColor);
        chip.setChipBackgroundColor(ColorStateList.valueOf(ContextCompat.getColor(activity, back)));
        Drawable iconDrawable = AppCompatResources.getDrawable(activity, icon);
        if (iconDrawable == null) return;
        // colored by a filter: the chip clears the tint of its icon (setChipIconTint(null) below)
        ColorFilter iconColor = new PorterDuffColorFilter(foreColor, PorterDuff.Mode.SRC_IN);
        if (problem) {
            // a small dot on the icon, like the update chip
            LayerDrawable badged = new LayerDrawable(new Drawable[]{iconDrawable, new GradientDrawable()});
            // mutated before the chip does it, as that copies the layers and loses their colors:
            // the layers are set up on the copies
            badged.mutate();
            badged.getDrawable(0).setColorFilter(iconColor);
            float density = activity.getResources().getDisplayMetrics().density;
            GradientDrawable dot = (GradientDrawable) badged.getDrawable(1);
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor(foreColor);
            dot.setStroke(Math.round(density), ContextCompat.getColor(activity, back));
            int size = Math.round(8 * density);
            badged.setLayerSize(1, size, size);
            badged.setLayerGravity(1, Gravity.TOP | Gravity.END);
            iconDrawable = badged;
        } else {
            iconDrawable = iconDrawable.mutate();
            iconDrawable.setColorFilter(iconColor);
        }
        // a chip tint would also cover the dot
        chip.setChipIconTint(null);
        chip.setChipIcon(iconDrawable);
    }
}
