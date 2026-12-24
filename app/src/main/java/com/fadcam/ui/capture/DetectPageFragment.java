package com.fadcam.ui.capture;

import android.content.Context;
import android.view.View;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.forensics.ui.ForensicIntelligenceFragment;
import com.fadcam.motion.domain.detector.EfficientDetLite1Detector.DetectionResult;
import com.fadcam.ui.DigitalForensicsSettingsFragment;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.livepage.LivePage.Body;
import com.fadcam.ui.livepage.LivePage.Choice;

import java.util.Arrays;
import java.util.List;

/** "Smart Detection": names on who and what the camera sees right now, and what a take remembers of it (FR1-detect). */
public final class DetectPageFragment extends ScenePage {
    private static final List<String> WHICH = Arrays.asList("both", "people", "objects");

    @Override int title() {
        return R.string.settingshub_smart_detection;
    }

    @Override int id() {
        return R.id.detect_page;
    }

    @Override boolean names() {
        return true;
    }

    @Override CharSequence words(@NonNull SceneWatch.Scene s) {
        if (Boolean.FALSE.equals(s.knows)) return getString(R.string.detect_page_cannot);
        StringBuilder all = new StringBuilder();
        for (DetectionResult d : s.things) {
            if (d.confidence >= SeenView.SURE) all.append(all.length() == 0 ? "" : ", ").append(d.className);
        }
        return all.length() == 0 ? getString(R.string.detect_page_nobody) : getString(R.string.detect_page_sees, all);
    }

    @Override void choices(@NonNull Context c) {
        page.row(Choice.tick("motion_photos_on", getString(R.string.detect_page_motion), () -> about(R.string.detect_page_motion_hint),
                this::waits, this::waits).id(R.id.detect_page_motion));
        page.row(Choice.tick("history", getString(R.string.detect_page_list), getString(R.string.detect_page_list_hint),
                prefs::isDigitalForensicsEnabled, prefs::setDigitalForensicsEnabled).id(R.id.detect_page_list));
        page.row(Choice.tick("photo_library", getString(R.string.detect_page_pictures), getString(R.string.detect_page_pictures_hint),
                prefs::isDfEvidenceCollectionEnabled, prefs::setDfEvidenceCollectionEnabled).id(R.id.detect_page_pictures).cannot(this::off));
        page.row(new Choice("category", getString(R.string.detect_page_which), () -> kinds()[at()], this::which)
                .id(R.id.detect_page_which).cannot(this::off));
        page.row(Choice.tick("label", getString(R.string.detect_page_names), getString(R.string.detect_page_names_hint),
                prefs::isDfOverlayEnabled, prefs::setDfOverlayEnabled).id(R.id.detect_page_names));
        View found = SheetKit.pillButton(c, getString(R.string.detect_page_open), true,
                v -> OverlayNavUtil.show(requireActivity(), new ForensicIntelligenceFragment(), "ForensicIntelligenceFragment"));
        found.setId(R.id.detect_page_open);
        page.foot(found);
        page.foot(SheetKit.pillButton(c, getString(R.string.camera_page_old), false,
                v -> OverlayNavUtil.show(requireActivity(), new DigitalForensicsSettingsFragment(), "DigitalForensicsSettingsFragment")));
    }

    private CharSequence off() {
        return prefs.isDigitalForensicsEnabled() ? null : getString(R.string.detect_page_needs);
    }

    private String[] kinds() {
        return new String[]{getString(R.string.detect_page_which_both), getString(R.string.detect_page_which_people), getString(R.string.detect_page_which_things)};
    }

    private int at() {
        return Math.max(0, WHICH.indexOf(prefs.getDfCaptureScope()));
    }

    private void which(Body b) {
        b.chips(Arrays.asList(kinds()), at(), i -> prefs.setDfCaptureScope(WHICH.get(i)));
        b.say(getString(R.string.detect_page_which_hint));
    }
}
