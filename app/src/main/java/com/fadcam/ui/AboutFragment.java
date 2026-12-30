package com.fadcam.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.Html;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.content.ContextCompat;

import com.fadcam.BuildConfig;
import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.dialogkit.JoyDialogBuilder;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.StudioDialog;
import com.fadcam.ui.size.ContentColumn;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

import cc.joycreator.updates.UpdateAnswer;
import cc.joycreator.updates.UpdateSheet;
import cc.joycreator.updates.Updates;

/** Classic About: what this is and which version, a look for a newer one, the source, privacy, and whose work it stands on. */
public class AboutFragment extends BaseFragment implements ContentColumn.Page {
    private static final String SOURCE = "https://github.com/JoyRaptor/JoyCreator";
    /** Owed under the GPL, and the one place it is said (tasks/DESIGN_JOY_CREATOR.md, part 6). */
    private static final String CREDIT = "Based on FadCam by FadSec Lab", THEIRS = "FadSec Lab", THEIR_PAGE = "https://github.com/fadsec-lab";
    private static final int OPENS_MS = 300, GOES_UP_MS = 400;

    private AlertDialog waiting;

    @Override public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle saved) {
        View v = inflater.inflate(R.layout.fragment_about, parent, false);
        int accent = accent(), ink = ContextCompat.getColor(requireContext(), R.color.s_ink);
        View back = v.findViewById(R.id.back_button);
        TooltipCompat.setTooltipText(back, getString(R.string.back));
        back.setOnClickListener(b -> OverlayNavUtil.dismiss(requireActivity()));
        top(v, accent, ink);
        buttons(v, ink);
        privacy(v, accent, ink);
        end(v, accent, ink);
        return v;
    }

    private void top(View v, int accent, int ink) {
        ((ImageView) v.findViewById(R.id.app_icon)).setImageResource(R.mipmap.ic_launcher);
        text(v, R.id.app_name, getString(R.string.app_name), accent);
        PackageInfo me = me();
        text(v, R.id.app_version, me == null ? "" : getString(R.string.version_format, me.versionName) + " (" + me.versionCode + ")\n" + me.packageName, ink);
        String about = getString(R.string.app_description).replace("#cfbafd", hex(accent));       // the words' own highlight
        text(v, R.id.app_description, Html.fromHtml(about, Html.FROM_HTML_MODE_LEGACY), ink);
        card(v, R.id.fadsec_info_card);
        ((TextView) v.findViewById(R.id.fadsec_info_text)).setTextColor(ink);
    }

    private void buttons(View v, int ink) {
        MaterialButton newer = button(v, R.id.check_updates_button, ink, theme(R.attr.colorButton));
        newer.setOnClickListener(b -> lookForNewer());
        if (BuildConfig.PLAY_BUILD) newer.setVisibility(View.GONE);         // Play brings its own
        MaterialButton source = button(v, R.id.source_code_button, ink, ContextCompat.getColor(requireContext(), R.color.gray));
        source.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(requireContext(), R.color.gray_button_filled)));
        source.setOnClickListener(b -> open(SOURCE));
        TextView mail = v.findViewById(R.id.email_text);
        mail.setTextColor(ink);
        mail.setOnClickListener(b -> go(new Intent(Intent.ACTION_SENDTO, Uri.parse(AboutContent.mailto(AboutContent.CONTACT_EMAIL)))
                .putExtra(Intent.EXTRA_SUBJECT, getString(R.string.about_fadcam_feedback)), R.string.no_mail_app));
        if (!AboutContent.hasContact()) {                                    // no address of ours yet
            mail.setVisibility(View.GONE);
            v.findViewById(R.id.contact_heading).setVisibility(View.GONE);
        }
    }

    private void end(View v, int accent, int ink) {
        ViewGroup page = (ViewGroup) ((ViewGroup) v.findViewById(R.id.scroll_view)).getChildAt(0);
        String rights = getString(R.string.copyright_info);
        for (int i = 0; i < page.getChildCount(); i++) {                     // that line has no id
            View line = page.getChildAt(i);
            if (line instanceof TextView && ((TextView) line).getText().toString().contains(rights)) ((TextView) line).setTextColor(accent);
        }
        SpannableString credit = new SpannableString(CREDIT);
        int from = CREDIT.indexOf(THEIRS), to = from + THEIRS.length(), red = ContextCompat.getColor(requireContext(), R.color.s_danger);
        credit.setSpan(new StyleSpan(Typeface.BOLD), from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        credit.setSpan(new ClickableSpan() {
            @Override public void onClick(@NonNull View words) { open(THEIR_PAGE); }

            @Override public void updateDrawState(@NonNull TextPaint ink) { ink.setColor(red); }
        }, from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text(v, R.id.tvAboutFooter, credit, ink);
        ((TextView) v.findViewById(R.id.tvAboutFooter)).setMovementMethod(LinkMovementMethod.getInstance());
    }

    // ---- privacy: questions and answers behind a line that opens

    private void privacy(View v, int accent, int ink) {
        MaterialCardView card = card(v, R.id.privacy_info_card);
        ((TextView) v.findViewById(R.id.privacy_info_title)).setTextColor(accent);
        ImageView arrow = v.findViewById(R.id.expand_icon);
        arrow.setColorFilter(accent);
        String[] asked = getResources().getStringArray(R.array.questions_array), answers = getResources().getStringArray(R.array.answers_array);
        StringBuilder all = new StringBuilder();
        for (int i = 0; i < asked.length; i++) {
            all.append("<b><font color='#FFFFFF'>").append(asked[i]).append("</font></b><br><font color='").append(hex(accent)).append("'>")
                    .append(answers[i]).append("</font><br><br>");
        }
        text(v, R.id.privacy_info_content, Html.fromHtml(all.toString(), Html.FROM_HTML_MODE_LEGACY), ink);
        TextView words = v.findViewById(R.id.privacy_info_content);
        ScrollView page = v.findViewById(R.id.scroll_view);
        v.findViewById(R.id.privacy_info_header).setOnClickListener(h -> {
            boolean open = words.getVisibility() != View.VISIBLE;
            unfold(words, open);
            ObjectAnimator.ofFloat(arrow, View.ROTATION, open ? 0 : 180, open ? 180 : 0).setDuration(OPENS_MS).start();
            if (open) page.postDelayed(() -> ObjectAnimator.ofInt(page, "scrollY", page.getScrollY(), card.getTop()).setDuration(GOES_UP_MS).start(), GOES_UP_MS);
        });
    }

    private static void unfold(TextView words, boolean open) {
        ViewGroup in = (ViewGroup) words.getParent();
        words.setVisibility(View.VISIBLE);
        words.measure(View.MeasureSpec.makeMeasureSpec(in.getWidth() - in.getPaddingLeft() - in.getPaddingRight(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.UNSPECIFIED);
        ValueAnimator a = open ? ValueAnimator.ofInt(0, words.getMeasuredHeight()) : ValueAnimator.ofInt(words.getHeight(), 0);
        a.addUpdateListener(now -> height(words, (int) now.getAnimatedValue()));
        a.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator done) {
                if (!open) words.setVisibility(View.GONE);
                height(words, ViewGroup.LayoutParams.WRAP_CONTENT);          // so a turned phone or bigger letters still fit
            }
        });
        a.setDuration(OPENS_MS).start();
    }

    private static void height(View v, int h) {
        v.getLayoutParams().height = h;
        v.requestLayout();
    }

    // ---- a newer version

    private void lookForNewer() {
        waiting = StudioDialog.builder(requireContext()).kind(DialogKind.WORKING).setView(words(getString(R.string.up_to_date_loading)))
                .setCancelable(false).create();
        waiting.show();
        PackageInfo me = me();
        String mine = me == null ? "N/A" : me.versionName;
        new Thread(() -> {
            UpdateAnswer found = null;
            try {
                found = Updates.check(mine);
            } catch (RuntimeException e) {
                FLog.w("AboutFragment", "The look for a newer version failed", e);
            }
            UpdateAnswer answer = found;
            View v = getView();
            if (v != null) v.post(() -> tell(answer));
        }, "AboutNewer").start();
    }

    private void tell(@Nullable UpdateAnswer found) {
        if (waiting != null) waiting.dismiss();
        waiting = null;
        if (!isAdded() || isStateSaved()) return;                            // the page was left meanwhile
        if (found == null || found.failed) {
            StudioDialog.builder(requireContext()).kind(DialogKind.ERROR).setTitle(R.string.about_dialog_error).setMessage(R.string.about_update_failed)
                    .setPositiveButton(R.string.about_dialog_ok, null).show();
        } else if (found.hasStable) {
            UpdateSheet.stable(found.stableVersion, found.stableUrl).show(getParentFragmentManager(), "UpdateAvailableBottomSheet");
        } else {
            String beta = found.hasBeta ? getString(R.string.about_beta_available, found.betaVersion) : "";
            JoyDialogBuilder d = StudioDialog.builder(requireContext()).kind(DialogKind.RESULT);
            d.setTitle(R.string.up_to_date).setView(words(getString(R.string.up_to_date_description) + beta)).setPositiveButton(R.string.about_dialog_ok, null);
            if (found.hasBeta && found.betaUrl != null && !found.betaUrl.isEmpty()) {
                d.setNeutralButton(R.string.about_get_beta, (x, which) -> open(found.betaUrl));
            }
            d.show();
        }
    }

    @Override public void onDestroyView() {
        if (waiting != null) waiting.dismiss();
        waiting = null;
        super.onDestroyView();
    }

    private TextView words(String s) {
        TextView t = new TextView(requireContext());
        t.setText(s);
        t.setTextColor(Color.WHITE);
        t.setTextSize(16);
        t.setPadding(48, 32, 48, 32);
        return t;
    }

    // ----

    @Nullable private PackageInfo me() {
        try {
            return requireContext().getPackageManager().getPackageInfo(requireContext().getPackageName(), 0);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    private void open(String page) { go(new Intent(Intent.ACTION_VIEW, Uri.parse(page)), R.string.aboutjoy_no_browser); }

    /** A phone without an app for it says {@code none} instead of stopping. */
    private void go(Intent to, int none) {
        try {
            startActivity(to);
        } catch (ActivityNotFoundException e) {
            JoyToast.warn(requireContext(), none, JoyToast.LENGTH_LONG).show();
        }
    }

    private static void text(View v, int id, CharSequence words, int colour) {
        TextView t = v.findViewById(id);
        t.setText(words);
        t.setTextColor(colour);
    }

    private MaterialCardView card(View v, int id) {
        MaterialCardView c = v.findViewById(id);
        c.setCardBackgroundColor(theme(R.attr.colorDialog));
        c.setStrokeColor(theme(R.attr.colorButton));
        return c;
    }

    private static MaterialButton button(View v, int id, int ink, int edge) {
        MaterialButton b = v.findViewById(id);
        b.setTextColor(ink);
        b.setIconTint(ColorStateList.valueOf(ink));
        b.setStrokeColor(ColorStateList.valueOf(edge));
        return b;
    }

    /** The theme's button colour, but white on Faded Night, whose buttons are nearly black. */
    private int accent() {
        String theme = SharedPreferencesManager.getInstance(requireContext()).sharedPreferences.getString(Constants.PREF_APP_THEME, Constants.DEFAULT_APP_THEME);
        return "Faded Night".equals(theme) ? Color.WHITE : theme(R.attr.colorButton);
    }

    private static String hex(int colour) { return String.format("#%06X", 0xFFFFFF & colour); }

    private int theme(int attr) {
        TypedValue v = new TypedValue();
        requireContext().getTheme().resolveAttribute(attr, v, true);
        return v.data;
    }
}
