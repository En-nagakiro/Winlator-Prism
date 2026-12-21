package com.winlator.cmod.ui.theme;

import android.content.Context;
import android.content.res.ColorStateList;
import android.database.DataSetObserver;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.SpinnerAdapter;
import android.widget.Switch;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.widget.ImageViewCompat;
import androidx.core.widget.TextViewCompat;
import androidx.preference.PreferenceManager;

import com.winlator.cmod.R;
import com.winlator.cmod.ui.FpsLimiterControl;

public class IngameSidebarThemeLayout extends FrameLayout {
    private int background;
    private int surfaceVariant;
    private int onSurface;
    private int onSurfaceVariant;
    private int primary;
    private int primaryContainer;
    private boolean floatingTransparent;

    public void enableFloatingTransparentSurface() {
        floatingTransparent = true;
        setBackground(null);
        setBackgroundColor(Color.TRANSPARENT);
    }

    public IngameSidebarThemeLayout(Context context) {
        super(context);
        applyChosenTheme(context);
    }

    public IngameSidebarThemeLayout(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        applyChosenTheme(context);
    }

    public IngameSidebarThemeLayout(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        applyChosenTheme(context);
    }

    static int resolveOverlayStyle(@Nullable String theme, boolean systemNight) {
        if (theme == null || "auto".equals(theme)) {
            return systemNight
                    ? R.style.IngameSidebarTheme_TitaniumDark
                    : R.style.IngameSidebarTheme_TitaniumLight;
        }
        if ("titanium_light".equals(theme)) return R.style.IngameSidebarTheme_TitaniumLight;
        if ("titanium_dark".equals(theme)) return R.style.IngameSidebarTheme_TitaniumDark;
        if ("white".equals(theme)) return R.style.IngameSidebarTheme_White;
        if ("black".equals(theme)) return R.style.IngameSidebarTheme_Black;
        if ("amoled".equals(theme)) return R.style.IngameSidebarTheme_Amoled;
        if ("blue".equals(theme)) return R.style.IngameSidebarTheme_Blue;
        if ("red".equals(theme)) return R.style.IngameSidebarTheme_Red;
        if ("purple".equals(theme)) return R.style.IngameSidebarTheme_Purple;
        return R.style.IngameSidebarTheme_TitaniumDark;
    }

    private static void applyChosenTheme(Context context) {
        String theme = PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
                .getString("winlator_ui_theme", "auto");
        int nightFlags = context.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        boolean systemNight = (nightFlags == android.content.res.Configuration.UI_MODE_NIGHT_YES);
        context.getTheme().applyStyle(resolveOverlayStyle(theme, systemNight), true);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        readPalette();
        if (!floatingTransparent) setBackgroundColor(background);

        if (getChildCount() > 1 && getChildAt(1) instanceof ViewGroup) {
            ViewGroup legacyRoot = (ViewGroup) getChildAt(1);
            if (legacyRoot.getChildCount() >= 3) {
                legacyRoot.getChildAt(0).setVisibility(View.GONE);
                legacyRoot.getChildAt(1).setVisibility(View.GONE);
                legacyRoot.setPaddingRelative(dp(64), legacyRoot.getPaddingTop(),
                        legacyRoot.getPaddingEnd(), legacyRoot.getPaddingBottom());
            }
        }

        replaceLegacyFpsLimiter();
        applyCompactPremiumLayout();
        normalizeLegacyTree(this);
        forceKnownLegacyIconTints();
        fitMetricText();

        post(() -> {
            normalizeLegacyTree(this);
            forceKnownLegacyIconTints();
        });
        postDelayed(() -> {
            normalizeLegacyTree(this);
            forceKnownLegacyIconTints();
            wrapLegacySpinnerAdapters(this);
        }, 500);
    }

    private void replaceLegacyFpsLimiter() {
        View oldSpinner = findViewById(R.id.SPNativeFPS);
        if (oldSpinner == null) return;
        if (!(oldSpinner.getParent() instanceof ViewGroup)) return;

        ViewGroup oldRow = (ViewGroup) oldSpinner.getParent();
        if (!(oldRow.getParent() instanceof ViewGroup)) return;
        ViewGroup oldHolder = (ViewGroup) oldRow.getParent();
        int oldIndex = oldHolder.indexOfChild(oldRow);
        int oldTopMargin = 0;
        ViewGroup.LayoutParams oldParams = oldRow.getLayoutParams();
        if (oldParams instanceof ViewGroup.MarginLayoutParams) {
            oldTopMargin = ((ViewGroup.MarginLayoutParams) oldParams).topMargin;
        }
        oldHolder.removeView(oldRow);

        FpsLimiterControl control = new FpsLimiterControl(getContext());
        control.setId(R.id.fps_limiter_control);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);

        // The FPS limiter now lives in the third rail tab (Screen / 设置栏), not in Rendering.
        ViewGroup screenContent = findPanelContent(R.id.LLSubScreen);
        if (screenContent != null) {
            int index = screenContent.getChildCount() > 0 ? 1 : 0;
            screenContent.addView(control, Math.min(index, screenContent.getChildCount()), params);
        } else {
            params.topMargin = oldTopMargin;
            oldHolder.addView(control, Math.max(0, oldIndex), params);
        }
    }

    private ViewGroup findPanelContent(int panelId) {
        View panel = findViewById(panelId);
        if (!(panel instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) panel;
        if (group.getChildCount() == 0) return null;
        View child = group.getChildAt(0);
        return child instanceof ViewGroup ? (ViewGroup) child : null;
    }

    private void applyCompactPremiumLayout() {
        Context ctx = getContext();
        View imageQuality = findViewById(R.id.LLStandardOptions);
        insertSectionLabelBefore(imageQuality, ctx.getString(R.string.prism_sb_image_quality));
        flattenSection(imageQuality);

        View frameGen = findViewById(R.id.LLFrameGenOptions);
        flattenSection(frameGen);

        View savePreset = findViewById(R.id.BTSaveGraphicsPreset);
        if (savePreset != null) savePreset.setVisibility(View.GONE);

        View hudStyle = findViewById(R.id.LLHudStyleRow);
        if (hudStyle != null && hudStyle.getParent() instanceof LinearLayout) {
            LinearLayout hudParent = (LinearLayout) hudStyle.getParent();
            int styleIndex = hudParent.indexOfChild(hudStyle);
            View enableHud = previousContentChild(hudParent, styleIndex);
            insertSectionLabelBefore(enableHud, ctx.getString(R.string.prism_sb_general));
            insertSectionLabelBefore(hudStyle, ctx.getString(R.string.prism_sb_appearance));

            flattenSection(enableHud);
            flattenSection(hudStyle);

            TextView resetText = findTextView(this, ctx.getString(R.string.sidebar_reset_hud));
            if (resetText == null) resetText = findTextView(this, "Reset HUD");
            View resetRow = directChildUnder(hudParent, resetText);
            insertSectionLabelBefore(resetRow, ctx.getString(R.string.prism_sb_actions));
            compactActionRow(resetRow);
        }
    }

    private void flattenSection(View view) {
        if (view == null) return;
        view.setBackground(null);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            group.setPadding(0, group.getPaddingTop() > 0 ? dp(2) : 0,
                    0, group.getPaddingBottom() > 0 ? dp(2) : 0);
        }
    }

    private View previousContentChild(LinearLayout parent, int beforeIndex) {
        for (int i = beforeIndex - 1; i >= 0; i--) {
            View child = parent.getChildAt(i);
            if (child.getVisibility() != GONE) return child;
        }
        return null;
    }

    private void insertSectionLabelBefore(View target, String label) {
        if (target == null || !(target.getParent() instanceof LinearLayout)) return;
        LinearLayout parent = (LinearLayout) target.getParent();
        int index = parent.indexOfChild(target);
        if (index < 0) return;

        if (index > 0) {
            Object tag = parent.getChildAt(index - 1).getTag();
            if (("winz-section-" + label).equals(tag)) return;
        }

        TextView section = new TextView(getContext());
        section.setTag("winz-section-" + label);
        section.setText(label);
        section.setTextColor(onSurfaceVariant);
        section.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        section.setTypeface(Typeface.DEFAULT, Typeface.NORMAL);
        section.setLetterSpacing(0.08f);
        section.setAllCaps(false);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(18);
        params.bottomMargin = dp(8);
        parent.addView(section, index, params);

        ViewGroup.LayoutParams targetParams = target.getLayoutParams();
        if (targetParams instanceof ViewGroup.MarginLayoutParams) {
            ((ViewGroup.MarginLayoutParams) targetParams).topMargin = 0;
            target.setLayoutParams(targetParams);
        }
    }

    private void compactActionRow(View row) {
        if (row instanceof LinearLayout) {
            LinearLayout layout = (LinearLayout) row;
            layout.setGravity(Gravity.CENTER_VERTICAL);
            layout.setPadding(dp(16), layout.getPaddingTop(), dp(16), layout.getPaddingBottom());
        }
    }

    private TextView findTextView(View view, String text) {
        if (view instanceof TextView && text.contentEquals(((TextView) view).getText())) {
            return (TextView) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = findTextView(group.getChildAt(i), text);
                if (found != null) return found;
            }
        }
        return null;
    }

    private View directChildUnder(ViewGroup ancestor, View descendant) {
        if (ancestor == null || descendant == null) return null;
        View current = descendant;
        while (current != null && current.getParent() instanceof View) {
            if (current.getParent() == ancestor) return current;
            current = (View) current.getParent();
        }
        return null;
    }

    private void readPalette() {
        background = resolveColor(R.attr.ingameSidebarBackground, Color.BLACK);
        surfaceVariant = resolveColor(R.attr.ingameSidebarSurfaceVariant, Color.rgb(28, 29, 35));
        onSurface = resolveColor(R.attr.ingameSidebarOnSurface, Color.WHITE);
        onSurfaceVariant = resolveColor(R.attr.ingameSidebarOnSurfaceVariant, Color.LTGRAY);
        primary = resolveColor(R.attr.ingameSidebarPrimary, Color.WHITE);
        primaryContainer = resolveColor(R.attr.ingameSidebarPrimaryContainer, surfaceVariant);
    }

    private int resolveColor(int attr, int fallback) {
        TypedValue value = new TypedValue();
        if (getContext().getTheme().resolveAttribute(attr, value, true)) return value.data;
        return fallback;
    }

    private void normalizeLegacyTree(View view) {
        if (view == this && floatingTransparent) {
            setBackground(null);
            return;
        }
        Drawable drawable = view.getBackground();
        if (drawable instanceof ColorDrawable) {
            int color = ((ColorDrawable) drawable).getColor();
            if (color == Color.BLACK || color == Color.rgb(3, 8, 13)) {
                view.setBackgroundColor(background);
            } else if (color == Color.rgb(14, 34, 49) || color == Color.rgb(15, 45, 66)) {
                view.setBackgroundColor(surfaceVariant);
            }
        }

        if (view instanceof TextView) {
            TextView text = (TextView) view;
            int current = text.getCurrentTextColor();
            if (current == Color.WHITE || current == Color.rgb(238, 247, 255)) {
                text.setTextColor(onSurface);
            } else if (isLegacyBlue(current) || current == 0xFFD4BA8B) {
                text.setTextColor(primary);
            } else if (current == Color.rgb(221, 246, 255)) {
                text.setTextColor(onSurfaceVariant);
            }
        }

        if (view instanceof ImageView) {
            ImageView image = (ImageView) view;
            ColorStateList tint = ImageViewCompat.getImageTintList(image);
            if (tint != null) {
                int current = tint.getDefaultColor();
                if (isLegacyBlue(current)) {
                    ImageViewCompat.setImageTintList(image, ColorStateList.valueOf(primary));
                } else if (current == Color.rgb(221, 246, 255)
                        || current == Color.rgb(238, 247, 255)) {
                    ImageViewCompat.setImageTintList(image, ColorStateList.valueOf(onSurface));
                }
            }
        }

        if (view instanceof Switch) {
            Switch toggle = (Switch) view;
            int[][] states = new int[][] {
                    new int[] { android.R.attr.state_checked },
                    new int[] { }
            };
            toggle.setThumbTintList(new ColorStateList(states,
                    new int[] { primary, onSurfaceVariant }));
            toggle.setTrackTintList(new ColorStateList(states,
                    new int[] { primaryContainer, surfaceVariant }));
        }

        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                normalizeLegacyTree(group.getChildAt(i));
            }
        }
    }

    private void forceKnownLegacyIconTints() {
        ImageView inputSettings = findViewById(R.id.BTInputControlsSettings);
        if (inputSettings != null) {
            ImageViewCompat.setImageTintList(inputSettings, ColorStateList.valueOf(primary));
        }
    }

    private void wrapLegacySpinnerAdapters(View view) {
        if (view instanceof Spinner) {
            Spinner spinner = (Spinner) view;
            SpinnerAdapter adapter = spinner.getAdapter();
            if (adapter != null && !(adapter instanceof ThemeSpinnerAdapter)) {
                int selected = spinner.getSelectedItemPosition();
                spinner.setAdapter(new ThemeSpinnerAdapter(adapter));
                if (selected >= 0 && selected < spinner.getCount()) spinner.setSelection(selected, false);
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) wrapLegacySpinnerAdapters(group.getChildAt(i));
        }
    }

    private View themeSpinnerView(View view, boolean dropdown) {
        if (view instanceof TextView) {
            TextView text = (TextView) view;
            text.setTextColor(onSurface);
            text.setSingleLine(true);
            text.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
            if (dropdown) {
                text.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                text.setBackgroundColor(surfaceVariant);
            }
        } else {
            normalizeLegacyTree(view);
            if (dropdown && view.getBackground() instanceof ColorDrawable) {
                view.setBackgroundColor(surfaceVariant);
            }
        }
        return view;
    }

    private final class ThemeSpinnerAdapter implements SpinnerAdapter {
        private final SpinnerAdapter delegate;

        private ThemeSpinnerAdapter(SpinnerAdapter delegate) {
            this.delegate = delegate;
        }

        @Override public int getCount() { return delegate.getCount(); }
        @Override public Object getItem(int position) { return delegate.getItem(position); }
        @Override public long getItemId(int position) { return delegate.getItemId(position); }
        @Override public boolean hasStableIds() { return delegate.hasStableIds(); }
        @Override public int getItemViewType(int position) { return delegate.getItemViewType(position); }
        @Override public int getViewTypeCount() { return delegate.getViewTypeCount(); }
        @Override public boolean isEmpty() { return delegate.isEmpty(); }
        @Override public void registerDataSetObserver(DataSetObserver observer) { delegate.registerDataSetObserver(observer); }
        @Override public void unregisterDataSetObserver(DataSetObserver observer) { delegate.unregisterDataSetObserver(observer); }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            return themeSpinnerView(delegate.getView(position, convertView, parent), false);
        }

        @Override
        public View getDropDownView(int position, View convertView, ViewGroup parent) {
            return themeSpinnerView(delegate.getDropDownView(position, convertView, parent), true);
        }
    }

    private boolean isLegacyBlue(int color) {
        return color == Color.rgb(0, 85, 255)
                || color == Color.rgb(0, 102, 255)
                || color == Color.rgb(2, 136, 209)
                || color == Color.rgb(64, 196, 255)
                || color == Color.rgb(143, 216, 255)
                || color == Color.rgb(130, 184, 255);
    }

    private void fitMetricText() {
        TextView cpu = findViewById(R.id.TVCPUInfoCompact);
        if (cpu != null) {
            cpu.setSingleLine(true);
            cpu.setTextColor(primary);
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                    cpu, 14, 24, 1, TypedValue.COMPLEX_UNIT_SP);
        }

        TextView memory = findViewById(R.id.TVMemoryInfo);
        if (memory != null) {
            memory.setSingleLine(true);
            memory.setEllipsize(null);
            memory.setTextColor(primary);
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                    memory, 10, 18, 1, TypedValue.COMPLEX_UNIT_SP);
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
