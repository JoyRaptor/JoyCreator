package com.fadcam.ui.lobby;


import com.fadcam.ui.dialogkit.JoyToast;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;

import com.fadcam.ui.type.Type;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.HapticFeedbackConstants;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.StatFs;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;

import com.fadcam.FLog;
import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.ui.BaseFragment;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.data.VideoIndexRepository;
import cc.joycreator.takes.TakeFile;
import com.fadcam.ui.motion.Motion;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import com.fadcam.ui.faditor.Studio;

/**
 * THE LOBBY — Joy Creator's front door.
 *
 * <p>Design record 04 ("The Marquee"), built to JoyRaptor's own brainstorm of
 * 2026-09-17. The screen has two halves doing two different jobs:</p>
 *
 * <ul>
 *   <li><b>The top navigates by CATEGORY and is alive.</b> A wrap-around carousel of
 *       room titles — heavy white for the one you are on, thin grey for the rest — and
 *       a hero showing whatever that room last made.</li>
 *   <li><b>The bottom navigates by RECENCY, then never moves.</b> Recents, the New row,
 *       Joybot's one line, and a floor of quiet words for the rooms you visit rarely.</li>
 * </ul>
 *
 * <p><b>Why a carousel rather than tabs.</b> A new capability costs ONE WORD in
 * {@link #buildRooms()}. When the drawing engine lands it is a word on this row: no grid
 * to re-cut, no nav slot to argue about, no "where does it go". That is the cheapest way
 * to add a room to this app for the next five years, and it is the reason the marquee is
 * worth building instead of a bottom bar with six fixed icons.</p>
 *
 * <p><b>Colour discipline.</b> The hero's action button is the ONLY saturated control on
 * the screen. The New row is grey buttons with full-strength coloured glyphs — deliberately
 * NOT coloured buttons — so the accent stays an accent. Room gradients are JoyRaptor's final
 * mapping of 2026-09-17 and live in one table below, because he asked to be able to change
 * his mind later by feel rather than by argument.</p>
 *
 * <p><b>What this fragment does NOT do.</b> It does not replace any existing screen. Every
 * room it points at is an existing tab or activity, so the lobby is a router: reversible,
 * and it cannot lose a feature.</p>
 */
public class LobbyFragment extends BaseFragment implements com.fadcam.ui.faditor.ai.RoomChat.StepListener {

    // -- THE RAMP: ALIASES, NOT VALUES ---------------------------------------
    //
    // This block used to hold eight numbers of its own. I found four of them disagreeing
    // with Studio and aliased them away, and that was the wrong direction:
    //
    //     INK      #E4E4E7   Studio.INK had  #F2F2F5
    //     DIM      #A1A1AA                   #C9C9D3
    //     DIMMER   #71717A                   #8A8A94
    //     DIMMEST  #4B4B55                   #52525B
    //
    // The left column is right. It is record 04's ink / dim / dimmer / dimmest, and record
    // 06 declares the identical ramp three weeks later. What Studio held was record 06's
    // DRAWER ramp -- the brighter one that exists so text stays legible over a blown-out
    // outdoor frame -- promoted by mistake into the app's general ink. So the lobby had the
    // specified greys all along, and my tidy-up moved the front door off its own spec.
    //
    // Studio carries both ramps now and says which is which, so these four aliases resolve
    // to exactly the values this file started with. The short names stay because they read
    // well at the call sites; they are aliases, so there is nothing left here to drift.
    private static final int INK      = Studio.INK;
    private static final int DIM      = Studio.INK_DIM;
    private static final int DIMMER   = Studio.INK_FAINT;
    private static final int DIMMEST  = Studio.INK_OFF;
    private static final int PANEL    = Studio.PANEL;
    private static final int CTL      = Studio.RAISED;
    private static final int ON_LIGHT = Studio.ON_GO;

    private static final int WARN     = Studio.CAREFUL;

    /** MainActivity tab positions, named so the routing reads as English. */
    private static final int TAB_CAPTURE  = 0;
    private static final int TAB_LIBRARY  = 1;
    private static final int TAB_REMOTE   = 2;
    private static final int TAB_STUDIO   = 3;
    private static final int TAB_SETUP    = 4;
    private static final int TAB_FINDER   = 5;

    /**
     * Room ids. Code asks "is this the Sprite Lab?" by id, never by position, so reordering
     * {@link #buildRooms()} cannot silently repoint a chip, a hero or a route.
     */
    private static final int ROOM_STUDIO   = 0;
    private static final int ROOM_CAPTURE  = 1;
    private static final int ROOM_SPRITE   = 2;
    private static final int ROOM_AVATAR   = 3;
    private static final int ROOM_VIZ      = 4;
    private static final int ROOM_JOYBRUSH = 5;
    private static final int ROOM_TEXTLAB  = 6;
    /** The two panels of the page that are no room of their own. */
    private static final String PANEL_LIBRARY = "library", PANEL_PORTAL = "portal";

    /** Ink for the dark room gradients: pure white, studio_tokens.xml {@code s_on_room}. */
    private static int onRoom(@NonNull android.content.Context c) {
        return androidx.core.content.ContextCompat.getColor(c, R.color.s_on_room);
    }

    /**
     * One room on the marquee.
     *
     * <p>A room is a CATEGORY OF THING YOU MAKE, not a feature. That is why Capture is on
     * here beside Studio: a recording is something you made, and its hero is the viewfinder
     * rather than a picture of a camera.</p>
     */
    private static final class Room {
        /** Which room this is ({@link #ROOM_STUDIO}...), independent of where it sits on the dial. */
        final int id;
        final String title;
        final int gradA, gradB;
        /** Ink that reads on this room's gradient — black for light pairs, white for dark. */
        final int onGrad;
        final String tag;
        final String action;
        final String emptyCopy;
        /** Tab to route to, or -1 when the room opens an activity / has nowhere to go yet. */
        final int tab;
        /** The owner's picked room icon (ICON-1, studiokit {@code ic_room_*}): white art, tinted where shown. */
        @androidx.annotation.DrawableRes final int icon;

        Room(int id, String title, int gradA, int gradB, int onGrad, String tag,
             String action, String emptyCopy, int tab, @androidx.annotation.DrawableRes int icon) {
            this.id = id;
            this.title = title; this.gradA = gradA; this.gradB = gradB; this.onGrad = onGrad;
            this.tag = tag; this.action = action; this.emptyCopy = emptyCopy;
            this.tab = tab; this.icon = icon;
        }
    }

    private final List<Room> rooms = new ArrayList<>();
    private int active = 0;

    private ProjectStorage projectStorage;
    private List<ProjectStorage.ProjectSummary> projects = new ArrayList<>();

    private LinearLayout marquee, recentsRow, newRow, floorRow;
    @Nullable private android.widget.HorizontalScrollView marqueeScroll;
    private JoybotView joybot;
    private FrameLayout hero;
    private ImageView heroArt;
    /** The hero's quiet motion: a moving preview or a slow drift (owner, 11-13). */
    @Nullable private LobbyHeroMotion heroMotion;
    /** An overlay (Library, Settings, Trash...) covers the lobby: the hero holds still under it. */
    private final androidx.fragment.app.FragmentManager.OnBackStackChangedListener overlayWatch =
            this::onOverlays;
    private View heroWash, heroBar;
    private TextView heroTag, heroEmpty, heroName, heroSub, heroAction;
    /** The lobby as one page of panels (owner, 2027-01-01); null when the person keeps the lobby as it was. */
    @Nullable private com.fadcam.ui.lobby.comic.ComicPage comic;
    private TextView statIcon, statText, wordmark;
    private TextView libraryCount;
    private View hairline, hairlineFill;
    private View botLine;
    private TextView botLineText, botLineYes, botLineNo;
    private JoybotView botLineOrb;
    private Typeface iconFont;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private int statIndex = 0;
    private Runnable statTick;

    // ── lifecycle ───────────────────────────────────────────────────────────

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        // DR2-e: a downward swipe anywhere on the lobby opens the search palette.
        return com.fadcam.ui.nav.PullDown.wrap(inflater.inflate(R.layout.fragment_lobby, container, false), this::openPalette);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(v, savedInstanceState);
        // TAB-1 §K: two columns on a wide window (the same views, moved). Phones unchanged.
        final boolean panels = com.fadcam.ui.lobby.comic.ComicPrefs.on(requireContext());
        wideLobby = LobbyWide.wanted(requireContext());
        if (!panels) { if (wideLobby) LobbyWide.apply(v); else LobbyTight.watch(v); }

        iconFont = ResourcesCompat.getFont(requireContext(), R.font.materialicons);
        projectStorage = new ProjectStorage(requireContext());
        // Paint the first frame from the last read (if any), this run's or the last one's; onResume reads again off the main thread.
        rowSays = null;
        recall();
        if (lastProjects != null) projects = lastProjects;
        if (lastDrawings != null) drawings = lastDrawings;
        if (lastRecents != null) { recents = lastRecents; recentsComplete = true; }

        marquee    = v.findViewById(R.id.lobby_marquee);
        marqueeScroll = v.findViewById(R.id.lobby_marquee_scroll);
        recentsRow = v.findViewById(R.id.lobby_recents);
        newRow     = v.findViewById(R.id.lobby_new_row);
        floorRow   = v.findViewById(R.id.lobby_floor);
        hero       = v.findViewById(R.id.lobby_hero);
        // ── THE HERO'S SHARE ────────────────────────────────────────────────
        // The Marquee §01 draws it at 244 of 812 points. It was a LinearLayout weight, so
        // it absorbed every point the rest of the column did not use and landed at 39% on
        // this phone — nine points more than the drawing, taken out of the bottom third,
        // which is the part §02 exists to argue for. A weight cannot be capped, so the
        // proportion is set once the root knows its own height, which also holds it on a
        // screen of any shape.
        final View root = v;
        root.getViewTreeObserver().addOnPreDrawListener(
                new android.view.ViewTreeObserver.OnPreDrawListener() {
                    @Override public boolean onPreDraw() {
                        root.getViewTreeObserver().removeOnPreDrawListener(this);
                        int h = root.getHeight();
                        if (h > 0 && hero != null && comic == null) {
                            int grown = hero.getHeight();      // what the weight gave it
                            int lo = Math.round(h * HERO_SHARE);
                            int hi = Math.round(h * HERO_SHARE_MAX);
                            // DR2-d: on a wide window LobbyWide already gave the hero 16:9 of its column. The
                            // phone's floor (30% of the height) pushed a tall tablet's to nearly square; only the
                            // ceiling applies there, so a short window (a phone on its side) still fits the floor.
                            int want = wideLobby ? Math.min(hi, grown) : Math.max(lo, Math.min(hi, grown));
                            if (want != grown) {
                                ViewGroup.LayoutParams hp = hero.getLayoutParams();
                                if (hp instanceof LinearLayout.LayoutParams) {
                                    ((LinearLayout.LayoutParams) hp).weight = 0f;
                                }
                                hp.height = want;
                                hero.setLayoutParams(hp);
                                return false;      // laid out again before it is drawn: its first picture was the taller one, and then all under it jumped up
                            }
                        }
                        return true;
                    }
                });
        heroArt    = v.findViewById(R.id.lobby_hero_art);
        heroMotion = new LobbyHeroMotion(hero, heroArt);
        // The drift grows the picture past the box; nothing above clips, so it showed as a stripe over and under it.
        hero.setOutlineProvider(android.view.ViewOutlineProvider.BOUNDS);
        hero.setClipToOutline(true);
        // HERO-1: the rooms make their clips at the card's real pixel size, so remember it whenever it is laid out.
        heroArt.addOnLayoutChangeListener((hv, l, t, rr, b, ol, ot, or, ob) -> {
            if (rr - l != or - ol || b - t != ob - ot)
                com.fadcam.ui.lobby.hero.HeroPrefs.rememberCard(hv.getContext(), rr - l, b - t);
        });
        heroWash   = v.findViewById(R.id.lobby_hero_wash);
        heroBar    = v.findViewById(R.id.lobby_hero_bar);
        heroTag    = v.findViewById(R.id.lobby_hero_tag);
        heroEmpty  = v.findViewById(R.id.lobby_hero_empty);
        heroName   = v.findViewById(R.id.lobby_hero_name);
        heroSub    = v.findViewById(R.id.lobby_hero_sub);
        heroAction = v.findViewById(R.id.lobby_hero_action);
        buildExample();

        // ── HOW TO START SOMETHING NEW ──────────────────────────────────────
        // JoyRaptor: "it is unclear to the user how to start a NEW project if theres already
        // a history project being shown."
        //
        // He is right, and it was a hierarchy problem rather than a missing feature. The
        // New row has always been down past the recents, but the HERO — the largest thing on
        // the screen — offered only "Carry on". So the loudest thing the lobby said was
        // always "continue this", and a first-time user with one stray project could
        // reasonably conclude that was the only thing on offer.
        //
        // The fix is a second control in the same row, deliberately quiet: filled means
        // "the thing you probably came for", a bare label means "also available". One
        // saturated control per screen still holds, and the question now answers itself
        // without anyone scrolling to find out.
        View heroNew = v.findViewById(R.id.lobby_hero_new);
        // The biggest text left the project's name one letter beside the two buttons.
        com.fadcam.ui.WordFit.capAt(heroNew, 1.2f);
        com.fadcam.ui.WordFit.capAt(heroAction, 1.2f);
        com.fadcam.ui.WordFit.bigWhenItFits(heroName, 14f);
        com.fadcam.ui.WordFit.bigWhenItFits(heroSub, 9f);          // "Or try the demo project" is a door
        Type.display((TextView) heroNew, Type.SEMIBOLD);
        heroNew.setBackground(strokePill(Studio.alpha(Studio.INK, 0x33), dp(999)));
        Motion.press(heroNew);
        heroNew.setOnClickListener(b -> startNewInRoom());
        // CAP-OVL: the floating screen-recording overlay, beside New in the Capture room.
        View heroOverlay = v.findViewById(R.id.lobby_hero_overlay);
        Type.display((TextView) v.findViewById(R.id.lobby_hero_overlay_label), Type.SEMIBOLD);
        Motion.press(heroOverlay);
        heroOverlay.setOnClickListener(b -> toggleOverlay());
        View overlaySwitch = v.findViewById(R.id.lobby_overlay_switch);
        Motion.press(overlaySwitch);
        overlaySwitch.setOnClickListener(b -> toggleOverlay());
        // changed from Android's quick settings: the lobby never pauses under the shade, but it gets its window back
        overlaySwitch.getViewTreeObserver().addOnWindowFocusChangeListener(has -> {
            if (has && isAdded()) { paintOverlayPill(); paintOverlaySoon(); }
        });
        statIcon   = v.findViewById(R.id.lobby_stat_icon);
        statText   = v.findViewById(R.id.lobby_stat_text);
        com.fadcam.ui.WordFit.hideWhenCut(statText, v.findViewById(R.id.lobby_stat_icon));   // a small phone showed "0..."
        // SHELL-03 (11-13): the line looked tappable and did nothing. Every number it cycles
        // (free space, projects, recording time left) is about room, so it opens Space.
        View stat = v.findViewById(R.id.lobby_stat);
        if (stat != null) {
            com.fadcam.ui.faditor.SheetKit.label(stat, getString(R.string.hover_lobby_stat));
            // No room for it beside the wordmark (small screen): gone from sight, not a 4dp sliver nobody can read or hit.
            stat.addOnLayoutChangeListener((x, l, t, r, b, ol, ot, or, ob) -> {
                int want = r - l < dp(56) || comic != null && !statLow ? View.INVISIBLE : View.VISIBLE;
                if (x.getVisibility() != want) x.post(() -> x.setVisibility(want));
            });
            Motion.press(stat);
            stat.setOnClickListener(b -> {
                try {
                    startActivity(com.fadcam.joyfolder.studio.SpaceActivity.intent(requireContext()));
                } catch (Exception e) {
                    FLog.w("Lobby", "Space screen did not open", e);
                }
            });
        }
        wordmark   = v.findViewById(R.id.lobby_wordmark);
        libraryCount = v.findViewById(R.id.lobby_library_count);
        // Capitals as before ("12 ITEMS"), from the Library's own words for its count.
        libraryCount.setAllCaps(true);
        hairline    = v.findViewById(R.id.lobby_hairline);
        botLine     = v.findViewById(R.id.lobby_bot_line);
        botLineText = v.findViewById(R.id.lobby_bot_line_text);
        botLineYes  = v.findViewById(R.id.lobby_bot_line_yes);
        botLineNo   = v.findViewById(R.id.lobby_bot_line_no);
        botLineOrb  = v.findViewById(R.id.lobby_bot_line_orb);
        // Same character, same disc, smaller. He is the one speaking this line, so it
        // gets his face rather than a coloured dot standing in for one.
        botLineOrb.setOrb(Studio.ROOM_AVATAR, Studio.ORB_DEEP);
        botLineYes.setBackground(pill(INK, dp(999)));
        androidx.appcompat.widget.TooltipCompat.setTooltipText(botLineNo, getString(R.string.lobbyv2_dismiss));
        botLineNo.setOnClickListener(b -> {
            botDismissed = true;
            botLine.setVisibility(View.GONE);
        });

        // ── THE VOICE ───────────────────────────────────────────────────────────
        // Archivo, the face this screen was actually designed in, is now bundled.
        // What stood here before was Typeface.create("sans-serif-black"), which is
        // not a font request — it asks the OEM for whatever IT thinks black is, so
        // the lobby wore Samsung One on this phone and Roboto on a Pixel.
        //
        // The wordmark is the heaviest thing on the screen at 900 because it is the
        // one word that is never a control: you cannot press it, so it has to earn
        // its space by being the anchor everything else is measured against.
        Type.display(wordmark, Type.BLACK);
        Type.display(heroName, Type.BLACK);

        // ══ THE BANNER ══════════════════════════════════════════════════════════
        // JoyRaptor's neon wordmark, full-bleed across the chrome, with the controls
        // sitting on top of it.
        //
        // scaleType is MATRIX rather than one of the presets, and that is not fussiness:
        //   · FIT_CENTER would letterbox a 6.5:1 banner inside a 6:1 row and leave bars
        //   · CENTER_CROP fills, but crops from the CENTRE — on a narrow phone that eats
        //     the left edge, which is exactly where the wordmark is
        // So: scale to the row's HEIGHT, pin to x=0, and let the grid run off the right.
        // The art was drawn with its quiet end on the right for precisely this.
        ImageView banner = v.findViewById(R.id.lobby_banner);
        banner.setImageResource(R.drawable.lobby_banner);
        banner.addOnLayoutChangeListener((vw, l, t, r, b, ol, ot, orr, ob) -> fitBanner(banner));
        fitBanner(banner);

        // ── HIDDEN RECYCLE BIN ──────────────────────────────────────────────
        // Old Faditor main window: long-hold on the center-top round-headed button
        // opened the secret trash. Same behavior lives here now: long-hold on the
        // logo banner in the upper left opens Recently deleted (classic Trash one tap inside).
        //
        // Hit-target note: the chrome row (lobby_chrome) sits ON TOP of the banner
        // art with the scrim between them, so a listener on the banner alone would
        // never fire — the chrome gets the touch first. The listener is attached to
        // the banner, the wordmark (upper-left logo text) and the chrome row itself
        // so the hold works wherever the finger lands up there.
        View.OnLongClickListener trashHold = vw -> {
            openHiddenTrash(vw);
            return true;
        };
        banner.setOnLongClickListener(trashHold);
        wordmark.setOnLongClickListener(trashHold);
        View chrome = v.findViewById(R.id.lobby_chrome);
        if (chrome != null) chrome.setOnLongClickListener(trashHold);

        // The scrim. Clear across the lettering, black by the time it reaches the stat,
        // the search and Joybot. Without it, grey 12sp type sits on a magenta grid and
        // becomes a texture rather than a readout.
        //
        // The stops are where they are because the bright ink measured out at 69% of the
        // art's width: the scrim stays out of the way until 55% and is fully down by 78%,
        // so it never dims the wordmark and is already solid under the controls.
        View bannerScrim = v.findViewById(R.id.lobby_banner_scrim);
        GradientDrawable wash = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{ Studio.alpha(Studio.GROUND, 0x00), Studio.alpha(Studio.GROUND, 0x00),
                           Studio.alpha(Studio.GROUND, 0xCC), Studio.alpha(Studio.GROUND, 0xE6) });
        wash.setGradientType(GradientDrawable.LINEAR_GRADIENT);
        bannerScrim.setBackground(wash);

        TextView libLabel = v.findViewById(R.id.lobby_library_label);
        // Section labels sit at 800 rather than 900. One notch down is enough to
        // rank them under the wordmark while still reading as the same voice — and
        // at 11sp the difference between 800 and 900 is legibility, not decoration.
        //
        // Caps to match the carousel: the two are the only headings on the screen, and a
        // capitalised dial above a mixed-case heading made them look like different systems.
        Type.display(libLabel, Type.EXTRA);
        libLabel.setAllCaps(true);
        libLabel.setLetterSpacing(0.01f);

        // ── JOYBOT ─────────────────────────────────────────────────────────
        // The orb behind him is gone. It existed to give a flat glyph something to sit on;
        // the real art has its own silhouette, and a gradient disc behind it just clipped
        // his ears and his base off. He is drawn in the Joybot violet instead, which keeps
        // the identity the orb was carrying without boxing him in.
        //
        // He smiles when pushed, and he smiles while the recents strip is being scrolled,
        // which is JoyRaptor's note that on a scroll "it looks like he's watching and
        // reacting". The smile is the acknowledgement that a tap landed; what the tap opens
        // is the assistant (below).
        joybot = v.findViewById(R.id.lobby_bot);
        com.fadcam.ui.lobby.arrival.JoybotOpen.markButton(joybot);                 // big pop-ups: he flies out of here
        joybot.setOrb(Studio.ROOM_AVATAR, Studio.ORB_DEEP);
        // Joybot opens the ASSISTANT. He used to open the Studio's project list, which is
        // arbitrary: he is the AI everywhere else in the app — the button in the editor's
        // top bar and the face at the top of the chat are both him — and an avatar that
        // means "assistant" in two places and "project list" in a third teaches nobody
        // anything. Driving the lobby is what surfaced it.
        //
        // He carries the most recent project with him so the assistant opens knowing what
        // you were last working on, which is the whole premise of this screen. With no
        // projects he opens with no context, which the chat already handles — every use of
        // the project id in there is null-guarded.
        joybot.setOnClickListener(b -> { android.util.Log.i("RoomChat", "lobby: Joybot tapped"); joybot.react(); openAssistant(); });
        androidx.appcompat.widget.TooltipCompat.setTooltipText(joybot,
                getString(R.string.lobbyv2_joybot_tip));

        View libraryDoor = v.findViewById(R.id.lobby_library_door);
        libraryDoor.setOnClickListener(b -> openLibrary(false));
        androidx.appcompat.widget.TooltipCompat.setTooltipText(libraryDoor, getString(R.string.hover_lobby_library));
        Motion.press(libraryDoor);
        Motion.press(v.findViewById(R.id.lobby_search));
        androidx.appcompat.widget.TooltipCompat.setTooltipText(v.findViewById(R.id.lobby_search), getString(R.string.nav_hover_search));
        // DR2-e: the palette (rooms, settings, work, actions); its last row is still the Library's own search.
        v.findViewById(R.id.lobby_search).setOnClickListener(b -> openPalette());

        // "On scroll gesture in screens it looks like he's watching and reacting."
        // The recents strip is the only thing on this screen the user scrolls, so it is
        // the thing he watches.
        joybot.watch(v.findViewById(R.id.lobby_recents_scroll));

        buildRooms();
        buildNewRow();
        buildFloor();
        if (panels) buildComic(v);
        startStatCycle();
    }

    @Override
    public void onResume() {
        super.onResume();
        // The lobby's ground is true black. A maroon status bar above it is the single most
        // visible piece of the old identity left on the front door.
        try {
            android.view.Window w = requireActivity().getWindow();
            w.setStatusBarColor(Studio.GROUND);
            w.setNavigationBarColor(Studio.GROUND);
        } catch (Exception ignored) { }
        registerExportWatch();
        cc.joycreator.foldergone.GoneLook.watch(o -> goneSeen(o, false));
        com.fadcam.joyfolder.studio.BackupActivity.maybeRemindFromLauncher(getActivity());   // BAK-1 weekly backup ask
        // First paint from what is already known (this visit's last read, or the last visit's),
        // then the disk is read off the main thread and the screen repaints once when it lands.
        paintMarquee();
        paintHero();
        paintRecents();
        reloadAsync();
        loadGlance();
        syncDrawingsOnce();
        RoomsReady.soon(requireContext().getApplicationContext());
        requireActivity().getSupportFragmentManager().addOnBackStackChangedListener(overlayWatch);
        syncHeroMotion();
        if (statTick != null) { ui.removeCallbacks(statTick); ui.post(statTick); }   // the stat line goes on; it rests in onPause
        heroRest.watch(requireContext(), () -> {
            if (isAdded() && getView() != null && (!heroDemo.isEmpty() || example != null && example.kind() != null)) paintHero();
        });
        // A drawing just left is still saving: repaint when its picture lands.
        cc.joycreator.joybrush.android.library.DrawingLibrary.setOnChange(() -> ui.post(() -> {
            if (!isAdded()) return;
            reloadAsync();
            loadGlanceSoon();   // the Library's number too: it said "1 item" after a blank drawing was dropped
        }));
    }

    /** A screen over the lobby opened or closed. Closed: something may have been renamed or binned in it, so read again. */
    private void onOverlays() {
        syncHeroMotion();
        if (isResumed() && getActivity() != null
                && getActivity().getSupportFragmentManager().getBackStackEntryCount() == 0) {
            reloadAsync();
            loadGlanceSoon();
        }
    }

    private final Runnable glanceAgain = () -> { if (isAdded() && isResumed()) loadGlance(); };

    /** Several changes close together (a drawing's file, then its picture) are one read of the Library. */
    private void loadGlanceSoon() {
        ui.removeCallbacks(glanceAgain);
        ui.postDelayed(glanceAgain, 400);
    }

    @Override
    public void onPause() {
        ui.removeCallbacks(glanceAgain);
        cc.joycreator.foldergone.GoneLook.watch(null);
        if (statTick != null) ui.removeCallbacks(statTick);
        cc.joycreator.joybrush.android.library.DrawingLibrary.setOnChange(null);
        if (getActivity() != null) getActivity().getSupportFragmentManager().removeOnBackStackChangedListener(overlayWatch);
        if (heroMotion != null) heroMotion.pause();
        if (example != null) example.setFront(false);
        heroRest.unwatch(requireContext());
        unregisterExportWatch();
        super.onPause();
    }

    /** Not at onPause: behind Joybot's chat the page can still be seen. */
    @Override
    public void onStop() {
        ui.removeCallbacks(lookAgain);
        super.onStop();
    }

    @Override
    public void onDestroyView() {
        if (statTick != null) ui.removeCallbacks(statTick);
        if (heroMotion != null) { heroMotion.pause(); heroMotion.still(); heroMotion = null; }
        if (example != null) { example.setFront(false); example.hide(); example = null; }
        captureFirst = null;
        heroDemo = "";
        if (libraryGlance != null) libraryGlance.cancel();
        unregisterExportWatch();
        hairlineFill = null;
        // TAB-1 (12-05, cloud emulator after `wm size`): a window resize can take the fragment away while the
        // strip's posted centring and settle are still queued; they then measured with dp() on a fragment with
        // no context and the whole app crashed. Drop the queued settle, and let every strip callback see the
        // strip is gone (they all check these for null).
        if (marqueeSettle != null) ui.removeCallbacks(marqueeSettle);
        marquee = null;
        marqueeScroll = null;
        if (comic != null) footShade(true);
        comic = null;
        comicRooms.clear();
        super.onDestroyView();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden) tellOfCorner();
        syncHeroMotion();   // another tab in front: nothing moves behind it
    }

    /** The hero moves only while the lobby is in front, shown, and not under an overlay. */
    private void syncHeroMotion() {
        if (comic != null) {
            comic.setFront(captureFirst == null && isResumed() && !isHidden() && (getActivity() == null
                    || getActivity().getSupportFragmentManager().getBackStackEntryCount() == 0));
            footShade(isHidden());
            seeRunning();
        }
        if (heroMotion == null) return;
        boolean covered = getActivity() != null
                && getActivity().getSupportFragmentManager().getBackStackEntryCount() > 0;
        boolean front = isResumed() && !isHidden() && !covered;
        if (front) heroMotion.resume();
        else heroMotion.pause();
        if (example != null) example.setFront(front);
    }

    /** The dark foot every tab has under its dock: the page of panels goes down to the edge, so it is off there. */
    private void footShade(boolean on) {
        View shade = getActivity() == null ? null : getActivity().findViewById(R.id.dock_focus_gradient_scrim);
        if (shade != null) shade.setAlpha(on ? 1 : 0);
    }

    // ── the rooms ───────────────────────────────────────────────────────────

    /**
     * JoyRaptor's final room→colour mapping, 2026-09-17. ONE TABLE, deliberately: he asked
     * to be able to swap these by feel later, and a mapping spread across nine files is a
     * mapping nobody ever changes again.
     *
     * <p>Finder sits on golden→amber and Remote on indigo→blue rather than on their first
     * candidates, because aqua→lime, lime→yellow-green and cyan→aqua are neighbours on the
     * wheel and Studio, Finder and Remote would have read as one family side by side.</p>
     */
    private void buildRooms() {
        rooms.clear();
        final int onRoom = onRoom(requireContext());
        rooms.add(new Room(ROOM_STUDIO, getString(R.string.lobby_room_studio),
                Studio.ROOM_STUDIO, Studio.GO_END, ON_LIGHT, getString(R.string.lobbyv2_tag_last_project),
                getString(R.string.lobby_act_carry_on),
                getString(R.string.lobby_empty_studio), TAB_STUDIO, com.fadcam.studiokit.R.drawable.ic_room_studio));

        rooms.add(new Room(ROOM_CAPTURE, getString(R.string.lobby_room_capture),
                Studio.ROOM_CAPTURE, Studio.ROOM_SPRITE, onRoom, getString(R.string.lobbyv2_tag_ready),
                getString(R.string.lobby_act_record), null, TAB_CAPTURE, com.fadcam.studiokit.R.drawable.ic_room_capture));

        rooms.add(new Room(ROOM_SPRITE, getString(R.string.lobby_room_sprites),
                Studio.ROOM_SPRITE, Studio.ROOM_AVATAR, onRoom, getString(R.string.lobbyv2_tag_last_sheet),
                getString(R.string.lobby_act_open),
                getString(R.string.lobby_empty_sprites), -1, com.fadcam.studiokit.R.drawable.ic_room_spritelab));

        rooms.add(new Room(ROOM_AVATAR, getString(R.string.lobby_room_avatar),
                Studio.ROOM_AVATAR, Studio.ROOM_AVATAR_DEEP, onRoom, getString(R.string.lobbyv2_tag_last_character),
                getString(R.string.lobby_act_open),
                getString(R.string.lobby_empty_avatar), -1, com.fadcam.studiokit.R.drawable.ic_room_avatar));

        rooms.add(new Room(ROOM_VIZ, getString(R.string.lobby_room_viz),
                Studio.ROOM_VIZ, Studio.ROOM_VIZ_DEEP, ON_LIGHT, getString(R.string.lobbyv2_tag_last_visualiser),
                getString(R.string.lobby_act_start),
                getString(R.string.lobby_empty_viz), -1, com.fadcam.studiokit.R.drawable.ic_room_vislab));

        // TEXT-1: TextLab, film-poster words. Its own room (no project needed), like VisLab.
        rooms.add(new Room(ROOM_TEXTLAB, getString(R.string.lobby_room_textlab),
                Studio.ROOM_TEXTLAB, Studio.ROOM_TEXTLAB_DEEP, onRoom, getString(R.string.lobbyv2_tag_last_look),
                getString(R.string.lobby_act_open),
                getString(R.string.lobby_empty_textlab), -1, com.fadcam.studiokit.R.drawable.ic_room_textlab));

        // JB-0.09 — Joy Brush, the painting room. Rooms are addressed by id (ROOM_*), not by position, so
        // where it sits on the dial is a design choice only. Its colours are Joy Brush's own (jb_tokens.xml,
        // which the owner can change without touching this file) and its ink is white, the same as the
        // other dark-gradient rooms.
        cc.joycreator.joybrush.android.Palette jb = cc.joycreator.joybrush.android.JbColors.palette(requireContext());
        rooms.add(new Room(ROOM_JOYBRUSH, getString(R.string.lobby_room_joybrush),
                jb.getRoomStart(), jb.getRoomEnd(), onRoom, getString(R.string.lobbyv2_tag_new_drawing),
                getString(R.string.lobby_act_new_drawing),
                getString(R.string.lobby_empty_joybrush), -1, com.fadcam.studiokit.R.drawable.ic_room_joybrush));

        // L37: a room on the launch list has no place on the dial (its code is untouched). Studio stays as the
        // fallback so the dial is never empty.
        java.util.Iterator<Room> it = rooms.iterator();
        while (it.hasNext()) {
            Room r = it.next();
            if (r.id != ROOM_STUDIO && com.fadcam.launch.LaunchGate.hidden(requireContext(), roomKey(r.id))) it.remove();
        }
        if (active >= rooms.size()) active = 0;
    }

    /** The launch list's key for a room (LaunchGate). */
    private static String roomKey(int id) {
        switch (id) {
            case ROOM_CAPTURE:  return "room_capture";
            case ROOM_SPRITE:   return "room_sprite_lab";
            case ROOM_AVATAR:   return "room_avatar";
            case ROOM_VIZ:      return "room_viz_lab";
            case ROOM_TEXTLAB:  return "room_textlab";
            case ROOM_JOYBRUSH: return "room_joybrush";
            default:            return "room_studio";
        }
    }

    private Room room() { return rooms.get(active); }

    /** Where a room sits on the dial, or -1 if it is not on it. */
    private int indexOfRoom(int id) {
        for (int i = 0; i < rooms.size(); i++) if (rooms.get(i).id == id) return i;
        return -1;
    }

    @Nullable
    private Room roomById(int id) {
        int i = indexOfRoom(id);
        return i < 0 ? null : rooms.get(i);
    }

    // ── the marquee ─────────────────────────────────────────────────────────

    /**
     * Rebuilds the title row with the active room first. Tapping the third word rotates the
     * list by three, so the carousel WRAPS rather than scrolling to an end and stopping —
     * which is what makes it feel like a dial rather than a list.
     */
    /** TAB-1: the lobby was laid out in two columns for a wide window. */
    private boolean wideLobby;

    /**
     * TAB-1: the host keeps this view across a resize (the activity handles size changes itself),
     * so crossing between a phone-wide and a wide window rebuilds the view in the other layout.
     */
    @Override
    public void onConfigurationChanged(@NonNull android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (getView() == null || !isAdded()) return;
        if (LobbyWide.wanted(requireContext()) != wideLobby) {
            getParentFragmentManager().beginTransaction().detach(this).commitNowAllowingStateLoss();
            getParentFragmentManager().beginTransaction().attach(this).commitNowAllowingStateLoss();
        }
    }

    /** How many copies of the room list the strip holds, so it can wrap without an end. */
    private static final int MARQUEE_COPIES = 3;
    /** Settle delay after the last scroll event before the carousel snaps. */
    private static final long MARQUEE_SETTLE_MS = 90L;
    /** With bigger text: how far a push along the names goes before it turns to the next room. */
    private static final int TURN_AT_DP = 40;
    /**
     * The hero's share of the window, from The Marquee §01: 244 of 812 points.
     *
     * <p>It was a LinearLayout weight, which meant the hero absorbed every point the rest
     * of the column did not use. On this phone that landed it at 39% — nine points more
     * than the drawing — and those nine points come out of the bottom third, which is the
     * part §02 exists to argue for. A weight cannot be capped, so the proportion is set
     * once after layout instead, which also holds it on a screen of any shape.
     */
    private static final float HERO_SHARE = 244f / 812f;

    /**
     * ...and its ceiling.
     *
     * <p>Pinning the hero to exactly {@link #HERO_SHARE} looked wrong on the phone, and
     * measuring said why: the bottom third of this build is 157dp SHORTER than the drawing's,
     * because the New row became one compact chip row on JoyRaptor's instruction instead of
     * the drawing's four stacked buttons. The drawing's proportion assumed the drawing's
     * content. Held at 30% exactly, that 157dp became a hole above the floor — and a hole is
     * the thing §02 was written to get rid of: <i>"it was empty and it read as unfinished".</i>
     *
     * <p>So the drawing's 30% is the FLOOR and this is the ceiling. The hero may take slack,
     * but it can no longer take all of it: unconstrained it reached 39%, which is nine points
     * of the bottom third. What the hero does not take goes to the recents, where it is spent
     * showing the user's own work.
     */
    private static final float HERO_SHARE_MAX = 0.35f;

    /** Recents card width. The Marquee §02: 100 points, with 9 between. */
    private static final int RECENT_CARD_DP = 100;

    /**
     * Thumbnail height. The Marquee 02 draws 60, and 60 is what this is.
     *
     * <p>It was 84 for a while. I had measured a 157dp hole above the floor at the test
     * device's 548dp viewport and spent 24 of it here, on the reasoning that the records are
     * drawn for a 390dp phone and his is 40% wider, so anything in dp lands proportionally
     * smaller than drawn and ought to be scaled back up.
     *
     * <p>JoyRaptor ruled the other way, and the ruling is about the whole product rather than
     * this one number: <i>"I actually like how the Note 9 looks in general better. The things
     * are a bit smaller, so more fits on the screen."</i>
     *
     * <p>So a dp in a record is a dp on the device. The extra width buys MORE CONTENT, not
     * bigger content, and the hole above the floor is space for another row rather than a gap
     * to pad out. The hero stays specified as a share of the window, because a full-bleed
     * image has to reach the edges and a proportion is the only thing that guarantees it —
     * that is the exception, and it is the only one.
     */

    private static final int RECENT_THUMB_DP = 60;

    /** How small a word gets when it is far from the gutter. 0.55 x 34sp reads as ~19sp. */
    private static final float MARQUEE_MIN_SCALE = 0.55f;
    /** Distance over which a word goes from full size to minimum, in dp. */
    private static final int MARQUEE_FALLOFF_DP = 190;
    /** Gap between words. */
    private static final int MARQUEE_GAP_DP = 10;
    /**
     * How much of a word's full-size width its slot reserves.
     *
     * <p>JoyRaptor: <i>"move the words closer so that they look more like a list where a lot
     * of the words are on the screen closer together."</i>
     *
     * <p>The slot is fixed — that is what makes each word an island that can thicken without
     * disturbing its neighbours — but it does not have to be the FULL width. Reserving 100%
     * of the heaviest rendering meant a shrunken word sat in a box far wider than itself and
     * the strip read as five things scattered across a line rather than as a list.
     *
     * <p>It is 1.0 — the full width — and the tightening is done differently, because
     * narrowing the slot did not work. At 0.78 the front word grew past its box and the next
     * word, sitting in its own box right behind it, was drawn straight over its tail: "STUDIO"
     * rendered as "STUDI" with CAPTURE on top of the O.
     *
     * <p>So the boxes stay full width and the PACKING is done with translationX instead, in
     * {@link #layoutMarquee}. That is not a reflow — nothing is re-measured and no text is
     * re-shaped — so the islands stay islands; they are simply slid together to take up the
     * slack that shrinking left behind.
     */
    private static final float MARQUEE_SLOT = 1f;

    @Nullable private Runnable marqueeSettle;
    private boolean marqueeSnapping = false;

    /**
     * THE CAROUSEL.
     *
     * <p>JoyRaptor, on the first version: <i>"the words should be at their [biggest] right as
     * they are under the left aligned edge and as they move away from being at the left
     * aligned edge, whether to the left of it or to the right of it ... they should be having
     * a smooth transition. Right now there's a complete timing lag ... so you have a thick
     * thing going away and then a popping at the end as the new word that came to rest bulks
     * up."</i>
     *
     * <p>He is describing the exact consequence of how it was built, not a tuning problem.
     * The first version set text SIZES only when the scroll settled, because changing a text
     * size forces a relayout and doing that every frame is unaffordable. That decision made
     * the pop inevitable: the outgoing word stayed at 34sp for the whole fling and the
     * incoming one jumped to 34sp after it stopped. Nothing about the timing could have
     * fixed it — size was a step function of a continuous input.
     *
     * <h3>Scale, not size</h3>
     * Every word is laid out ONCE at full size and then scaled. {@code scaleX/scaleY} is a
     * compositor property: no measure, no layout, no text re-shaping, so it can be recomputed
     * for every word on every scroll frame and stay smooth under a fling. Size is now a
     * continuous function of distance from the gutter, which is what was asked for.
     *
     * <h3>Weight cross-fades instead of switching</h3>
     * Weight cannot be interpolated by scaling — a light face scaled up is still light. So
     * each word is TWO stacked TextViews, one Archivo 200 and one Archivo 900, with their
     * alphas cross-faded by the same distance value. A word thickens as it approaches the
     * gutter and thins as it leaves, continuously, because alpha is also compositor-only.
     *
     * <h3>Packing</h3>
     * Scaling does not change a view's layout width, so scaled-down words would leave holes.
     * Each word is therefore positioned by {@code translationX}, walking outward from
     * whichever word is nearest the gutter and accumulating SCALED widths. The scroll
     * container still moves through the unscaled layout, which keeps the snap arithmetic
     * simple and — unlike the first version — means the layout never shifts underneath the
     * snap, so the whole class of ordering bugs that produced disappears.
     */
    private void paintMarquee() {
        if (comic != null) return;
        if (marquee == null) return;
        marquee.removeAllViews();

        for (int copy = 0; copy < MARQUEE_COPIES; copy++) {
            for (int i = 0; i < rooms.size(); i++) {
                final int roomIndex = i;
                marquee.addView(marqueeWord(rooms.get(i).title, roomIndex));
            }
        }

        // Measured on the sandbox at 548dp: the unfocused room words were clickable nodes
        // 20.3-21.8dp tall, under Studio Final §04's 28dp floor, sitting in a 66dp band —
        // so most of the strip you can see was not a strip you could press. The words are
        // SCALED, which is why they measure small however large the type is set, and why
        // this works off layout slots rather than drawn bounds. Each word now owns its
        // frozen slot, the full height of the band, and half the gap to each neighbour.
        // Nothing is drawn any differently.
        com.fadcam.ui.TouchDelegates.growChildren(marquee);

        // Dressed once it is laid out and before it is drawn: posted, its first picture was every room's name at full size (12-23).
        final android.view.ViewTreeObserver watched = marquee.getViewTreeObserver();
        watched.addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                if (marquee != null && marquee.getChildCount() > 0 && marquee.getChildAt(0).getWidth() == 0 && marquee.isShown()) return true;
                if (watched.isAlive()) watched.removeOnPreDrawListener(this);
                else if (marquee != null) marquee.getViewTreeObserver().removeOnPreDrawListener(this);
                centreOnActive();
                layoutMarquee();
                return true;
            }
        });

        if (marqueeScroll != null && marqueeScroll.getTag(R.id.lobby_marquee) == null) {
            marqueeScroll.setTag(R.id.lobby_marquee, Boolean.TRUE);   // wire listeners once
            marqueeScroll.setOnScrollChangeListener((v, x, y, ox, oy) -> {
                layoutMarquee();
                if (marqueeSnapping) return;
                if (marqueeSettle != null) ui.removeCallbacks(marqueeSettle);
                marqueeSettle = this::settleMarquee;
                ui.postDelayed(marqueeSettle, MARQUEE_SETTLE_MS);
            });
        }
    }

    /**
     * One word: ONE view, in a slot that never changes size.
     *
     * <p>JoyRaptor: <i>"if it's having to reformat each time, perhaps rethink your
     * architecture. Perhaps having them all on one line where they reformat affecting each
     * other is wrong. Maybe they should be isolated islands so that when they reformat, they
     * just thicken up in their place."</i>
     *
     * <p>That is the right architecture and this is it. The previous version packed the words
     * by walking along the row accumulating their scaled widths, so every word's position
     * depended on every word before it — and it stacked TWO faces per word, a thin one and a
     * black one, cross-fading their alphas to fake a weight change. Both were wrong:
     *
     * <ul>
     *   <li>the packing made the strip one coupled system, so an error anywhere moved
     *       everything;</li>
     *   <li>and Archivo 900 is WIDER than Archivo 200, so cross-fading them showed two
     *       different-width renderings of the same word at once. That is not a word
     *       thickening, it is a word ghosting — visible in a still and worse in motion.</li>
     * </ul>
     *
     * <p>Now each word owns a fixed slot, measured once at its heaviest, and never moves
     * relative to its neighbours. Only the scroll moves it.
     */
    private View marqueeWord(String title, int roomIndex) {
        TextView t = new TextView(requireContext());
        t.setText(title);
        t.setIncludeFontPadding(false);
        t.setMaxLines(1);
        t.setSingleLine(true);
        // AFTER setSingleLine, and that order is load-bearing. Both are implemented as
        // TransformationMethods and a TextView holds exactly one, so setting single-line
        // second silently threw the capitals away — the row had quietly gone back to mixed
        // case with nothing in the code looking wrong.
        t.setAllCaps(true);
        t.setTextColor(INK);
        // 34, not the 29 The Marquee draws. This is the one place the drawn number does
        // not win, because JoyRaptor asked for this specific word by name — "make the word
        // studio larger" — and a direct instruction outranks a record.
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 34f);
        t.setLetterSpacing(0f);
        Type.display(t, Type.BLACK);
        t.setTag(R.id.lobby_marquee, roomIndex);

        // Measured at BLACK, which is the widest this word will ever be, and then frozen.
        // A fixed slot is what makes the island idea work: the box cannot change, so the
        // weight inside it can change freely without disturbing anything outside it.
        t.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                  View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                Math.round(t.getMeasuredWidth() * MARQUEE_SLOT),
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(MARQUEE_GAP_DP));
        lp.bottomMargin = dp(6);
        t.setLayoutParams(lp);

        // Scale about the BOTTOM LEFT corner.
        //
        // JoyRaptor: "you need to make sure that the words are lined up on the bottom. That
        // way it seems like it's growing instead of sinking into something."
        //
        // He is describing what a centre pivot does to a row of text. Scaled about its
        // centre, a word shrinks toward its own middle, so its baseline RISES as it leaves
        // and drops as it arrives — the word looks like it is sinking into the strip rather
        // than growing out of it, and the row has no common line to read along.
        //
        // Pinned at the bottom-left, every word sits on one baseline no matter its size, and
        // the only thing that changes is how far up it reaches. pivotY is set per frame in
        // layoutMarquee because the height is not known until the view has been laid out.
        t.setPivotX(0f);

        t.setOnClickListener(v -> {
            if (roomIndex == active) { enterRoom(); return; }
            scrollToWord(v, true);
        });
        androidx.appcompat.widget.TooltipCompat.setTooltipText(t, getString(R.string.hover_lobby_room, title));
        // Held: the room's icon for the phone's home screen. After the label, which would take the hold on Android 7.
        t.setOnLongClickListener(v -> roomIndex < rooms.size()
                && cc.joycreator.rooms.RoomHold.menu(requireActivity(), roomKey(rooms.get(roomIndex).id)));
        return t;
    }

    /** 1 at the gutter, falling to 0 at the far end of the falloff, eased. */
    private float nearness(float distancePx) {
        float t = Math.min(1f, Math.abs(distancePx) / dp(MARQUEE_FALLOFF_DP));
        // Cosine rather than linear: a linear falloff has a corner exactly at the gutter,
        // and the corner is visible as a hitch precisely where the eye is looking.
        return (float) ((Math.cos(t * Math.PI) + 1.0) / 2.0);
    }

    /**
     * Size and weight for the current scroll position — every word, every frame.
     *
     * <p>SIZE is {@code scaleX/scaleY}: a compositor property, so it costs no measure and no
     * layout and stays smooth under a fling.
     *
     * <p>WEIGHT is the variable font's own {@code wght} axis, driven continuously from 200 to
     * 900. This is what Archivo being a VARIABLE font buys: a real weight at any value, not a
     * pick from a handful of cut faces. There is nothing to cross-fade, so there is nothing
     * to ghost — the letterforms genuinely thicken.
     *
     * <p>Setting the axis re-shapes the glyphs, which would normally force a relayout. It
     * does not here, because each word's slot was measured at its heaviest and fixed: the box
     * is already big enough for anything the axis can produce, so the text simply redraws
     * inside it. That is the whole reason the fixed slot is worth its extra whitespace.
     *
     * <p>Below API 26 the axis does not exist, and the words fall back to two cut weights.
     * Two steps instead of seven hundred, on a version of Android where nobody is judging
     * the animation.
     */
    private void layoutMarquee() {
        if (marquee == null || marqueeScroll == null || !isAdded()) return;
        int n = marquee.getChildCount();
        if (n == 0) return;
        float p = marqueeScroll.getScrollX() + dp(18);

        float[] sc = new float[n];
        int front = 0;
        float bestD = Float.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            TextView t = (TextView) marquee.getChildAt(i);
            // The baseline. Set every frame rather than once, because a view has no height
            // until it is laid out and the strip is built before that happens.
            t.setPivotY(t.getHeight());
            float d = t.getLeft() - p;
            if (Math.abs(d) < bestD) { bestD = Math.abs(d); front = i; }
            float near = nearness(d);
            sc[i] = MARQUEE_MIN_SCALE + (1f - MARQUEE_MIN_SCALE) * near;
            t.setScaleX(sc[i]);
            t.setScaleY(sc[i]);
            // TAB-1 (owner pick L2 A): on a wide window more than one lap of the list fits and the
            // strip read as the rooms twice over. Show each room once from the front word on;
            // the copies past one lap stay laid out (the wrap still works) but are not shown.
            // One lap measured from the words: the strip's own width also holds its end padding,
            // which counted the next copy's first room as part of this lap (tablet, 11-15).
            int per = n / MARQUEE_COPIES;
            int lap = per > 0 && n > per
                    ? marquee.getChildAt(per).getLeft() - marquee.getChildAt(0).getLeft() : 0;
            int show = (lap <= 0 || d < lap - dp(4)) ? View.VISIBLE : View.INVISIBLE;
            if (t.getVisibility() != show) t.setVisibility(show);
            t.setTextColor(blend(DIMMEST, INK, near));
            setWeight(t, Math.round(200 + 700 * near));
        }

        // ── TAKE UP THE SLACK ───────────────────────────────────────────────
        // Every word's box is sized for its HEAVIEST, FULL-SIZE rendering, so a shrunken
        // word leaves (1 - scale) of its box empty. Left alone the strip reads as five things
        // scattered along a line; JoyRaptor asked for "more like a list ... closer together".
        //
        // Each word is slid toward the front word by the slack of everything between them.
        // Nothing is re-measured and no glyph is re-shaped — the boxes are untouched and only
        // translationX moves — so the islands stay islands.
        //
        // The FRONT word is the anchor and never moves. That matters for more than tidiness:
        // the snap targets are computed from getLeft(), so if the word in the gutter were
        // displaced from its own layout position, every settle would land beside itself.
        float slack = 0f;
        for (int i = front; i < n; i++) {
            View t = marquee.getChildAt(i);
            t.setTranslationX(-slack);
            slack += t.getWidth() * (1f - sc[i]);
        }
        slack = 0f;
        for (int i = front - 1; i >= 0; i--) {
            View t = marquee.getChildAt(i);
            slack += t.getWidth() * (1f - sc[i]);
            t.setTranslationX(slack);
        }
    }

    /** Last weight applied, so the axis is only rewritten when it actually changes. */
    private static final int WEIGHT_TAG = R.id.lobby_marquee_weight;

    private static final android.util.SparseArray<Typeface> WEIGHTS = new android.util.SparseArray<>();

    private void setWeight(TextView t, int weight) {
        // Quantised to 20 units. The axis is imperceptible at finer steps and re-shaping the
        // glyph run is the one part of this loop that is not free.
        int q = Math.max(200, Math.min(900, (weight / 20) * 20));
        Object prev = t.getTag(WEIGHT_TAG);
        if (prev instanceof Integer && (Integer) prev == q) return;
        t.setTag(WEIGHT_TAG, q);
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            // Each weight is a font of its own to make (110 ms for the strip's first picture on a slow phone): made once, for all.
            Typeface made = WEIGHTS.get(q);
            if (made != null) {
                t.getPaint().setTypeface(made);
            } else if (t.getPaint().setFontVariationSettings("'wght' " + q)) {
                WEIGHTS.put(q, t.getPaint().getTypeface());
            }
            t.invalidate();
        } else {
            Type.display(t, q >= 550 ? Type.BLACK : Type.EXTRA_LIGHT);
        }
    }

    /** The x the strip must be scrolled to for {@code word} to sit in the gutter. */
    private int scrollTargetFor(View word) {
        return Math.max(0, word.getLeft() - dp(18));
    }

    private void scrollToWord(View word, boolean commit) {
        if (marqueeScroll == null) return;
        marqueeSnapping = true;
        marqueeScroll.smoothScrollTo(scrollTargetFor(word), 0);
        ui.postDelayed(() -> {
            marqueeSnapping = false;
            if (!isAdded() || marquee == null) return;   // the lobby went away mid-snap (a resize, a room opened)
            if (commit) commitActive(word);
            layoutMarquee();
        }, Motion.MENU);
    }

    /** Snap to whichever word is nearest the gutter. */
    private void settleMarquee() {
        if (marquee == null || marqueeScroll == null || marquee.getChildCount() == 0 || !isAdded()) return;
        int x = marqueeScroll.getScrollX();
        View best = null;
        int bestD = Integer.MAX_VALUE;
        for (int i = 0; i < marquee.getChildCount(); i++) {
            View c = marquee.getChildAt(i);
            int d = Math.abs(scrollTargetFor(c) - x);
            if (d < bestD) { bestD = d; best = c; }
        }
        // At the biggest text a name is as wide as the screen: a push had to pass half of it or the strip sprang back, and
        // Studio could hardly be left. A clear push away from the room that is open then turns to the next one.
        if (best != null && getResources().getConfiguration().fontScale > 1.3f && Integer.valueOf(active).equals(best.getTag(R.id.lobby_marquee))) {
            int pushed = x - scrollTargetFor(best);
            View next = Math.abs(pushed) > dp(TURN_AT_DP) ? marquee.getChildAt(marquee.indexOfChild(best) + (pushed > 0 ? 1 : -1)) : null;
            if (next != null) best = next;
        }
        if (best != null) scrollToWord(best, true);
    }

    /** Adopt the room a settled word belongs to, and swap the hero to match. */
    private void commitActive(View word) {
        Object tag = word.getTag(R.id.lobby_marquee);
        if (!(tag instanceof Integer)) return;
        int idx = (Integer) tag;
        recentreCopies(word);
        if (idx == active) return;
        active = idx;
        Motion.swapPicture(hero, Motion.HERO, this::paintHero);
    }

    /**
     * Jump a whole copy when a settle lands outside the middle one.
     *
     * <p>Invisible, because the copies are identical. It is what turns a finite strip into a
     * dial with no end to hit in either direction.
     */
    private void recentreCopies(View word) {
        if (marquee == null || marqueeScroll == null || marquee.getChildCount() == 0) return;
        int per = rooms.size();
        int index = marquee.indexOfChild(word);
        if (index / per == 1) return;
        View mid = marquee.getChildAt(index % per + per);
        if (mid == null) return;
        marqueeScroll.scrollTo(scrollTargetFor(mid), 0);
        layoutMarquee();
    }

    /** Put the active room in the gutter, in the middle copy. */
    private void centreOnActive() {
        if (marquee == null || marqueeScroll == null || !isAdded()) return;
        View mid = marquee.getChildAt(rooms.size() + active);
        if (mid != null) marqueeScroll.scrollTo(scrollTargetFor(mid), 0);
    }

    private static int blend(int a, int b, float f) {
        f = Math.max(0f, Math.min(1f, f));
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        return 0xFF000000
                | ((int) (ar + (br - ar) * f) << 16)
                | ((int) (ag + (bg - ag) * f) << 8)
                | (int) (ab + (bb - ab) * f);
    }

    /**
     * Horizontal drags on the hero scroll the carousel; vertical ones are left alone.
     *
     * <p>The axis test matters. Without it the hero would swallow every downward drag and
     * the page underneath could not be scrolled from the largest area on the screen — which
     * is the classic way a carousel makes a whole page feel stuck.
     */
    private View.OnTouchListener heroSwipe() {
        return new View.OnTouchListener() {
            float downX, downY, lastX;
            boolean dragging;

            @Override
            public boolean onTouch(View v, android.view.MotionEvent e) {
                if (marqueeScroll == null) return false;
                switch (e.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN:
                        downX = lastX = e.getRawX();
                        downY = e.getRawY();
                        dragging = false;
                        // The press feedback Motion.press used to give, folded in here so
                        // there is only ever one listener on this view.
                        if (!Motion.reduced(v.getContext())) {
                            v.animate().scaleX(Motion.PRESS_SCALE).scaleY(Motion.PRESS_SCALE)
                                    .setDuration(Motion.PRESS).setInterpolator(Motion.EASE_OUT).start();
                        }
                        // CONSUME the down and perform the click ourselves on up.
                        //
                        // Letting it through was the bug: the View starts its own press-and-
                        // click sequence on ACTION_DOWN, and taking the gesture over halfway
                        // through a MOVE does not unwind that — so a horizontal drag scrolled
                        // the carousel AND opened the room when the finger lifted. Owning the
                        // whole gesture is the only version where the two cannot both fire.
                        return true;
                    case android.view.MotionEvent.ACTION_MOVE: {
                        float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                        if (!dragging) {
                            // Not yet a drag — but STILL return true. Having consumed the
                            // DOWN, returning false here hands this one event to the View's
                            // own onTouchEvent, which restarts its press-and-click tracking
                            // and fires the click on UP. That is why a drag on the hero kept
                            // opening the room: the gesture was being owned by two things at
                            // once. Once you take the DOWN you own every event to the UP.
                            if (Math.abs(dx) < dp(12) || Math.abs(dx) <= Math.abs(dy)) return true;
                            dragging = true;
                            // Let go of the press look the moment this becomes a drag: a
                            // picture that stays shrunk while it is being scrubbed reads as
                            // stuck rather than as held.
                            v.animate().scaleX(1f).scaleY(1f)
                                    .setDuration(Motion.PRESS).setInterpolator(Motion.EASE_OUT).start();
                            v.getParent().requestDisallowInterceptTouchEvent(true);
                        }
                        // 1:1 with the finger. The hero is wide and the strip is narrow, but
                        // scaling the movement would make the picture and the words disagree
                        // about how far the dial had turned.
                        marqueeScroll.scrollBy(Math.round(lastX - e.getRawX()), 0);
                        lastX = e.getRawX();
                        return true;
                    }
                    case android.view.MotionEvent.ACTION_UP:
                        v.animate().scaleX(1f).scaleY(1f)
                                .setDuration(Motion.PRESS).setInterpolator(Motion.EASE_OUT).start();
                        if (dragging) {
                            dragging = false;
                            // No fling: a drag on the hero is a deliberate nudge to the next
                            // room, not a spin. It settles to the nearest word immediately.
                            settleMarquee();
                        } else if (Math.abs(e.getRawY() - downY) < dp(12)) {   // up or down is a scroll, not a tap
                            // Never moved far enough to be a drag, so it was a tap.
                            v.performClick();
                        }
                        return true;
                    case android.view.MotionEvent.ACTION_CANCEL:
                        v.animate().scaleX(1f).scaleY(1f)
                                .setDuration(Motion.PRESS).setInterpolator(Motion.EASE_OUT).start();
                        dragging = false;
                        return true;
                }
                return false;
            }
        };
    }

    // ── the hero ────────────────────────────────────────────────────────────

    private void paintHero() {
        if (hero == null) return;
        if (comic != null) active = comicFirst();          // the big panel is the one that moves
        Room r = room();

        heroBar.setBackground(linearGradient(r.gradA, r.gradB));

        boolean hasContent;
        String name, sub;
        String tag = r.tag;
        // The picture under the hero, when it is not the newest project's frame.
        String art = null;
        // A sheet or character the hero names, so tapping it opens exactly that.
        heroPart = null;
        com.fadcam.vislab.room.LobbyHero.Shown vizShown = null;
        cc.joycreator.textlab.TlLobbyHero.Shown tlShown = null;
        avatarShown = null;

        if (r.id == ROOM_AVATAR && (avatarShown = cc.joycreator.avatar.AvatarLobbyHero.read(requireContext())) != null) {
            // Avatar Studio keeps a still of the character you left it on, and the scene it stood in (parity audit item 2)
            hasContent = true;
            name = avatarShown.name;
            sub = avatarShown.sceneName != null ? getString(R.string.lobbyv2_in_project, caps(avatarShown.sceneName))
                    : getString(R.string.lobbyv2_avatar_library);
            art = avatarShown.image;
        } else if (r.id == ROOM_CAPTURE) {
            // Capture's hero is the room's READINESS, not a picture of a camera. Until the
            // live viewfinder is wired through, it states what pressing Record will do: which
            // camera (the recorder's own setting) and roughly how much room is left.
            hasContent = true;
            name = cameraName();
            sub  = capturedSummary();
        } else if (r.id == ROOM_STUDIO) {
            hasContent = !projects.isEmpty();
            name = hasContent ? projects.get(0).name : "";
            sub  = hasContent ? projectSub(projects.get(0)) : "";
        } else if (r.id == ROOM_SPRITE || r.id == ROOM_AVATAR) {
            // The Library's newest sheet / character, read the Library's way (LibraryGlance), so the
            // tag says what is actually shown. Until that read lands the hero names the newest
            // project neutrally ("LAST PROJECT"), which is where the bench opens; once it has landed
            // and there is none, the room's own empty copy is the truth.
            com.fadcam.ui.library.LibraryItem part = r.id == ROOM_SPRITE ? newestSheet : newestCharacter;
            if (part != null) {
                heroPart = part;
                hasContent = true;
                name = part.name;
                sub = part.parentName != null ? getString(R.string.lobbyv2_in_project, caps(part.parentName))
                        : part.avatarDir != null ? getString(R.string.lobbyv2_avatar_library) : "";
                art = part.thumb;
            } else if (!glanceRead && !projects.isEmpty()) {
                hasContent = true;
                tag = getString(R.string.lobbyv2_tag_last_project);
                name = projects.get(0).name;
                sub = projectSub(projects.get(0));
            } else {
                hasContent = false;
                name = sub = "";
            }
        } else if (r.id == ROOM_TEXTLAB && (tlShown = cc.joycreator.textlab.TlLobbyHero.read(requireContext())) != null) {
            // TextLab keeps a still of the look you left it on (TextLabActivity.onPause).
            hasContent = true;
            name = tlShown.name;
            sub = "";
            art = tlShown.image;
        } else if (r.id == ROOM_VIZ && (vizShown = com.fadcam.vislab.room.LobbyHero.read(requireContext())) != null) {
            // VisLab keeps a still of the look you left it on (VisLabActivity.onPause).
            hasContent = true;
            name = vizShown.name;
            sub = vizShown.family;
            art = vizShown.image;
        } else {
            // Sprite Lab, Avatar and Viz Lab all live INSIDE a project today (STATE §9
            // defect 13: "sheets live inside project.json, so a character perfected in one
            // project does not exist in the next"). So the honest hero is the most recent
            // project's, and the empty state is honest too when there is none.
            // That was the old rule for the benches; they now show their own newest sheet or character
            // (above). What is left here: Viz Lab has no room yet, and Joy Brush is not inside a project
            // at all: a drawing has its own store, so putting "IN <LAST VIDEO>" under it would be a lie
            // (JB-0.09 Decision 4).
            hasContent = false;
            name = sub = "";
        }
        // Joy Brush: the last drawing, with its picture.
        cc.joycreator.joybrush.android.library.DrawingLibrary.Drawing lastDrawing = null;
        if (r.id == ROOM_JOYBRUSH && !drawings.isEmpty()) {
            lastDrawing = drawings.get(0);
            hasContent = true;
            name = lastDrawing.name;
            tag = getString(R.string.lobbyv2_tag_last_drawing);
            sub = getResources().getQuantityString(R.plurals.lobbyv2_hero_drawings, drawings.size(),
                    drawings.size(), caps(ago(lastDrawing.modified)));
        }

        heroTag.setText(tag);
        heroTag.setBackground(pill(Studio.alpha(Studio.ON_GO, 0x8C), dp(999)));
        heroTag.setVisibility(hasContent ? View.VISIBLE : View.GONE);

        heroEmpty.setVisibility(hasContent ? View.GONE : View.VISIBLE);
        // Before the first read there is nothing to say: "Nothing edited yet" told someone with fifty projects they were gone.
        boolean unread = r.id == ROOM_STUDIO && lastProjects == null || r.id == ROOM_JOYBRUSH && lastDrawings == null;
        heroEmpty.setText(r.emptyCopy == null || unread ? "" : r.emptyCopy);

        // THE WASH — and what it must NOT do.
        //
        // The first version laid the room's gradient over the whole hero at 30% and it
        // tinted the user's own footage green. That is the exact opposite of the rule this
        // studio is built on: "old black is great for letting your art be the centerpiece."
        // A front door that recolours your work is worse than a plain one.
        //
        // So the wash is now COLOURLESS and only at the edges: a short darkening at the top
        // so the tag reads, and a taller one at the bottom so the name and the room's 3dp
        // signature bar have something to sit against. The picture between them is untouched.
        GradientDrawable wash = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{ Studio.alpha(Studio.GROUND, 0xB3), Studio.alpha(Studio.GROUND, 0x26),
                           Studio.alpha(Studio.GROUND, 0x00), Studio.alpha(Studio.GROUND, 0x40),
                           Studio.alpha(Studio.GROUND, 0xD9) });
        wash.setGradientCenter(0.5f, 0.5f);
        // LOB-DEMO: a room with nothing of the person's own plays its demo, when it has one. The one already playing is
        // left alone (this method runs again as each read lands), so it never starts over.
        com.fadcam.ui.lobby.hero.HeroExample.Kind ex = exampleOf(r, hasContent);   // ...or a live example of its own
        Uri demo = ex == null && showsDemo(r, hasContent) ? demoClip(r) : null;
        String demoTag = demo == null ? "" : "demo:" + demo;
        boolean carryOn = demo != null && demoTag.equals(heroDemo);
        heroDemo = demoTag;
        heroWash.setBackground(demo == null ? wash
                : new com.fadcam.ui.lobby.hero.HeroWords(wash, heroEmpty, getResources().getDisplayMetrics().density));
        heroEmpty.setTextColor(demo == null ? DIMMER : INK);

        if (!carryOn) {
            if (heroMotion != null) heroMotion.still();
            heroArt.setImageDrawable(null);
            heroArt.setTag(R.id.lobby_thumb_tag, null);
        }
        if (demo != null) {
            if (!carryOn) {
                heroArt.setTag(R.id.lobby_thumb_tag, demoTag);
                paintNothingYet(r);          // today's box, until the clip's first picture is read
            }
            playDemo(demo, demoTag);
        } else if (hasContent) {
            heroArt.setBackgroundColor(Studio.SURFACE);
            // The designed stand-in: opaque old black, a faint wash in the room's colours and the
            // room's own icon. A real frame replaces it the moment one decodes (setImageBitmap);
            // when there is none, or the decode fails, this is what stays. Never see-through.
            heroArt.setImageDrawable(new LobbyHeroPlaceholder(r.gradA, r.gradB,
                    androidx.core.content.ContextCompat.getDrawable(requireContext(), r.icon)));
            // Motion (owner, 11-13): a look's moving preview when its room left one beside the still,
            // otherwise a slow drift over whatever picture lands. Capture's hero states readiness
            // and has no picture, so it never moves.
            if (lastDrawing != null) {
                String thumb = lastDrawing.thumbPath;
                loadThumbInto(heroArt, thumb, () -> sharpDrawingHero(thumb));
            } else if (vizShown != null || tlShown != null) {
                String still = art;
                loadThumbInto(heroArt, still, () -> playHeroPreview(still));
            } else if (heroPart != null && r.id == ROOM_SPRITE) {
                com.fadcam.ui.library.LibraryItem part = heroPart;
                String still = art;
                loadThumbInto(heroArt, still, () -> playSpriteHero(part, still));   // the real sheet, live
            } else if (r.id == ROOM_AVATAR && (avatarShown != null || heroPart != null)) {
                // the character the room was left on (its door), else the Library's newest: its last take as a clip,
                // found by the same file the door opens, so the picture and the clip are one character
                String file = avatarShown != null ? avatarShown.characterPath : heroPart.folderPath;
                String who = avatarShown != null ? avatarShown.name : heroPart.name;
                String still = art;
                if (still != null && !still.isEmpty()) {
                    loadThumbInto(heroArt, still, () -> playAvatarHero(file, who, still, 1));
                } else {
                    // no picture of its own (the stand-in stays under the clip): the take plays straight away
                    String avatarTag = "avatar:" + (file != null ? file : who);
                    heroArt.setTag(R.id.lobby_thumb_tag, avatarTag);
                    playAvatarHero(file, who, avatarTag, 1);
                }
            } else if (heroPart != null) {
                loadThumbInto(heroArt, art, this::driftHero);   // the sheet's / character's own picture
            } else if (!projects.isEmpty() && r.id == ROOM_STUDIO) {
                ProjectStorage.ProjectSummary p0 = projects.get(0);
                // the cover, never the generated black spacer: a picture-only project shows its picture (DR2-d)
                loadThumbInto(heroArt, p0.coverUri, () -> playStudioHero(p0, p0.coverUri));
            } else if (!projects.isEmpty() && r.id != ROOM_CAPTURE) {
                loadThumbInto(heroArt, projects.get(0).coverUri, this::driftHero);
            }
        } else {
            // A room with nothing in it has no artwork to protect, and a flat black
            // rectangle reads as a failure rather than as an invitation. This is the ONE
            // case where the room's own colour fills the hero: with no content, the colour
            // is the only thing on screen saying which room you are standing in.
            paintNothingYet(r);
        }
        paintExample(r, ex);
        if (comic != null) {                               // the page writes its own words
            for (View w : new View[]{heroTag, heroEmpty, heroWash, heroBar}) w.setVisibility(View.GONE);
            hero.setVisibility(hasContent || demo != null ? View.VISIBLE : View.INVISIBLE);
            paintComic();
            return;
        }

        // The biggest control on the screen announced NOTHING: it is a FrameLayout whose
        // children are pictures and whose text lives in siblings. Everything the eye gets
        // from it — which room, which item, what pressing it does — now has words.
        View heroNewView = getView() == null ? null : getView().findViewById(R.id.lobby_hero_new);
        // On an empty room these two were the same door under two names ("New" beside "Start one"): one is enough.
        if (heroNewView != null) heroNewView.setVisibility(!hasContent
                && (r.id == ROOM_STUDIO || r.id == ROOM_SPRITE || r.id == ROOM_JOYBRUSH || r.id == ROOM_TEXTLAB) ? View.GONE : View.VISIBLE);
        if (heroNewView != null) androidx.appcompat.widget.TooltipCompat.setTooltipText(heroNewView, getString(R.string.hover_lobby_hero_new, r.title));
        paintOverlayPill();
        hero.setContentDescription(hasContent
                ? getString(R.string.lobby_a11y_hero, tag, name, r.action)
                : getString(R.string.lobby_a11y_hero_empty, r.title));
        heroName.setText(name);
        heroName.setVisibility(hasContent ? View.VISIBLE : View.INVISIBLE);
        heroSub.setText(sub);
        heroSub.setVisibility(hasContent ? View.VISIBLE : View.INVISIBLE);
        // SHELL-38: an empty Studio (once the project list has really been read) offers the demo
        // project, a short one with music to press play on. Anything else: the line is not a button.
        if (r.id == ROOM_STUDIO && !hasContent && lastProjects != null) {
            heroSub.setText(R.string.lobby_try_demo);
            heroSub.setVisibility(View.VISIBLE);
            androidx.appcompat.widget.TooltipCompat.setTooltipText(heroSub, getString(R.string.hover_library_demo_project));
            heroSub.setOnClickListener(v -> {
                if (getActivity() != null) com.fadcam.ui.studio.DemoProject.open(getActivity());
            });
        } else {
            heroSub.setOnClickListener(null);
            heroSub.setClickable(false);
            androidx.appcompat.widget.TooltipCompat.setTooltipText(heroSub, null);
        }

        heroAction.setText(lastDrawing != null || vizShown != null || tlShown != null ? getString(R.string.lobby_act_carry_on)
                : hasContent || r.id == ROOM_JOYBRUSH ? r.action : getString(R.string.lobby_act_start));
        heroAction.setTextColor(r.onGrad);
        androidx.appcompat.widget.TooltipCompat.setTooltipText(heroAction, getString(R.string.hover_lobby_hero_action, heroAction.getText(), r.title));
        heroAction.setBackground(pillGradient(r.gradA, r.gradB, dp(999)));
        heroAction.setOnClickListener(v -> enterRoom());
        Motion.press(heroAction);
        hero.setOnClickListener(v -> enterRoom());
        if (ex != null) offerExample(r, ex);
        // ── THE HERO IS PART OF THE DIAL ────────────────────────────────────
        // JoyRaptor: "I was trying to drag on the actual hero, and that didn't work."
        //
        // Of course he was — the hero IS the room the carousel is pointing at, so it is the
        // biggest and most obvious thing to push. Only the word strip listened, which made
        // the picture look like a separate, inert thing that merely reported the dial's
        // state. Horizontal drags on it are handed to the strip, so the two behave as one
        // control; a tap still enters, because a tap was never ambiguous.
        hero.setOnTouchListener(heroSwipe());
        if (recentsRow != null && drawingRowShown != (r.id == ROOM_JOYBRUSH)) paintRecents();
        // Motion.press is NOT called on the hero, and must not be: it installs its own
        // OnTouchListener, and a View has room for exactly one. It was being set five lines
        // after heroSwipe() and silently replacing it, which is why dragging the hero kept
        // opening the room no matter what the drag logic did — the drag logic was never
        // attached. The press feedback lives inside heroSwipe instead.
    }

    /**
     * The hero's quiet "New", for the room the carousel is pointing at. What it does today:
     *
     * <ul>
     *   <li>Joy Brush: a new drawing.</li>
     *   <li>Capture: the camera.</li>
     *   <li>Studio: the Library on its Projects view, with the new-project sheet already open.</li>
     *   <li>Viz Lab: the room on a new, empty look (VisLab needs no project).</li>
     *   <li>Avatar: a new character in Avatar Studio (the room menu's Create new avatar).</li>
     *   <li>Sprite Lab: the picture picker over a new sheet in a new project of its own. (It was the list of
     *       projects, and with none yet a newcomer was asked for a video: spfirst.py, 12-23.)</li>
     * </ul>
     */
    private void startNewInRoom() {
        Room r = room();
        if (r.id == ROOM_JOYBRUSH) { openDrawing(null); return; }
        if (r.id == ROOM_CAPTURE) { routeTab(TAB_CAPTURE); return; }
        if (r.id == ROOM_VIZ) { startNewVisual(); return; }
        if (r.id == ROOM_TEXTLAB) {
            startActivity(new Intent(requireContext(), cc.joycreator.textlab.TextLabActivity.class));
            return;
        }
        if (r.id == ROOM_AVATAR) {                                   // a new character (the first ever: the three ways to start)
            cc.joycreator.avatar.NewCharacterDoor.open(requireActivity());
            return;
        }
        if (r.id == ROOM_SPRITE) { newSheet(); return; }
        openProjects(r.id == ROOM_STUDIO);
    }

    /** A new sprite sheet: its picture is asked for at once, and its project is made when there is one. A double tap opens one. */
    private void newSheet() {
        if (!com.fadcam.ui.library.OpenOnce.ok()) return;
        startActivity(new Intent(requireContext(), com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity.class)
                .putExtra(com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity.EXTRA_NEW_PROJECT, true));
    }

    /** Viz Lab on a new, empty look (VisLab needs no project): its New, the hero's New and the New row's chip. */
    private void startNewVisual() {
        startActivity(new Intent(requireContext(), com.fadcam.vislab.room.VisLabActivity.class)
                .putExtra(com.fadcam.vislab.room.VisLabActivity.EXTRA_NEW_LOOK, true));
    }

    // ── CAP-OVL: the floating screen-recording overlay ─────────────────────────────────
    // The owner's favourite early feature, the bubble that records the screen over any app
    // (AnnotationService), had one switch left: the classic Capture home, which the new
    // Capture tab replaced. It lives here now, beside New, in the Capture room only. A tap
    // starts it (asking for "Display over other apps" first if needed); a tap while it is
    // running puts it away, the same as the old Menu switch going off.

    /** The floating recorder with its menu open: the screen, the webcam, the sound bars and the red button over anything. */
    private void floatingMenu() {
        menuWanted = !com.fadcam.fadrec.ui.OverlayLauncher.canDraw(requireContext());
        if (menuWanted) {
            com.fadcam.fadrec.ui.OverlayLauncher.explainThenAsk(requireContext(), overlayPermission);
            return;
        }
        com.fadcam.fadrec.ui.OverlayLauncher.startWithMenu(requireContext());
        sayWhatRecords();
        paintOverlayPill(true);
        paintOverlaySoon();
    }

    /** Said once: five round buttons over the page say little to somebody who never saw them. */
    private void sayWhatRecords() {
        if (!com.fadcam.ui.lobby.comic.ComicPrefs.once(requireContext(), "recorder")) return;
        com.fadcam.ui.dialogkit.JoyToast.makeText(requireContext(), R.string.capture_first_recorder, com.fadcam.ui.dialogkit.JoyToast.LENGTH_LONG).show();
    }

    /** Android was asked for the recorder from the red corner: it comes up with its menu open. */
    private boolean menuWanted;

    /** Back from Android's overlay page: start if it was allowed. */
    private final androidx.activity.result.ActivityResultLauncher<Intent> overlayPermission =
            registerForActivityResult(
                    new androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        if (!isAdded()) return;
                        boolean on = com.fadcam.fadrec.ui.OverlayLauncher.onPermissionResult(requireContext());
                        if (on && menuWanted) {
                            com.fadcam.ui.lobby.comic.ComicPrefs.setFilmed(requireContext(), com.fadcam.ui.lobby.comic.CaptureFirst.Way.SCREEN.key);
                            com.fadcam.fadrec.ui.OverlayLauncher.startWithMenu(requireContext());
                            sayWhatRecords();
                        }
                        menuWanted = false;
                        paintOverlaySoon();
                    });

    private void toggleOverlay() {
        menuWanted = false;
        com.fadcam.fadrec.ui.OverlayLauncher.Step step =
                com.fadcam.fadrec.ui.OverlayLauncher.toggle(requireContext(), overlayPermission);
        if (step != com.fadcam.fadrec.ui.OverlayLauncher.Step.ASK_PERMISSION) {
            paintOverlayPill(step == com.fadcam.fadrec.ui.OverlayLauncher.Step.START);
        }
        paintOverlaySoon();
    }

    /** The service starts and stops a moment after the call: paint again once it has. */
    private void paintOverlaySoon() {
        View root = getView();
        if (root != null) root.postDelayed(() -> { if (isAdded()) paintOverlayPill(); }, 900);
    }

    private void paintOverlayPill() {
        paintOverlayPill(com.fadcam.fadrec.ui.OverlayLauncher.isRunning());
    }

    /** The switch in the top bar, whatever room is showing. Off: grey like the search beside it. On: solid cyan, icon cut out. */
    private void paintOverlaySwitch(@NonNull View root, boolean on) {
        View box = root.findViewById(R.id.lobby_overlay_switch);
        android.widget.ImageView icon = root.findViewById(R.id.lobby_overlay_switch_icon);
        if (box == null || icon == null) return;
        icon.setColorFilter(on ? Studio.GROUND : comic != null ? Studio.INK : Studio.INK_FAINT);
        if (on) {
            android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
            d.setCornerRadius(dp(999));
            d.setColor(Studio.ARMED);
            icon.setBackground(d);
        } else {
            icon.setBackground(null);
        }
        String says = getString(on ? R.string.lobby_a11y_overlay_on : R.string.lobby_a11y_overlay_off);
        box.setContentDescription(says);
        box.setSelected(on);
        androidx.appcompat.widget.TooltipCompat.setTooltipText(box, says);
    }

    /** Shown in the Capture room only. Off: a quiet outline. On: solid cyan, icon and word cut out of it. */
    private void paintOverlayPill(boolean on) {
        View root = getView();
        if (root == null) return;
        paintOverlaySwitch(root, on);
        if (rooms.isEmpty()) return;
        View pill = root.findViewById(R.id.lobby_hero_overlay);
        if (pill == null) return;
        boolean show = room().id == ROOM_CAPTURE;
        pill.setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) return;
        int ink = on ? Studio.GROUND : Studio.INK_FAINT;
        ((android.widget.ImageView) root.findViewById(R.id.lobby_hero_overlay_icon)).setColorFilter(ink);
        ((TextView) root.findViewById(R.id.lobby_hero_overlay_label)).setTextColor(ink);
        if (on) {
            android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
            d.setCornerRadius(dp(999));
            d.setColor(Studio.ARMED);
            pill.setBackground(d);
        } else {
            pill.setBackground(strokePill(Studio.alpha(Studio.INK, 0x33), dp(999)));
        }
        String says = getString(on ? R.string.lobby_a11y_overlay_on : R.string.lobby_a11y_overlay_off);
        pill.setContentDescription(says);
        androidx.appcompat.widget.TooltipCompat.setTooltipText(pill, says);
    }

    /** A pill that is only an outline — available, and clearly not the primary. */
    private android.graphics.drawable.GradientDrawable strokePill(int stroke, int radiusPx) {
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
        d.setCornerRadius(radiusPx);
        d.setColor(0x00000000);
        d.setStroke(Math.max(1, dp(1)), stroke);
        return d;
    }

    /** Where the hero, its action and the active marquee word take you. */
    private void enterRoom() {
        Room r = room();

        // "Carry on" names a PROJECT, so it must open that project. Routing to the project
        // LIST would be a button that lies: it says the name of the thing and then hands you
        // a list containing it. Caught by driving the screen rather than by reading it.
        if (r.id == ROOM_STUDIO && !projects.isEmpty()) {
            if (com.fadcam.ui.library.OpenOnce.ok()) openProject(projects.get(0).id);
            return;
        }

        if (r.tab == TAB_STUDIO) { openProjects(true); return; }   // empty Studio: "Start one" starts one
        if (r.tab >= 0) { routeTab(r.tab); return; }

        // The Avatar hero shows the character the room was left on: back to it (and its scene), never an app picker.
        if (r.id == ROOM_AVATAR && avatarShown != null) {
            startActivity(avatarShown.intent(requireContext()));
            return;
        }
        // The hero names a sheet or character: the same thing must open, the way the Library opens it.
        if (heroPart != null && getActivity() != null
                && (r.id == ROOM_SPRITE || r.id == ROOM_AVATAR)
                && com.fadcam.ui.library.LibraryGlance.open(getActivity(), heroPart)) {
            return;
        }

        if (r.id == ROOM_VIZ) {                                      // VisLab: its own room (VISLAB_20261016)
            startActivity(new Intent(requireContext(), com.fadcam.vislab.room.VisLabActivity.class));
            return;
        }
        if (r.id == ROOM_TEXTLAB) {                                  // TextLab: its own room, on the last look
            cc.joycreator.textlab.TlLobbyHero.Shown h = cc.joycreator.textlab.TlLobbyHero.read(requireContext());
            Intent i = new Intent(requireContext(), cc.joycreator.textlab.TextLabActivity.class);
            if (h != null && !h.key.isEmpty()) i.putExtra(cc.joycreator.textlab.TextLabActivity.EXTRA_LOOK_ID, h.key);
            startActivity(i);
            return;
        }

        int idx = r.id;
        if (idx == ROOM_JOYBRUSH) {                                  // Joy Brush: the last drawing, or a new one
            try {
                openDrawing(cc.joycreator.joybrush.android.library.DrawingLibrary.lastOpened(requireContext()));
                return;
            } catch (Exception e) {
                FLog.w("Lobby", "enterRoom failed for " + r.title, e);
            }
        }
        try {
            if (idx == ROOM_SPRITE) {                                // no sheet to go back to: a new one
                newSheet();
                return;
            }
            if (idx == ROOM_AVATAR) {   // the new character room (AVA-1); the older room stays in the code
                startActivity(new Intent(requireContext(), cc.joycreator.avatar.AvatarRoomActivity.class));
                return;
            }
        } catch (Exception e) {
            FLog.w("Lobby", "enterRoom failed for " + r.title, e);
        }
        // A room that would not open: the Library's Projects view is the honest fallback.
        openProjects(false);
    }

    /** Joybot's destination: the chat, with whatever you last touched for context. */
    private void openAssistant() {
        Intent i = new Intent(requireContext(),
                com.fadcam.ui.faditor.ai.ChatAssistantActivity.class);
        if (!projects.isEmpty()) {
            i.putExtra(com.fadcam.ui.faditor.ai.ChatAssistantActivity.EXTRA_PROJECT_ID,
                    projects.get(0).id);
        }
        i.putExtra(com.fadcam.ui.faditor.ai.ChatAssistantActivity.EXTRA_ROOM, "LOBBY");
        // Tapped while glowing: he opens by saying the idea he had.
        i.putExtra(com.fadcam.ui.faditor.ai.ChatAssistantActivity.EXTRA_FROM_PULSE, joybot.hasIdea());
        joybot.setHasIdea(false);
        // He flies out of this button (owner's arrival picks, 15 Nov).
        // On a wide window the chat stands inside the app's screen (TAB-1 K7b): the lobby beside it stays live.
        com.fadcam.ui.faditor.ai.RoomChat.open(requireActivity(), joybot, i);
    }

    /** Joybot changed something with his chat beside the lobby (TAB-1 K7b): read the projects and recents again. */
    @Override
    public void afterJoybot() {
        if (isAdded()) reloadAsync();
    }

    /** Joybot breathes when he has an idea about your newest project that you haven't seen. */
    private void refreshJoybotIdea() {
        if (joybot == null) return;
        com.fadcam.ui.faditor.ai.joybot.JoybotPulse.light(joybot,
                projects.isEmpty() ? null : projects.get(0).id,
                com.fadcam.ui.faditor.ai.joybot.IdeaEngine.Room.LOBBY);
    }

    private void routeTab(int position) {
        if (getActivity() instanceof MainActivity) {
            MainActivity m = (MainActivity) getActivity();
            // Capture asks for the camera and microphone on the way in (SHELL-36), not at startup.
            if (position == TAB_CAPTURE) m.openCapture();
            else m.switchFragment(position, true);
        }
    }

    /** The new Library (every kind of thing), over the lobby. The classic Records tab stays one tap away in its menu. */
    private void openLibrary(boolean focusSearch) {
        if (getActivity() != null) com.fadcam.ui.library.LibraryFragment.open(getActivity(), focusSearch);
    }

    /**
     * New, Import: the phone's own file picker, then the picks go where a share into Joy Creator
     * goes (ShareInActivity: the Assets folder or the top of the Joy Creator folder, readable
     * names, no second copy). Before 10-28 the chip only opened the Library and imported nothing.
     */
    private final androidx.activity.result.ActivityResultLauncher<String[]> importPicker =
            registerForActivityResult(
                    new androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments(),
                    this::onImportPicked);

    /** A new film begins over the lobby, in Studio's own picture; its beginnings used to come up over an empty Library. */
    private com.fadcam.ui.studio.NewProjectFlow newFilm;

    @Override
    public void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        newFilm = new com.fadcam.ui.studio.NewProjectFlow(this, null);
        getChildFragmentManager().registerFragmentLifecycleCallbacks(new androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks() {
            @Override
            public void onFragmentDestroyed(@NonNull androidx.fragment.app.FragmentManager fm, @NonNull androidx.fragment.app.Fragment f) {
                if (comic != null && f instanceof androidx.fragment.app.DialogFragment) comic.answered();
            }
        }, false);
    }

    private void openImport() {
        try {
            importPicker.launch(new String[]{"image/*", "video/*", "audio/*"});
        } catch (android.content.ActivityNotFoundException e) {
            openLibrary(false);   // no picker on this phone: the Library still has Browse device
        }
    }

    private void onImportPicked(@Nullable java.util.List<android.net.Uri> uris) {
        if (uris == null || uris.isEmpty() || getContext() == null) return;
        android.content.Intent in = new android.content.Intent(requireContext(),
                com.fadcam.joyfolder.studio.ShareInActivity.class);
        in.setAction(android.content.Intent.ACTION_SEND_MULTIPLE);
        in.setType("*/*");
        in.putParcelableArrayListExtra(android.content.Intent.EXTRA_STREAM, new java.util.ArrayList<>(uris));
        in.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(in);
    }

    /** The Library on its Projects chip (the classic Studio list stays in its menu); {@code startNew} opens the new-project sheet over it. */
    private void openProjects(boolean startNew) {
        if (getActivity() != null) com.fadcam.ui.library.LibraryFragment.open(getActivity(),
                com.fadcam.ui.library.LibraryKind.PROJECTS, startNew);
    }

    /** The new Settings hub, over the lobby. The classic Settings tab stays one tap away as its last row. */
    private void openSettings() {
        if (getActivity() != null) com.fadcam.ui.settingshub.SettingsHubFragment.open(getActivity(), false);
    }

    /**
     * Hidden recycle bin: long-hold on the upper-left logo banner opens the trash
     * overlay. Same contract as the old Faditor main window's center-top button hold
     * (see {@code HomeFragment.setupAppLogoLongPressListener}): haptic tick, then
     * Recently deleted.
     */
    private void openHiddenTrash(View anchor) {
        try {
            anchor.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        } catch (Exception ignored) { }
        FLog.i("Lobby", "Logo banner long-pressed. Opening Recently deleted.");
        try {
            // Recently deleted lists the classic Trash's recordings too; every way in lands there.
            com.fadcam.ui.trash.RecentlyDeletedFragment.open(requireActivity());
        } catch (Exception e) {
            FLog.e("Lobby", "Failed to open hidden trash.", e);
        }
    }

    // ── carry on ────────────────────────────────────────────────────────────

    /**
     * The recents row is DELIBERATELY MIXED — a project beside a sheet beside an export, in
     * the order you touched them. That is what makes it fast, and it is also what makes it
     * unreadable without a tell, which is what the corner cut is for.
     */
    /** Whether the row is showing drawings (the Joy Brush room) rather than the mixed recents. */
    private boolean drawingRowShown;

    private void paintRecents() {
        if (recentsRow == null) return;
        if (comic != null) { paintComic(); return; }
        // The same cards again (each read of the phone ends here): left standing, not taken down and slid in anew.
        String says = rowSays();
        if (says != null && says.equals(rowSays)) { paintLibraryCount(); return; }
        rowSays = says;
        recentsRow.removeAllViews();
        drawingRowShown = !rooms.isEmpty() && room().id == ROOM_JOYBRUSH;
        View door = getView() == null ? null : getView().findViewById(R.id.lobby_library_door);
        TextView label = getView() == null ? null : getView().findViewById(R.id.lobby_library_label);
        if (drawingRowShown) {
            if (label != null) label.setText(R.string.lobbyv2_drawings);
            if (door != null) door.setOnClickListener(b -> openAllDrawings());
            paintLibraryCount();
            int jbA = room().gradA, jbB = room().gradB;
            recentsRow.addView(newDrawingCard(jbA, jbB));
            int n = Math.min(drawings.size(), 10);
            for (int i = 0; i < n; i++) {
                cc.joycreator.joybrush.android.library.DrawingLibrary.Drawing d = drawings.get(i);
                Recent item = new Recent(d.name, Kind.DRAWING, d.thumbPath, d.modified, jbA, jbB, null);
                item.drawingFile = d.file;
                View card = recentCard(item);
                recentsRow.addView(card);
                Motion.enter(card, i + 1);
            }
            return;
        }
        if (label != null) label.setText(R.string.lobby_library);
        if (door != null) door.setOnClickListener(b -> openLibrary(false));

        // The Library's own count, not this row's: the row is recents, the number is the Library.
        paintLibraryCount();

        if (recents.isEmpty()) {
            // Not read yet: say nothing rather than "Nothing yet", which may be false a moment later.
            // Its line is kept free, so the buttons under it stay where they are when it comes.
            TextView none = new TextView(requireContext());
            none.setText(!recentsComplete ? "" : getString(folderAway ? R.string.library_empty_away : R.string.lobbyv2_nothing_yet));
            none.setTextColor(DIMMER);
            none.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            none.setPadding(0, dp(16), 0, dp(16));
            recentsRow.addView(none);
            return;
        }

        List<Recent> shown = shownRecents();
        for (int i = 0; i < shown.size(); i++) {
            View card = recentCard(shown.get(i));
            recentsRow.addView(card);
            Motion.enter(card, i);
        }
    }

    /**
     * The kind a card counts as when the row gives each kind a slot: projects, drawings, sheets, characters, VisLab
     * looks and TextLab looks each their own; every recording, export and picture shares one.
     */
    /** The room icon a picture-less card's stand-in wears, or 0 for kinds that always have a picture. */
    @androidx.annotation.DrawableRes
    private static int placeholderIcon(Kind k) {
        switch (k) {
            case LOOK:      return com.fadcam.studiokit.R.drawable.ic_room_vislab;
            case TEXT_LOOK: return com.fadcam.studiokit.R.drawable.ic_room_textlab;
            case SHEET:     return com.fadcam.studiokit.R.drawable.ic_room_spritelab;
            case CHARACTER: return com.fadcam.studiokit.R.drawable.ic_room_avatar;
            case PROJECT:   return com.fadcam.studiokit.R.drawable.ic_room_studio;
            default:        return 0;
        }
    }

    /** What {@link #paintRecents} would put in the row, as words: the row that says the same is not painted again. Null: paint it. */
    @Nullable
    private String rowSays() {
        if (rooms.isEmpty() || room().id == ROOM_JOYBRUSH || recents.isEmpty()) return null;
        StringBuilder s = new StringBuilder();
        for (Recent r : shownRecents()) {
            if (r.thumbUri != null && UNREADABLE.contains(r.thumbUri)) return null;      // try its picture again
            s.append(r.kind).append('|').append(r.name).append('|').append(ago(r.when)).append('|').append(r.thumbUri).append('|').append(r.sheet)
                    .append('|').append(r.projectId).append('|').append(r.drawingFile).append('|').append(r.image);
            // a drawing's picture is written again in place
            if (r.thumbUri != null && r.thumbUri.startsWith("/")) s.append('|').append(new File(r.thumbUri).lastModified());
            if (r.projectId != null) s.append('|').append(com.fadcam.joyfolder.studio.StudioMirror.outside(requireContext(), r.projectId) != null);
            if (r.libraryItem != null) s.append('|').append(r.libraryItem.key).append(r.libraryItem.modified);
            s.append('\n');
        }
        return s.toString();
    }

    @Nullable private String rowSays;
    /** Pictures that would not open the last time they were tried. */
    private static final java.util.Set<String> UNREADABLE = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** DR2-c: the newest of each kind gets a slot (Settings can put back the old "newest ten"). */
    @NonNull
    private List<Recent> shownRecents() {
        return RecentSlots.pick(recents, RecentSlots.CAP, r -> slotOf(r.kind), RecentsPrefs.mode(requireContext()));
    }

    // ── the lobby as it was last seen (LobbyMemory) ─────────────────────────

    /** The first lobby of this run of the app starts from the last one of the run before. */
    private void recall() {
        if (lastProjects != null || lastDrawings != null || lastRecents != null) return;
        LobbyNote n = LobbyMemory.last(requireContext());
        if (n == null) return;
        List<ProjectStorage.ProjectSummary> p = new ArrayList<>();
        for (LobbyNote.Project x : n.projects) p.add(new ProjectStorage.ProjectSummary(x.id, x.name, x.created, x.modified, x.video, x.cover).lookedAt(x.used));
        List<cc.joycreator.joybrush.android.library.DrawingLibrary.Drawing> d = new ArrayList<>();
        for (LobbyNote.Drawing x : n.drawings) {
            d.add(cc.joycreator.joybrush.android.library.DrawingLibrary.noted(x.file, x.name, x.modified, x.thumb));
        }
        List<Recent> cards = new ArrayList<>(), parts = new ArrayList<>();
        for (LobbyNote.Card c : n.cards) {
            Recent r;
            if (c.part != null) {
                r = partRecent(c.part);
                parts.add(r);
            } else {
                Kind k;
                try { k = Kind.valueOf(c.kind); } catch (IllegalArgumentException other) { continue; }
                int[] g = gradOf(k);
                r = new Recent(c.name, k, c.thumb, c.when, g[0], g[1], c.project);
                r.drawingFile = c.drawing;
                r.image = c.image;
                r.category = c.category;
            }
            cards.add(r);
        }
        lastProjects = p;
        lastDrawings = d;
        lastRecents = cards;
        partRecents = parts;
        libraryItems = n.libraryItems;
        folderAway = n.folderAway;
        filmed = n.filmed;
    }

    /** Puts the lobby away as it shows now, for the next start of the app. */
    private void remember() {
        if (!recentsComplete || lastProjects == null || lastDrawings == null || !isAdded()) return;
        LobbyNote n = new LobbyNote();
        for (ProjectStorage.ProjectSummary p : lastProjects) {
            LobbyNote.Project x = new LobbyNote.Project();
            x.id = p.id; x.name = p.name; x.created = p.createdAt; x.modified = p.lastModified; x.used = p.usedAt; x.video = p.videoUri; x.cover = p.coverUri;
            n.projects.add(x);
        }
        for (cc.joycreator.joybrush.android.library.DrawingLibrary.Drawing d : lastDrawings) {
            LobbyNote.Drawing x = new LobbyNote.Drawing();
            x.file = d.file; x.name = d.name; x.modified = d.modified; x.thumb = d.thumbPath;
            n.drawings.add(x);
        }
        for (Recent r : shownRecents()) {
            LobbyNote.Card c = new LobbyNote.Card();
            c.kind = r.kind.name(); c.name = r.name; c.thumb = r.thumbUri; c.when = r.when; c.project = r.projectId;
            c.drawing = r.drawingFile; c.image = r.image; c.category = r.category; c.part = r.libraryItem;
            n.cards.add(c);
        }
        n.libraryItems = libraryItems;
        n.folderAway = folderAway;
        n.filmed = filmed;
        final android.content.Context app = requireContext().getApplicationContext();
        DATA_IO.execute(() -> LobbyMemory.keep(app, n));
    }

    /** The colours of a card's cut corner: the room it was made in. */
    @NonNull
    private int[] gradOf(@NonNull Kind k) {
        switch (k) {
            case PROJECT: return new int[]{G_STUDIO_A, G_STUDIO_B};
            case DRAWING: {
                cc.joycreator.joybrush.android.Palette jb = cc.joycreator.joybrush.android.JbColors.palette(requireContext());
                return new int[]{jb.getRoomStart(), jb.getRoomEnd()};
            }
            case SCREEN: case RECORDING: return new int[]{G_CAPTURE_A, G_CAPTURE_B};
            case STREAM: return new int[]{G_SOUND_A, G_SOUND_B};
            default: return new int[]{G_LIBRARY_A, G_LIBRARY_B};
        }
    }

    private static Kind slotOf(Kind k) {
        switch (k) {
            case PROJECT: case DRAWING: case SHEET: case CHARACTER: case LOOK: case TEXT_LOOK: return k;
            default: return Kind.RECORDING;
        }
    }

    // ── the Library's own numbers ───────────────────────────────────────────
    // "N ITEMS" is read and counted by the Library itself (LibraryGlance: its LibrarySource and
    // LibraryFilter), so it is the number on the Library's All chip, never this row's length.

    @Nullable private com.fadcam.ui.library.LibraryGlance libraryGlance;
    /** The Library's count from its last full read, or -1 before the first; kept across visits. */
    private static int libraryItems = -1;
    /** LIB-MESS (12-23): the last full read could not reach the Joy Creator folder, so an empty row is not "nothing yet". */
    private static boolean folderAway;
    /** Something has been filmed or photographed with Capture (the last Library read). */
    private static boolean filmed;
    /** The Library's newest sprite sheet and character, for the Sprite Lab and Avatar heroes. */
    @Nullable private static com.fadcam.ui.library.LibraryItem newestSheet, newestCharacter;
    /** True once a Library read has landed, so "no sheet" means none rather than "not read yet". */
    private static boolean glanceRead;
    /** The sheet or character the hero is naming right now, if any (paintHero sets it). */
    @Nullable private com.fadcam.ui.library.LibraryItem heroPart;
    /** The character Avatar Studio was left on, when the Avatar hero shows it (paintHero sets it). */
    @Nullable private cc.joycreator.avatar.AvatarLobbyHero.Shown avatarShown;

    private void loadGlance() {
        if (libraryGlance == null) libraryGlance = new com.fadcam.ui.library.LibraryGlance(requireContext());
        libraryGlance.load(g -> {
            if (!isAdded() || getView() == null) return;
            if (g.count >= 0) {
                libraryItems = g.count;
                folderAway = g.folderAway;
                filmed = g.filmed;
            }
            glanceRead = true;
            newestSheet = g.newestSheet;
            newestCharacter = g.newestCharacter;
            List<Recent> parts = new ArrayList<>();
            for (com.fadcam.ui.library.LibraryItem it : g.recentParts) parts.add(partRecent(it));
            partRecents = parts;
            // Fold them into the row only once the row is read, so "Nothing yet" is never said early
            // and a half-read list is never shown as the whole; the row's own read folds them in too.
            if (recentsComplete) {
                recents = withParts(recents);
                lastRecents = recents;
                paintRecents();
                remember();
            }
            paintLibraryCount();
            if (!rooms.isEmpty() && (room().id == ROOM_SPRITE || room().id == ROOM_AVATAR
                    || g.count >= 0 && demoClip(room()) != null)) paintHero();
        });
    }

    /** The Library row's number: drawings in the Joy Brush room, the Library's own count elsewhere. */
    private void paintLibraryCount() {
        if (libraryCount == null) return;
        if (drawingRowShown) {
            libraryCount.setText(getResources().getQuantityString(
                    R.plurals.lobbyv2_drawing_count, drawings.size(), drawings.size()));
        } else {
            libraryCount.setText(libraryItems < 0 || folderAway && libraryItems == 0 ? "" : getResources().getQuantityString(
                    R.plurals.library_count, libraryItems, libraryItems));
        }
    }

    /** "+ New drawing", first in the Joy Brush row, in the room's own gradient. */
    private View newDrawingCard(int gradA, int gradB) {
        FrameLayout card = new FrameLayout(requireContext());
        card.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{gradA, gradB}));
        ((GradientDrawable) card.getBackground()).setCornerRadius(dp(12));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(RECENT_CARD_DP), dp(RECENT_THUMB_DP));
        clp.setMarginEnd(dp(9));
        card.setLayoutParams(clp);
        TextView plus = new TextView(requireContext());
        plus.setText(R.string.lobbyv2_new_card);
        plus.setTextColor(onRoom(requireContext()));
        plus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        Type.body(plus, Type.SEMIBOLD);
        plus.setGravity(Gravity.CENTER);
        card.addView(plus, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        card.setContentDescription(getString(R.string.lobbyv2_new_drawing));
        if (android.os.Build.VERSION.SDK_INT >= 26) card.setTooltipText(getString(R.string.lobbyv2_new_drawing_hold));
        card.setOnClickListener(v -> openDrawing(null));
        // EVD-q: a tap is a screen-size drawing at once; a hold asks the page size first.
        card.setOnLongClickListener(v -> {
            startActivity(cc.joycreator.joybrush.android.picture.NewDrawingActivity.atSize(requireContext()));
            return true;
        });
        Motion.press(card);
        return card;
    }

    /**
     * A one-line, end-ellipsized label that would lose its end steps down half a point at a time, to {@code minSp},
     * before the ellipsis is allowed to show. Only ever shrinks, so it settles.
     */
    private void fitOneLine(@NonNull TextView tv, float minSp) {
        tv.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            android.text.Layout lay = tv.getLayout();
            if (lay == null || lay.getEllipsisCount(0) == 0) return;
            float sp = tv.getTextSize() / tv.getResources().getDisplayMetrics().scaledDensity;
            if (sp > minSp + 0.05f) tv.post(() -> tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(minSp, sp - 0.5f)));
        });
    }

    private View recentCard(Recent item) {
        LinearLayout card = new LinearLayout(requireContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(pill(PANEL, dp(12)));
        card.setClipToOutline(true);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(RECENT_CARD_DP),
                ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.setMarginEnd(dp(9));
        card.setLayoutParams(clp);

        FrameLayout thumbWrap = new FrameLayout(requireContext());
        thumbWrap.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(RECENT_THUMB_DP)));

        ImageView thumb = new ImageView(requireContext());
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.setBackgroundColor(Studio.LANE_B);
        // DR2-c: a VisLab look keeps no picture of its own in the folder, so its card was an empty grey box. A card
        // with no picture shows the room's designed stand-in (the hero's), which a real picture replaces if one lands.
        if (item.thumbUri == null || item.thumbUri.isEmpty()) {
            int icon = placeholderIcon(item.kind);
            if (icon != 0) thumb.setImageDrawable(new LobbyHeroPlaceholder(item.gradA, item.gradB,
                    androidx.core.content.ContextCompat.getDrawable(requireContext(), icon)));
        }
        if (item.sheet != null) loadSheetInto(thumb, item.thumbUri, item.sheet);
        else loadThumbInto(thumb, item.thumbUri);
        thumbWrap.addView(thumb, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // THE CORNER CUT. A solid diagonal in the room's gradient. No badge, no label, no
        // icon: the corner is already dead space, and colour is the fastest thing the eye
        // resolves. Aqua means project; pink-to-violet will mean sheet.
        View cut = new View(requireContext());
        cut.setBackground(new CornerCut(item.gradA, item.gradB));
        FrameLayout.LayoutParams cutLp = new FrameLayout.LayoutParams(dp(24), dp(24));
        cutLp.gravity = Gravity.BOTTOM | Gravity.END;
        thumbWrap.addView(cut, cutLp);
        // The yellow dot: this project links to files outside the Joy Creator folder (the project
        // list's dot brings them in; here it only says so).
        if (item.projectId != null
                && com.fadcam.joyfolder.studio.StudioMirror.outside(requireContext(), item.projectId) != null) {
            TextView dot = new TextView(requireContext());
            dot.setText("●");
            dot.setTextColor(Studio.CAREFUL);
            dot.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.gravity = Gravity.TOP | Gravity.END;
            dlp.setMargins(0, dp(4), dp(7), 0);
            thumbWrap.addView(dot, dlp);
        }
        card.addView(thumbWrap);

        TextView name = new TextView(requireContext());
        name.setText(item.name);
        name.setTextColor(INK);
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        // A project's own name is something you READ, so it is the body face, not the
        // display one. Archivo down here would make every card shout.
        Type.body(name, Type.SEMIBOLD);
        name.setMaxLines(1);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setPadding(dp(8), dp(6), dp(8), 0);
        card.addView(name);

        TextView meta = new TextView(requireContext());
        meta.setText(getString(R.string.lobbyv2_card_meta, kindWords(item.kind), ago(item.when)));
        meta.setTextColor(DIMMER);
        meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 8f);
        // Duration and date are machine facts, so they get the mono — and because it is
        // mono, 2:05 and 12:05 occupy the same column and the cards stop looking ragged.
        Type.mono(meta, Type.MEDIUM);
        meta.setMaxLines(1);
        meta.setSingleLine(true);
        meta.setEllipsize(android.text.TextUtils.TruncateAt.END);
        meta.setPadding(dp(8), dp(1), dp(8), dp(8));
        card.addView(meta);
        fitOneLine(meta, 6.5f);   // the tablet cut "just now" to "just no" (12-09 emulator)

        // The card is one control and its children are its description, not four
        // separate announcements. Name, what kind of thing it is, and how long ago.
        card.setContentDescription(getString(R.string.lobby_a11y_recent,
                item.name, kindWords(item.kind), ago(item.when)));
        androidx.appcompat.widget.TooltipCompat.setTooltipText(card, card.getContentDescription());
        card.setOnClickListener(v -> openRecent(item));
        Motion.press(card);
        return card;
    }

    /** What a recent thing opens: its own room on it, or the Library's viewer. */
    private void openRecent(Recent item) {
            if (!com.fadcam.ui.library.OpenOnce.ok()) return;
            if (item.drawingFile != null) { openDrawing(item.drawingFile); return; }
            if (item.libraryItem != null) {
                // A sheet, character or look opens exactly as its Library card does (Sprite Lab on
                // that sheet, Avatar Studio, VisLab on that look); false means nothing opens it here.
                if (getActivity() != null
                        && com.fadcam.ui.library.LibraryGlance.open(getActivity(), item.libraryItem)) return;
                openLibrary(false);
                return;
            }
            if (item.projectId != null) { openProject(item.projectId); return; }
            // A recording, export or picture plays in the Library's own viewer, the same as
            // its Library card (SHELL-02, 11-15). Not the editor: that would silently create a
            // project. Only something with no file link falls back to the Library.
            if (item.thumbUri != null && getActivity() != null
                    && com.fadcam.ui.library.LibraryGlance.openMedia(getActivity(), item.thumbUri,
                            item.image, item.category, item.name)) return;
            openLibrary(false);
    }


    /**
     * ONE ROW, MANY KINDS.
     *
     * <p>The recents row is deliberately mixed - a project beside a recording beside an
     * export, in the order you touched them. That is what makes it fast to use, and it is
     * also exactly what makes it unreadable without a tell, which is the whole reason the
     * corner cut exists. A row of nothing but projects would have made the cut decoration;
     * a mixed row makes it information.</p>
     */
    private static final class Recent {
        final String name, thumbUri;
        final Kind kind;
        final long when;
        final int gradA, gradB;
        @Nullable final String projectId;
        /** A Joy Brush drawing's file, when this card is one. */
        @Nullable String drawingFile;
        /** The Library's own item, when this card is a sheet, character or VisLab look: opened as the Library opens it. */
        @Nullable com.fadcam.ui.library.LibraryItem libraryItem;
        /** A moving preview sheet's file name ({@code <name>.5x4.sprite.webp}): the card plays it, never shows it whole. */
        @Nullable String sheet;
        /** A recording, export or picture: true when it is a still (opens the picture viewer, not the player). */
        boolean image;
        /** The recorder's category name (CAMERA, SCREEN...), handed to the player as the Library hands it. */
        @Nullable String category;

        Recent(String name, Kind kind, String thumbUri, long when,
               int gradA, int gradB, @Nullable String projectId) {
            this.name = name; this.kind = kind; this.thumbUri = thumbUri;
            this.when = when; this.gradA = gradA; this.gradB = gradB;
            this.projectId = projectId;
        }
    }

    private List<Recent> recents = new ArrayList<>();
    /** True once a full list (projects, drawings AND recordings) has been read, so "Nothing yet" is never said early. */
    private boolean recentsComplete;
    /** Bumped by every recents read, so an older scan that lands late is dropped. */
    private int recentsGeneration;

    /** What a recents card is. Decided here, worded in strings_lobby_v2.xml. */
    private enum Kind {
        PROJECT(R.string.lobbyv2_kind_project),
        DRAWING(R.string.lobbyv2_kind_drawing),
        EXPORT(R.string.lobbyv2_kind_export),
        SCREEN(R.string.lobbyv2_kind_screen),
        PHOTO(R.string.lobbyv2_kind_photo),
        STREAM(R.string.lobbyv2_kind_stream),
        RECORDING(R.string.lobbyv2_kind_recording),
        MINI_APP(R.string.lobbyv2_kind_mini_app),
        VIDEO(R.string.lobbyv2_kind_video),
        PICTURE(R.string.lobbyv2_kind_picture),
        SHEET(R.string.lobbyv2_kind_sheet),
        CHARACTER(R.string.lobbyv2_kind_character),
        LOOK(R.string.lobbyv2_kind_look),
        /** Worded with the wing's one name ({@code lobby_room_textlab}), so renaming TextLab is one line. */
        TEXT_LOOK(R.string.lobbyv2_kind_text_look);

        final int label;

        Kind(int label) { this.label = label; }
    }

    /** Room gradients, reused so a card's corner matches the room that made it. */
    // ROOM_STUDIO, not GO. They hold the same value and always will — the Studio room's
    // identity IS the go colour, which is the joke — but they are different ROLES, and
    // naming the room by the action token is how a room quietly repaints itself the next
    // time the primary action changes.
    private static final int G_STUDIO_A  = Studio.ROOM_STUDIO,  G_STUDIO_B  = Studio.GO_END;
    private static final int G_CAPTURE_A = Studio.ROOM_CAPTURE, G_CAPTURE_B = Studio.ROOM_SPRITE;
    private static final int G_LIBRARY_A = Studio.VIDEO,        G_LIBRARY_B = Studio.ARMED_LIGHT;
    private static final int G_SOUND_A   = Studio.ROOM_VIZ,     G_SOUND_B   = Studio.ROOM_VIZ_DEEP;
    // Sheets, characters and VisLab looks wear the gradient of the room that makes them.
    private static final int G_SPRITE_A  = Studio.ROOM_SPRITE,  G_SPRITE_B  = Studio.ROOM_AVATAR;
    private static final int G_AVATAR_A  = Studio.ROOM_AVATAR,  G_AVATAR_B  = Studio.ROOM_AVATAR_DEEP;
    private static final int G_VIZ_A     = Studio.ROOM_VIZ,     G_VIZ_B     = Studio.ROOM_VIZ_DEEP;
    private static final int G_TEXT_A    = Studio.ROOM_TEXTLAB, G_TEXT_B    = Studio.ROOM_TEXTLAB_DEEP;

    /**
     * Merge projects and recordings into one recency-ordered list, off the main thread.
     *
     * <p>{@code getVideos} walks the storage tree, so it can take a moment on a full phone.
     * The lobby paints the projects it already has IMMEDIATELY and folds the recordings in
     * when they arrive - a front door that waits on a file scan is a front door that feels
     * broken, however fast the scan usually is.</p>
     */
    /**
     * Sheets, characters and VisLab looks, as the Library's own read last reported them (see
     * {@link #loadGlance}). Kept across visits like {@link #lastRecents}; empty until that read lands,
     * so the row never claims a sheet it has not been told about.
     */
    private static List<Recent> partRecents = new ArrayList<>();

    /** A recents list with the sheets, characters and looks folded in, newest first. */
    private List<Recent> withParts(List<Recent> base) {
        List<Recent> out = new ArrayList<>(base.size() + partRecents.size());
        for (Recent r : base) if (r.libraryItem == null) out.add(r);   // never twice
        out.addAll(partRecents);
        java.util.Collections.sort(out, (x, y) -> Long.compare(y.when, x.when));
        return out;
    }

    /** One Library item as a recents card, in the gradient of the room that makes it. */
    private static Recent partRecent(com.fadcam.ui.library.LibraryItem it) {
        Kind kind; int a, b;
        switch (PartCard.of(it)) {
            case SHEET:     kind = Kind.SHEET;     a = G_SPRITE_A; b = G_SPRITE_B; break;
            case CHARACTER: kind = Kind.CHARACTER; a = G_AVATAR_A; b = G_AVATAR_B; break;
            case TEXT_LOOK: kind = Kind.TEXT_LOOK; a = G_TEXT_A;   b = G_TEXT_B;   break;   // TextLab's own blue
            default:        kind = Kind.LOOK;      a = G_VIZ_A;    b = G_VIZ_B;    break;
        }
        Recent r = new Recent(it.name, kind, it.thumb, it.modified, a, b, null);
        r.libraryItem = it;
        r.sheet = PartCard.sheetOf(it);
        return r;
    }

    private void loadRecentsAsync() {
        List<Recent> immediate = new ArrayList<>();
        for (ProjectStorage.ProjectSummary p : projects) {
            immediate.add(new Recent(p.name, Kind.PROJECT, p.coverUri, p.usedAt,
                    G_STUDIO_A, G_STUDIO_B, p.id));
        }
        Room jb = roomById(ROOM_JOYBRUSH);
        if (jb != null) {
            for (cc.joycreator.joybrush.android.library.DrawingLibrary.Drawing d : drawings) {
                Recent item = new Recent(d.name, Kind.DRAWING, d.thumbPath, d.modified, jb.gradA, jb.gradB, null);
                item.drawingFile = d.file;
                immediate.add(item);
            }
            java.util.Collections.sort(immediate, (x, y) -> Long.compare(y.when, x.when));
        }
        // With a full list already on screen (this visit's or the last), keep it until the new
        // full list lands: swapping in the projects-only list first would blink the recordings away.
        if (!recentsComplete) {
            recents = withParts(immediate);
            paintRecents();
            paintBotLine();
        }
        refreshJoybotIdea();

        final android.content.Context app = requireContext().getApplicationContext();
        final int rgen = ++recentsGeneration;
        THUMB_IO.execute(() -> {
            final List<Recent> merged = new ArrayList<>(immediate);
            try {
                List<TakeFile> vids = VideoIndexRepository.getInstance(app)
                        .getVideos(SharedPreferencesManager.getInstance(app));
                if (vids != null) {
                    for (TakeFile v : vids) {
                        // Half-written and temporary files are skipped, as the Library skips them.
                        if (v == null || v.uri == null || v.isSkeleton) continue;
                        int a, b;
                        Kind kind;
                        boolean image = v.mediaType == TakeFile.MediaType.IMAGE;
                        switch (v.category == null ? TakeFile.Category.UNKNOWN : v.category) {
                            case FADITOR:
                                a = G_LIBRARY_A; b = G_LIBRARY_B; kind = Kind.EXPORT; break;
                            case SCREEN:
                                a = G_CAPTURE_A; b = G_CAPTURE_B; kind = Kind.SCREEN; break;
                            case SHOT:
                                a = G_LIBRARY_A; b = G_LIBRARY_B; kind = Kind.PHOTO; break;
                            case STREAM:
                                a = G_SOUND_A; b = G_SOUND_B; kind = Kind.STREAM; break;
                            case CAMERA:
                            case DUAL:
                                a = G_CAPTURE_A; b = G_CAPTURE_B; kind = Kind.RECORDING; break;
                            case MINIAPPS:
                                // Made by a mini app (QR, torch...), not by the recorder.
                                a = G_LIBRARY_A; b = G_LIBRARY_B; kind = Kind.MINI_APP; break;
                            default:
                                // Nobody knows who made it: say only what it is.
                                a = G_LIBRARY_A; b = G_LIBRARY_B; kind = image ? Kind.PICTURE : Kind.VIDEO; break;
                        }
                        Recent r = new Recent(v.displayName, kind, v.uri.toString(),
                                v.lastModified, a, b, null);
                        r.image = image;
                        r.category = v.category == null ? null : v.category.name();
                        merged.add(r);
                    }
                }
            } catch (Exception e) {
                FLog.w("Lobby", "recordings scan failed; projects-only recents", e);
            }
            java.util.Collections.sort(merged, (x, y) -> Long.compare(y.when, x.when));
            ui.post(() -> {
                if (rgen != recentsGeneration || !isAdded() || getView() == null) return;
                recents = withParts(merged);
                recentsComplete = true;
                lastRecents = recents;
                paintRecents();
                paintBotLine();
                remember();
            });
        });
    }

    // ── the New row ─────────────────────────────────────────────────────────

    /**
     * A lobby has two jobs and the first draft only built one. Carrying on and starting
     * fresh are different intents, and the old screen had no answer for the second except
     * entering a room first.
     *
     * <p>These are GREY BUTTONS WITH COLOURED GLYPHS, not coloured buttons. That keeps the
     * no-faded-colour rule and leaves the hero's action as the screen's only saturated
     * control, which is what makes the hierarchy unmistakable.</p>
     */
    private void buildNewRow() {
        if (newRow == null) return;
        newRow.removeAllViews();

        // Each chip wears the gradient of the room it opens, so the row is a colour key for
        // the marquee above it as well as a set of actions. Import has no room of its own --
        // it is a Library action -- so it takes the Library's cyan rather than inventing a
        // fifth identity the rest of the app would never repeat.
        // L37: a chip on the launch list is not added; the first one shown takes the "first" spacing.
        boolean first = true;
        if (!com.fadcam.launch.LaunchGate.hidden(requireContext(), "new_recording") && indexOfRoom(ROOM_CAPTURE) >= 0) {
            addNewChip(com.fadcam.studiokit.R.drawable.ic_room_capture, G_CAPTURE_A, G_CAPTURE_B, getString(R.string.lobby_new_recording), R.string.lobby_a11y_new_recording,
                    first, () -> routeTab(TAB_CAPTURE));
            first = false;
        }
        if (!com.fadcam.launch.LaunchGate.hidden(requireContext(), "new_project")) {
            addNewChip(com.fadcam.studiokit.R.drawable.ic_room_studio, G_STUDIO_A, G_STUDIO_B, getString(R.string.lobby_new_project), R.string.lobby_a11y_new_project,
                    first, () -> openProjects(true));
            first = false;
        }
        // DR2-c: a drawing and a music visual, opened exactly as those rooms' own New opens them (startNewInRoom):
        // Joy Brush on a fresh drawing, VisLab on a new empty look (VisLab needs no project).
        Room jbRoom = roomById(ROOM_JOYBRUSH);
        if (!com.fadcam.launch.LaunchGate.hidden(requireContext(), "new_drawing") && jbRoom != null) {
            addNewChip(com.fadcam.studiokit.R.drawable.ic_room_joybrush, jbRoom.gradA, jbRoom.gradB, getString(R.string.lobby_new_drawing), R.string.lobby_a11y_new_drawing,
                    first, () -> openDrawing(null));
            // JBF-3: a hold asks the page size first, as the Recents "+ New" card does (that card is not there on day one).
            View chip = newRow.getChildAt(newRow.getChildCount() - 1);
            if (android.os.Build.VERSION.SDK_INT >= 26) chip.setTooltipText(getString(R.string.lobbyv2_new_drawing_hold));
            chip.setOnLongClickListener(v -> {
                startActivity(cc.joycreator.joybrush.android.picture.NewDrawingActivity.atSize(requireContext()));
                return true;
            });
            first = false;
        }
        if (!com.fadcam.launch.LaunchGate.hidden(requireContext(), "new_visual") && indexOfRoom(ROOM_VIZ) >= 0) {
            addNewChip(com.fadcam.studiokit.R.drawable.ic_room_vislab, G_VIZ_A, G_VIZ_B, getString(R.string.lobby_new_visual), R.string.lobby_a11y_new_visual,
                    first, this::startNewVisual);
            first = false;
        }
        // Character makes a character in Avatar Studio, as its name says. (It went to Sprite Lab, from before the Avatar room,
        // and with no project yet that was an empty project list.)
        if (!com.fadcam.launch.LaunchGate.hidden(requireContext(), "new_character") && indexOfRoom(ROOM_AVATAR) >= 0) {
            addNewChip(com.fadcam.studiokit.R.drawable.ic_room_avatar, Studio.ROOM_AVATAR, Studio.ROOM_AVATAR_DEEP, getString(R.string.lobby_new_character), R.string.lobby_a11y_new_character,
                    first, () -> cc.joycreator.avatar.NewCharacterDoor.open(requireActivity()));
            first = false;
        }
        if (!com.fadcam.launch.LaunchGate.hidden(requireContext(), "new_import")) {
            addNewChip(com.fadcam.studiokit.R.drawable.ic_room_library, Studio.ARMED_LIGHT, Studio.ARMED, getString(R.string.lobby_new_import), R.string.lobby_a11y_new_import,
                    first, this::openImport);
        }
        capChipWidth();
    }

    /** The widest a New chip grows (DR2-d): on a phone each is about 82dp, so this only ever bites on a wide row. */
    private static final int CHIP_MAX_DP = 128;

    /**
     * DR2-d: the chips share the row by weight, so a wide row (a tablet before TAB-1's two columns, 11-13) stretched
     * them to about 290dp each. Once the row knows its width, any slack past {@link #CHIP_MAX_DP} a chip goes to the
     * row's end padding, so the chips keep their drawn size and stay flush with the left gutter.
     */
    private void capChipWidth() {
        if (newRow == null || newRow.getTag(R.id.lobby_new_row) != null) return;
        newRow.setTag(R.id.lobby_new_row, Boolean.TRUE);   // one listener, however often the row is rebuilt
        final int baseEnd = newRow.getPaddingEnd();
        newRow.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int n = newRow.getChildCount();
            if (n == 0 || r - l <= 0) return;
            float density = v.getResources().getDisplayMetrics().density;
            int perChip = Math.round((CHIP_MAX_DP + 3.5f) * density);   // the chip and its gap
            int most = v.getPaddingStart() + baseEnd + n * perChip;
            int end = Math.max(baseEnd, (r - l) - most + baseEnd);
            if (end != v.getPaddingEnd()) {
                v.post(() -> v.setPaddingRelative(v.getPaddingStart(), v.getPaddingTop(), end, v.getPaddingBottom()));
            }
        });
    }

    /** Visual height of a New chip. Half the old stacked cell, as asked. */
    private static final int CHIP_H = 34;
    /** Horizontal run of the shear: the dialog kit's lean (owner, 12-04 night). */
    private static final float CHIP_SLANT = com.fadcam.ui.dialogkit.DialogGeometry.LEAN;   // was 10
    /** Corner round-over: the dialog kit's. */
    private static final float CHIP_CORNER = com.fadcam.ui.dialogkit.DialogGeometry.ROUND_OVER;   // was 3

    /**
     * ONE NEW CHIP.
     *
     * <p>Built to JoyRaptor's five instructions: half the old height, filled with the room
     * gradient, icon punched out in pure black, label to the right of the icon rather than
     * under it, and much less corner rounding.
     *
     * <h3>Pure black, not dark grey</h3>
     * The punch-out is {@code 0xFF000000} exactly. Against these gradients that is between
     * 9:1 and 14:1 -- the highest contrast available -- and it is also the only place on the
     * screen where black sits on TOP of colour rather than underneath it, which is what makes
     * the glyph read as a hole cut in the chip instead of an icon drawn on it.
     *
     * <h3>The touch target is bigger than the chip</h3>
     * 34dp is below the 48dp minimum a finger needs, and JoyRaptor uses this app one-handed
     * while holding a baby, so a chip that is merely pretty to hit is a defect. The VIEW stays
     * 34dp so the layout is what was designed; a {@link android.view.TouchDelegate} extends
     * each chip's hit rectangle into the padding above and below. That padding was already
     * there as breathing room, so the target costs no height.
     */
    private void addNewChip(@androidx.annotation.DrawableRes int icon, int gradA, int gradB, String label, int spokenRes,
                            boolean first, Runnable onTap) {
        LinearLayout cell = new LinearLayout(requireContext());
        cell.setOrientation(LinearLayout.HORIZONTAL);
        // CENTRED, both axes. These were left-aligned with a nudge for the shear, which
        // JoyRaptor called correctly: "too left". A parallelogram's centroid is the same
        // point as its bounding box's, so content centred in the box IS centred in the
        // shape -- the nudge was solving a problem that does not exist and created a real
        // one, because the four chips are different widths and a fixed left inset made the
        // gap between glyph and left edge look different in every one.
        cell.setGravity(Gravity.CENTER);

        // Only the first chip is squared off on the left, so the row starts flush with the
        // 18dp gutter every other element on this screen starts at. Every edge after it leans.
        cell.setBackground(new SlantDrawable(gradA, gradB,
                dpf(CHIP_SLANT), dpf(CHIP_CORNER), first, false));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(CHIP_H), 1f);
        // Gap closed by ~30% (5dp -> 3.5dp) so the four read as one banded object with
        // divisions rather than as four separate buttons that happen to lean the same way.
        lp.setMarginEnd(Math.round(3.5f * getResources().getDisplayMetrics().density));
        cell.setLayoutParams(lp);
        // Enough padding to keep the content off the slanted ends: half the lean on a leaning side (at the
        // label's middle height the slant is already that far in), 6dp on the first chip's squared-off left.
        // 6dp everywhere let "Recording" run into its slant with six chips on a phone (12-09 emulator).
        int lean = Math.round(CHIP_SLANT / 2f) + 4;   // + 2 left "Recording" touching the edge
        cell.setPadding(dp(first ? 6 : lean), 0, dp(lean), 0);

        // The room's own icon (ICON-1, the owner's picks), punched out in the ground colour as the
        // letter-font glyph was. 14dp: the 13sp glyph's drawn size. The label beside it carries
        // the meaning, so the picture says nothing to a screen reader.
        android.widget.ImageView ic = new android.widget.ImageView(requireContext());
        ic.setImageResource(icon);
        ic.setImageTintList(android.content.res.ColorStateList.valueOf(Studio.GROUND));
        ic.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        ic.setLayoutParams(new LinearLayout.LayoutParams(dp(14), dp(14)));
        cell.addView(ic);

        TextView tv = new TextView(requireContext());
        tv.setText(label);
        tv.setTextColor(Studio.GROUND);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        // Display face at 700: these are labels on a coloured field, not prose, and Archivo's
        // tight apertures hold their shape at this size where the body face starts to close in.
        Type.display(tv, Type.BOLD);
        tv.setIncludeFontPadding(false);
        tv.setMaxLines(1);
        tv.setSingleLine(true);
        tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.setMarginStart(dp(5));
        tv.setLayoutParams(tlp);
        cell.addView(tv);
        // A label too long for a narrow chip steps down rather than losing its end. The floor is a size on the screen
        // (8dp), so large text cannot hold it above what the chip has room for ("Recor…" at 1.5, edge hunt 12-22).
        fitOneLine(tv, 8f / Math.max(1f, getResources().getConfiguration().fontScale));

        // The chip is ONE control, so it speaks once, as itself. Without this the two
        // children are announced separately and the row reads as eight items, not four.
        cell.setContentDescription(getString(spokenRes));
        androidx.appcompat.widget.TooltipCompat.setTooltipText(cell, getString(spokenRes));   // SHELL-06: every button a hover label
        cell.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        cell.setOnClickListener(v -> { Motion.press(v); onTap.run(); });
        newRow.addView(cell);
        growTouchTarget(cell, dp(9));
    }

    /**
     * Extends a child's hit rectangle vertically without changing its size.
     *
     * <p>Posted rather than run inline because a view has no bounds until it has been laid out,
     * and a TouchDelegate built from a zero-sized rectangle silently swallows every touch it
     * is given.
     */
    private void growTouchTarget(final View child, final int extraPx) {
        final ViewGroup parent = (ViewGroup) child.getParent();
        if (parent == null) return;
        parent.post(() -> {
            android.graphics.Rect r = new android.graphics.Rect();
            child.getHitRect(r);
            r.top -= extraPx;
            r.bottom += extraPx;
            android.view.TouchDelegate existing = parent.getTouchDelegate();
            MultiTouchDelegate d;
            if (existing instanceof MultiTouchDelegate) {
                d = (MultiTouchDelegate) existing;
            } else {
                d = new MultiTouchDelegate(parent);
                parent.setTouchDelegate(d);
            }
            d.add(r, child);
        });
    }

    /**
     * A ViewGroup holds exactly ONE TouchDelegate. That is the trap in this pattern: four chips
     * each calling setTouchDelegate in turn leaves only the last one with an enlarged target,
     * and the bug looks like "the last button is easier to press", which nobody reports.
     *
     * <p>This holds several and dispatches to whichever child's expanded rectangle was hit.
     */
    private static final class MultiTouchDelegate extends android.view.TouchDelegate {
        private final java.util.List<android.view.TouchDelegate> parts = new java.util.ArrayList<>();
        private final java.util.List<android.graphics.Rect> rects = new java.util.ArrayList<>();
        private android.view.TouchDelegate active;

        MultiTouchDelegate(View host) {
            super(new android.graphics.Rect(), host);
        }

        void add(android.graphics.Rect r, View child) {
            rects.add(new android.graphics.Rect(r));
            parts.add(new android.view.TouchDelegate(new android.graphics.Rect(r), child));
        }

        @Override
        public boolean onTouchEvent(android.view.MotionEvent e) {
            // Whichever delegate took the DOWN keeps the whole gesture. Re-testing on every
            // MOVE would hand a drag across the row to a second chip and fire a stray tap.
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
                active = null;
                int x = (int) e.getX(), y = (int) e.getY();
                for (int i = 0; i < rects.size(); i++) {
                    if (rects.get(i).contains(x, y)) { active = parts.get(i); break; }
                }
            }
            return active != null && active.onTouchEvent(e);
        }
    }


    /**
     * Scale the banner to the chrome's height and pin it to the left edge.
     *
     * <p>Recomputed on layout because the row's height is a dp value and the view's width
     * is not known until measure — and because a fold or a rotation changes both. Setting
     * the matrix once in onViewCreated leaves the art at whatever scale a zero-width view
     * implied, which is none.
     */
    private void fitBanner(ImageView banner) {
        android.graphics.drawable.Drawable d = banner.getDrawable();
        if (d == null || banner.getHeight() == 0) return;
        float iw = d.getIntrinsicWidth(), ih = d.getIntrinsicHeight();
        if (iw <= 0 || ih <= 0) return;
        float s = banner.getHeight() / ih;
        // A very narrow screen (320dp): the lettering shrinks so the three buttons beside it stay whole.
        float room = banner.getWidth() - dp(10 + CHROME_BUTTONS);
        if (room > 0) s = Math.min(s, room / (iw * BANNER_INK_END));
        android.graphics.Matrix m = new android.graphics.Matrix();
        m.setScale(s, s);
        m.postTranslate(0, (banner.getHeight() - ih * s) / 2f);
        banner.setImageMatrix(m);
        // DR2-d (Fold cover screen, ~411dp): the stat line grew left over the word CREATOR, because the transparent
        // wordmark that holds its place is far narrower than the drawn lettering. It now reserves the lettering's
        // width, so on a narrow screen the stat shortens (it ellipsizes) instead of covering the logo. On the Note 9
        // the stat already starts right of the lettering, so nothing there moves.
        if (wordmark != null) {
            View chrome = (View) wordmark.getParent();
            int reserve = Math.max(0, Math.round(iw * s * BANNER_INK_END) - chrome.getPaddingStart());
            // POSTED, not set here (12-11, emulator dr2d_cover_width): this runs from the banner's layout listener, in
            // the middle of a layout pass, and the chrome row is laid out right after the banner, which clears the
            // wordmark's "needs layout" mark again, so a minimum width set here was dropped and never measured.
            if (wordmark.getMinWidth() != reserve) {
                final TextView w = wordmark;
                w.post(() -> { if (w.getMinWidth() != reserve) w.setMinWidth(reserve); });
            }
        }
    }

    /** Where the drawn lettering (the end of CREATOR) stops, as a share of the banner art's width. */
    private static final float BANNER_INK_END = 0.57f;
    /** The floating recorder's switch, search and Joybot, in dp. */
    private static final int CHROME_BUTTONS = 122;

    // ── the floor ───────────────────────────────────────────────────────────

    /**
     * Five words that never move. Archivo-weight 600 at 11.5sp in DIMMER, against the
     * marquee's black at 27sp in INK: the same instrument, played softly. A nav bar here
     * would compete with the marquee and the user would have to work out which navigation
     * system they were in.
     */
    private void buildFloor() {
        if (floorRow == null) return;
        floorRow.removeAllViews();
        // SHELL-01 (11-13): each word opens the place its name says and no two open the same one.
        // "Finder" opened Smart Detection's gallery under a name that promised a file finder; it
        // is now "Detect". "Bits" opened Capture, the same place as the Capture room; it now opens
        // the Settings hub on its tools (Torch, QR scanner), which is what Bits always meant.
        // "Packs" opened Settings, like "Setup"; it now opens the Library on Supplies, where
        // installed Joy packs, looks, brushes and fonts are. The lobby's own redesign (S18) may
        // still rename or cut any of these.
        // ICON-b (owner's picks 12-22): Detect, Remote and Setup wear their own drawings; Bits and Packs keep glyphs.
        addFloorWord("floor_detect", "travel_explore", com.fadcam.studiokit.R.drawable.ic_nav_detect, getString(R.string.lobby_floor_finder),
                getString(R.string.hover_lobby_floor_detect), () -> routeTab(TAB_FINDER));
        addFloorWord("floor_remote", "cast", com.fadcam.studiokit.R.drawable.ic_nav_remote, getString(R.string.lobby_floor_remote),
                getString(R.string.hover_lobby_floor_remote), () -> routeTab(TAB_REMOTE));
        addFloorWord("floor_bits", "build", 0, getString(R.string.lobby_floor_bits),
                getString(R.string.hover_lobby_floor_bits),   this::openTools);
        addFloorWord("floor_packs", "inventory_2", 0, getString(R.string.lobby_floor_packs),
                getString(R.string.hover_lobby_floor_packs),  this::openSupplies);
        addFloorWord("floor_setup", "tune", com.fadcam.studiokit.R.drawable.ic_nav_setup, getString(R.string.lobby_floor_setup),
                getString(R.string.hover_lobby_floor_setup),  this::openSettings);
    }

    /** Floor "Bits": the Settings hub on its tools section (Torch, QR scanner, shortcuts). */
    private void openTools() {
        if (getActivity() != null) com.fadcam.ui.settingshub.SettingsHubFragment.openAt(getActivity(),
                com.fadcam.ui.settingshub.SettingsKey.TORCH);
    }

    /** Floor "Packs": the Library on its Supplies chip, where installed Joy packs and looks live. */
    private void openSupplies() {
        if (getActivity() != null) com.fadcam.ui.library.LibraryFragment.open(getActivity(),
                com.fadcam.ui.library.LibraryKind.SUPPLIES, false);
    }

    private void addFloorWord(String glyph, String label, String hover, Runnable onTap) {
        addFloorWord(null, glyph, 0, label, hover, onTap);
    }

    /**
     * As above; {@code key} on the launch list (LaunchGate) leaves the word out. {@code art} is the word's own
     * drawing (ICON-b), worn in place of the font glyph at the glyph's size and colour; 0 keeps the glyph.
     */
    private void addFloorWord(@Nullable String key, String glyph, @androidx.annotation.DrawableRes int art,
                              String label, String hover, Runnable onTap) {
        if (key != null && com.fadcam.launch.LaunchGate.hidden(requireContext(), key)) return;
        LinearLayout cell = new LinearLayout(requireContext());
        // Bigger text: the word goes under its icon and has the whole cell ("De...", "Re..." beside it).
        final boolean under = !wideLobby && getResources().getConfiguration().fontScale > 1.3f;
        cell.setOrientation(under ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        cell.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cell.setLayoutParams(lp);
        cell.setPadding(dp(2), dp(9), dp(2), dp(9));

        TextView ic = new TextView(requireContext());
        ic.setTypeface(iconFont);
        ic.setText(glyph);
        // Same reason as the New chips: an icon font's text is the glyph's NAME, so this
        // would be read aloud as "travel_explore Finder".
        ic.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        ic.setTextColor(DIMMEST);
        ic.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        com.fadcam.ui.WordFit.capAt(ic, 1.3f);
        ic.setPadding(0, 0, under ? 0 : dp(5), 0);
        if (art != 0) {
            // The art is centred over the whole view, so the gap to the word moves from padding to a margin.
            ic.setPadding(0, 0, 0, 0);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ilp.setMarginEnd(under ? 0 : dp(5));
            ic.setLayoutParams(ilp);
            com.fadcam.ui.faditor.util.GlyphArt.show(ic, art, glyph);
        }
        cell.addView(ic);

        TextView tv = new TextView(requireContext());
        tv.setText(label);
        tv.setTextColor(DIMMER);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        // The javadoc above has always said "Archivo-weight 600"; until the face was
        // bundled that was an aspiration and the code quietly used DEFAULT_BOLD. Now it
        // is simply true -- the floor really is the marquee's instrument played softly.
        Type.display(tv, Type.SEMIBOLD);
        tv.setMaxLines(1);
        tv.setSingleLine(true);
        tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        com.fadcam.ui.WordFit.capAt(tv, 1.3f);         // the five the same size
        com.fadcam.ui.WordFit.shrinkWhenCut(tv, 6f);   // the biggest text size read "Det..." and "Re..."
        cell.addView(tv);

        cell.setContentDescription(label + ". " + hover);
        androidx.appcompat.widget.TooltipCompat.setTooltipText(cell, hover);
        cell.setOnClickListener(v -> onTap.run());
        Motion.press(cell);
        if (key != null) com.fadcam.ui.nav.FloorFan.attach(cell, key, this, this::openRoomByKey);   // DR2-e: hold fans its children
        floorRow.addView(cell);
    }

    // ── the page of panels (owner's pick, 2027-01-01) ───────────────────────────────────────────

    /** The order they stand in: what the owner wants people to see first (also in the Play Store). */
    private static final String[] PANELS = {"room_studio", "room_capture", "room_joybrush", "room_avatar", "room_textlab",
            "room_sprite_lab", PANEL_LIBRARY, PANEL_PORTAL, "room_viz_lab"};
    private final java.util.Map<String, com.fadcam.ui.lobby.comic.ComicRoom> comicRooms = new java.util.HashMap<>();
    /** What the Capture panel shows and opens. */
    @Nullable private Recent newestTake;
    /** Or a voice recording is the last thing made there: it opens with the voice recorder. */
    private boolean voiceIsLast;

    /** The page goes under the logo's row; all that stood below that row steps aside. The big panel keeps the hero's moving picture. */
    private void buildComic(@NonNull View v) {
        LinearLayout column = v.findViewById(R.id.lobby_root);
        View bar = (View) v.findViewById(R.id.lobby_chrome).getParent();
        for (int i = 0; i < column.getChildCount(); i++) {
            View k = column.getChildAt(i);
            if (k != bar && k != hairline) k.setVisibility(View.GONE);
        }
        v.findViewById(R.id.lobby_banner_scrim).setVisibility(View.GONE);      // nothing lies over the graffiti
        android.widget.ImageView banner = v.findViewById(R.id.lobby_banner);   // the same logo without its black ground, gone before the buttons begin
        banner.setImageResource(R.drawable.lobby_comic_logo);
        fitBanner(banner);
        ((TextView) v.findViewById(R.id.lobby_search)).setTextColor(Studio.INK);
        comic = new com.fadcam.ui.lobby.comic.ComicPage(requireContext(), new com.fadcam.ui.lobby.comic.ComicPage.Host() {
            @Override public void open(@NonNull String key, boolean fresh) {
                if (!isAdded()) return;
                if (fresh && running != null && key.equals(roomKey(ROOM_CAPTURE))) stopRunning();
                else openPanel(key, fresh);
            }
            @Override public boolean hold(@NonNull String key, boolean corner) {
                if (isAdded() && key.equals(roomKey(ROOM_CAPTURE)) && corner) {
                    if (running != null) return false;     // it is the Stop now: let go, it stops
                    openCaptureFirst();                    // the other ways to film
                    return true;
                }
                return isAdded() && cc.joycreator.rooms.RoomHold.menu(requireActivity(), key);
            }
            @Override public void tune() { if (isAdded() && comic != null) com.fadcam.ui.lobby.comic.ComicTuner.show(comic); }
            @Override public boolean asking() {
                if (captureFirst != null) return true;
                if (isAdded()) for (androidx.fragment.app.Fragment f : getChildFragmentManager().getFragments())
                    if (f instanceof androidx.fragment.app.DialogFragment && !f.isRemoving()) return true;
                return false;
            }
            @Override public void away(float e) { bar.setAlpha(1f - e); }
        });
        FrameLayout page = (FrameLayout) column.getParent();
        page.addView(comic, 0, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        bar.addOnLayoutChangeListener((b, l, t, r, bt, ol, ot, or, ob) -> { if (comic != null) comic.setHead(bt); });
        comic.setReel(hero, heroArt);
    }

    /** Which room stands in the big panel, as a place in {@link #rooms}. */
    private int comicFirst() {
        for (String key : panelOrder()) for (int i = 0; i < rooms.size(); i++) if (key.equals(roomKey(rooms.get(i).id))) return i;
        return 0;
    }

    /** The last room used changes places with the big one, when the person wants that; nothing else ever moves. */
    private String[] panelOrder() {
        String[] o = PANELS.clone();
        if (!com.fadcam.ui.lobby.comic.ComicPrefs.lastFirst(requireContext())) return o;
        String last = com.fadcam.ui.lobby.comic.ComicPrefs.lastRoom(requireContext());
        for (int i = 1; i < o.length; i++) if (o[i].equals(last)) { o[i] = o[0]; o[0] = last; }
        return o;
    }

    private void paintComic() {
        if (comic == null || !isAdded()) return;
        List<com.fadcam.ui.lobby.comic.ComicRoom> out = new ArrayList<>();
        for (String key : panelOrder()) {
            com.fadcam.ui.lobby.comic.ComicRoom p = panel(key);
            if (p != null) out.add(p);
        }
        comic.setRooms(out);
    }

    /** One panel as it stands now; null when this version of the app has no such room. */
    @Nullable
    private com.fadcam.ui.lobby.comic.ComicRoom panel(@NonNull String key) {
        Room r = null;
        for (Room x : rooms) if (key.equals(roomKey(x.id))) r = x;
        boolean library = key.equals(PANEL_LIBRARY), portal = key.equals(PANEL_PORTAL);
        if (r == null && !library && !portal) return null;
        com.fadcam.ui.lobby.comic.ComicRoom p = comicRooms.get(key);
        if (p == null) {
            p = library ? new com.fadcam.ui.lobby.comic.ComicRoom(key, getString(R.string.lobby_library), G_LIBRARY_A, G_LIBRARY_B)
                    : portal ? new com.fadcam.ui.lobby.comic.ComicRoom(key, getString(R.string.lobby_comic_portal), Studio.ARMED_LIGHT, Studio.ROOM_STUDIO)
                    : new com.fadcam.ui.lobby.comic.ComicRoom(key, r.title, r.gradA, r.gradB);
            comicRooms.put(key, p);
        }
        String art = null, name = null;
        long when = 0;
        int hint, fresh, still;
        if (library) {
            hint = R.string.lobby_comic_for_library; fresh = R.string.lobby_comic_new_library; still = R.drawable.lobby_room_library;
            p.mark = com.fadcam.ui.lobby.comic.ComicRoom.Mark.PLUS;
            p.own = libraryItems > 0 && !folderAway;
            p.last = p.own ? getResources().getQuantityString(R.plurals.library_count, libraryItems, libraryItems) : getString(hint);
            p.fresh = getString(fresh);
            p.standIn = p.own ? 0 : still;
            p.sign = com.fadcam.studiokit.R.drawable.ic_room_library;
            if (p.own) collage(p); else { p.picture = null; p.source = null; }
            return p;
        }
        if (portal) {
            p.mark = com.fadcam.ui.lobby.comic.ComicRoom.Mark.ARROW;
            String computer = com.fadcam.ui.lobby.comic.ComicPortal.name(requireContext());
            p.own = !computer.isEmpty();
            p.last = p.own ? computer : getString(R.string.lobby_comic_for_portal);
            p.when = "";
            p.fresh = getString(R.string.lobby_comic_new_portal);
            p.standIn = R.drawable.lobby_room_portal;
            p.meets(R.drawable.lobby_figure_computer, .5f, .45f, .96f);
            portalPicture(p);
            return p;
        }
        p.sign = r.icon;
        switch (r.id) {
            case ROOM_STUDIO:
                p.meets(R.drawable.lobby_figure_bear, .34f, .36f, 1.22f);
                hint = R.string.lobby_comic_for_studio; fresh = R.string.lobby_comic_new_studio; still = R.drawable.lobby_room_studio;
                if (!projects.isEmpty()) { ProjectStorage.ProjectSummary s = projects.get(0); name = s.name; art = s.coverUri; when = s.usedAt; }
                break;
            case ROOM_CAPTURE:
                hint = R.string.lobby_comic_for_capture; fresh = R.string.lobby_comic_new_capture; still = R.drawable.lobby_room_capture;
                p.mark = com.fadcam.ui.lobby.comic.ComicRoom.Mark.RECORD;
                p.aloud = null;
                p.take = null;
                newestTake = null;
                for (Recent t : recents) {
                    if (t.kind != Kind.RECORDING && t.kind != Kind.SCREEN && t.kind != Kind.STREAM && t.kind != Kind.PHOTO) continue;
                    newestTake = t; name = sentence(kindWords(t.kind)); art = t.thumbUri; when = t.when;
                    break;
                }
                long spoken = com.fadcam.ui.capture.voice.VoiceEngine.lastSaved(requireContext());
                voiceIsLast = spoken > when;
                if (voiceIsLast) { when = spoken; name = getString(R.string.lobby_comic_voice_take); art = null; }
                break;
            case ROOM_SPRITE:
                p.meets(R.drawable.lobby_figure_star, .5f, .56f, .9f);
                hint = R.string.lobby_comic_for_sprites; fresh = R.string.lobby_comic_new_sprites; still = R.drawable.lobby_room_sprites;
                if (newestSheet != null) { name = newestSheet.name; art = newestSheet.thumb; when = newestSheet.modified; }
                break;
            case ROOM_AVATAR: {
                p.meets(R.drawable.lobby_figure_dino, .32f, .4f, 1.25f);
                hint = R.string.lobby_comic_for_avatar; fresh = R.string.lobby_comic_new_avatar; still = R.drawable.lobby_room_avatar;
                cc.joycreator.avatar.AvatarLobbyHero.Shown a = cc.joycreator.avatar.AvatarLobbyHero.read(requireContext());
                if (a != null) { name = a.name; art = a.image; }
                else if (newestCharacter != null) { name = newestCharacter.name; art = newestCharacter.thumb; when = newestCharacter.modified; }
                break;
            }
            case ROOM_VIZ: {
                hint = R.string.lobby_comic_for_music; fresh = R.string.lobby_comic_new_music; still = R.drawable.lobby_room_music;
                com.fadcam.vislab.room.LobbyHero.Shown s = com.fadcam.vislab.room.LobbyHero.read(requireContext());
                if (s != null) { name = s.name; art = s.image; }
                break;
            }
            case ROOM_TEXTLAB: {
                p.wide = true;
                hint = R.string.lobby_comic_for_titles; fresh = R.string.lobby_comic_new_titles; still = R.drawable.lobby_room_titles;
                cc.joycreator.textlab.TlLobbyHero.Shown s = cc.joycreator.textlab.TlLobbyHero.read(requireContext());
                if (s != null) { name = s.name; art = s.image; }
                break;
            }
            default:
                p.faceY = .5f;
                hint = R.string.lobby_comic_for_joybrush; fresh = R.string.lobby_comic_new_joybrush; still = R.drawable.joybrush_drip_dry;
                if (!drawings.isEmpty()) { name = drawings.get(0).name; art = drawings.get(0).thumbPath; when = drawings.get(0).modified; }
                break;
        }
        p.own = name != null;
        p.last = p.own ? name : getString(hint);
        p.when = p.own && when > 0 ? ago(when) : "";
        p.fresh = getString(fresh);
        boolean drips = still == R.drawable.joybrush_drip_dry;        // the owner's own painting
        p.wet = drips ? R.drawable.joybrush_drip_wet : 0;
        p.ran = drips ? R.drawable.joybrush_drip_when : 0;
        p.main = drips ? new float[]{.13f, .37f, .70f, .90f} : null;
        p.standIn = p.own ? 0 : still;                     // our picture never stands under the name of their work
        if (r.id == ROOM_CAPTURE) {                        // what it can do, one picture after the other, until something is recorded
            p.slides = p.own ? null : com.fadcam.ui.lobby.comic.CaptureFirst.slides(requireContext());
            if (!p.own) { p.standIn = p.slides.get(0).photo; p.aloud = p.last; }
        }
        panelPicture(p, p.own ? art : null);
        if (r.id == ROOM_CAPTURE && running != null) tellRunning(p);
        else if (r.id == ROOM_CAPTURE && android.os.SystemClock.uptimeMillis() < savingUntil && when < stopClock - 5_000) {
            p.last = p.aloud = getString(R.string.lobby_comic_saving);      // until the take itself stands here
            p.when = "";
        }
        return p;
    }

    // ---- something is being recorded: Capture's panel says so, and its corner stops it

    @Nullable private com.fadcam.ui.capture.Running running;
    /** Stop was pressed here, and the recorder is still closing its film. */
    private boolean stopping;
    private long stopAsked, stopClock, savingUntil;
    private final Runnable lookAgain = this::seeRunning;

    /** Once a second while the page can be seen, behind Joybot's chat too: a recording can begin, rest and end over it. */
    private void seeRunning() {
        ui.removeCallbacks(lookAgain);
        if (comic == null || !isAdded() || !getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) || isHidden()) return;
        boolean was = running != null;
        running = com.fadcam.ui.capture.Running.now(requireContext());
        if (was && running == null && stopping) savingUntil = android.os.SystemClock.uptimeMillis() + 6_000;
        if (running == null || android.os.SystemClock.uptimeMillis() - stopAsked > 20_000) stopping = false;      // no answer: it can be pressed again
        if (was != (running != null)) {
            paintComic();
            if (was) { newTake(); ui.postDelayed(this::newTake, 2500); ui.postDelayed(this::newTake, 6100); }
        } else if (running != null) {
            com.fadcam.ui.lobby.comic.ComicRoom p = comicRooms.get(roomKey(ROOM_CAPTURE));
            if (p != null) { tellRunning(p); comic.said(); }
        }
        ui.postDelayed(lookAgain, 1000);
    }

    /** Looks for what was just recorded, which takes the lists a moment. */
    private void newTake() {
        if (!isAdded() || getView() == null || isHidden()) return;
        reloadAsync();
        paintComic();
    }

    private void tellRunning(@NonNull com.fadcam.ui.lobby.comic.ComicRoom p) {
        boolean runs = !stopping && !running.paused;
        p.mark = com.fadcam.ui.lobby.comic.ComicRoom.Mark.STOP;
        p.fresh = getString(R.string.capture_ui_record_stop);
        p.aloud = p.last = getString(stopping ? R.string.lobby_comic_saving : running.waits ? R.string.lobby_comic_waits
                : running.paused ? R.string.lobby_comic_paused : R.string.lobby_comic_records);
        p.when = "";
        String about = getString(running.what == com.fadcam.ui.capture.Running.What.SCREEN ? R.string.capture_mode_screen
                : running.what == com.fadcam.ui.capture.Running.What.VOICE ? R.string.capture_first_voice : R.string.capture_mode_camera);
        if (running.waits) about = getString(com.fadcam.SharedPreferencesManager.getInstance(requireContext()).isSoundTriggerEnabled()
                ? R.string.lobby_comic_waits_sound : R.string.lobby_comic_waits_motion);      // no clock that stands at 0:00: what it waits for
        long room = roomLeft(running.what == com.fadcam.ui.capture.Running.What.VOICE);
        p.take = new com.fadcam.ui.lobby.comic.ComicRoom.Take(p.aloud,
                stopping || running.waits || running.ms < 0 ? null : com.fadcam.ui.capture.CaptureRule.clock(running.ms),
                room < 0 ? about : getString(R.string.lobby_comic_take_about, about, getString(R.string.lobbyv2_stat_free, humanBytes(room))), runs);
    }

    private boolean askingRoom;

    /** The room left where this is written, asked for twice a minute; -1: not known (a voice take may be written elsewhere than the films). */
    private long roomLeft(boolean voice) {
        com.fadcam.utils.StorageInfoCache.StorageInfo known = com.fadcam.utils.StorageInfoCache.getCachedStorageInfo();
        if (known != null) {
            roomKnown = known.availableBytes;
            roomElsewhere = known.usingCustomStorage && !known.customIsOnPrimary;
        } else if (!askingRoom) {
            askingRoom = true;
            final android.content.Context app = requireContext().getApplicationContext();
            THUMB_IO.execute(() -> {
                try {
                    com.fadcam.utils.StorageInfoCache.calculateAndCacheStorageInfo(app, SharedPreferencesManager.getInstance(app));
                } catch (RuntimeException e) {
                    com.fadcam.FLog.w("Lobby", "How much room is left was not told", e);
                }
                ui.post(() -> askingRoom = false);
            });
        }
        return voice && roomElsewhere ? -1 : roomKnown;
    }
    private long roomKnown = -1;
    private boolean roomElsewhere;

    private void stopRunning() {
        if (running == null || stopping) return;
        stopping = true;
        stopAsked = android.os.SystemClock.uptimeMillis();
        stopClock = System.currentTimeMillis();
        running.stop(requireContext());
        seeRunning();
    }

    private static String sentence(@NonNull String caps) {
        return caps.isEmpty() ? caps : caps.substring(0, 1).toUpperCase(Locale.getDefault()) + caps.substring(1).toLowerCase(Locale.getDefault());
    }

    /** Reads a panel's picture, once; until it is there the panel shows last time's small copy. */
    private void panelPicture(@NonNull com.fadcam.ui.lobby.comic.ComicRoom p, @Nullable String uri) {
        if (uri == null || uri.isEmpty()) { p.picture = null; p.source = null; return; }
        if (uri.equals(p.source) && p.picture != null) return;
        p.source = uri;
        Bitmap ready = THUMBS.get(uri);
        p.picture = ready == null ? LobbyMemory.picture(uri) : nothingOn(ready) ? null : ready;
        if (ready != null) return;
        final android.content.Context app = requireContext().getApplicationContext();
        THUMB_IO.execute(() -> {
            Bitmap b = THUMBS.get(uri);
            if (b == null) {
                b = com.fadcam.ui.lobby.comic.ComicCollage.atMost(decodeFrame(uri), 1280);
                if (b == null) { UNREADABLE.add(uri); return; }
                if (nothingOn(b)) {
                    ui.post(() -> { if (comic != null && uri.equals(p.source)) { p.picture = null; comic.invalidate(); } });
                    return;
                }
                UNREADABLE.remove(uri);
                THUMBS.put(uri, b);
                LobbyMemory.keepPicture(app, uri, b, false);
            }
            final Bitmap got = b;
            ui.post(() -> {
                if (comic == null || !uri.equals(p.source)) return;
                p.picture = got;
                comic.invalidate();
            });
        });
    }

    /** A picture with nothing to see on it, such as an empty sheet of sprites: the room's own sign says more than a dark hole. */
    private static boolean nothingOn(@NonNull Bitmap b) {
        if (android.os.Build.VERSION.SDK_INT >= 26 && b.getConfig() == Bitmap.Config.HARDWARE) return false;
        int n = 24, seen = 0;
        int[] px = new int[n * n];
        Bitmap small = Bitmap.createScaledBitmap(b, n, n, true);
        small.getPixels(px, 0, n, 0, 0, n, n);
        if (small != b) small.recycle();
        for (int c : px) if ((c >>> 24) > 40 && Math.max(c >> 16 & 255, Math.max(c >> 8 & 255, c & 255)) > 30) seen++;
        return seen < 6;
    }

    /** Portal's panel: the wallpaper of the computer it was last connected to. */
    private void portalPicture(@NonNull com.fadcam.ui.lobby.comic.ComicRoom p) {
        final java.io.File wall = com.fadcam.ui.lobby.comic.ComicPortal.wall(requireContext());
        final String source = wall.isFile() ? "portal " + wall.lastModified() : null;
        if (source == null) { p.picture = null; p.source = null; return; }
        if (source.equals(p.source)) return;
        p.source = source;
        THUMB_IO.execute(() -> {
            Bitmap b = android.graphics.BitmapFactory.decodeFile(wall.getPath());
            ui.post(() -> {
                if (comic == null || b == null || !source.equals(p.source)) return;
                p.picture = b;
                comic.invalidate();
            });
        });
    }

    /** The Library's panel: the newest things in it, side by side. */
    private void collage(@NonNull com.fadcam.ui.lobby.comic.ComicRoom p) {
        final List<String> uris = new ArrayList<>();
        for (Recent t : recents) if (t.thumbUri != null && !t.thumbUri.isEmpty() && uris.size() < 9) uris.add(t.thumbUri);
        String source = android.text.TextUtils.join("|", uris);
        if (uris.isEmpty()) { p.picture = null; p.source = null; return; }
        if (source.equals(p.source)) return;
        p.source = source;
        THUMB_IO.execute(() -> {
            List<Bitmap> got = new ArrayList<>();
            for (String u : uris) {
                Bitmap b = THUMBS.get(u);
                if (b == null) b = com.fadcam.ui.lobby.comic.ComicCollage.atMost(decodeFrame(u), 480);
                if (b != null) got.add(b);
            }
            Bitmap page = com.fadcam.ui.lobby.comic.ComicCollage.of(got, p.from, p.to);
            ui.post(() -> {
                if (comic == null || page == null || !source.equals(p.source)) return;
                p.picture = page;
                comic.invalidate();
            });
        });
    }

    /** Into a room from its panel, from the search or from Joybot: on with the last thing, or something new. */
    private void openPanel(@NonNull String key, boolean fresh) {
        if (key.equals(PANEL_LIBRARY)) { if (fresh) openImport(); else openLibrary(false); return; }
        if (key.equals(PANEL_PORTAL)) {
            Intent door = portalDoor();
            if (door != null) startActivity(fresh ? door.putExtra("portal_send", true) : door);      // its corner sends: what, is asked at once
            else com.fadcam.ui.dialogkit.JoyToast.makeText(requireContext(), R.string.lobby_comic_no_portal,
                    com.fadcam.ui.dialogkit.JoyToast.LENGTH_SHORT).show();   // later: what it can do, and where to get it
            return;
        }
        for (int i = 0; i < rooms.size(); i++) {
            Room r = rooms.get(i);
            if (!roomKey(r.id).equals(key)) continue;
            com.fadcam.ui.lobby.comic.ComicPrefs.entered(requireContext(), key);
            active = i;
            avatarShown = r.id == ROOM_AVATAR ? cc.joycreator.avatar.AvatarLobbyHero.read(requireContext()) : null;
            heroPart = r.id == ROOM_SPRITE ? newestSheet : r.id == ROOM_AVATAR && avatarShown == null ? newestCharacter : null;
            if (r.id == ROOM_STUDIO && (fresh || projects.isEmpty())) newFilm.start();
            else if (r.id == ROOM_CAPTURE && running != null) {      // to the recorder that runs, whatever was asked for
                com.fadcam.ui.capture.CaptureFragment.come(requireContext(), running.what == com.fadcam.ui.capture.Running.What.VOICE
                        ? com.fadcam.ui.lobby.comic.CaptureFirst.Way.VOICE : running.what == com.fadcam.ui.capture.Running.What.SCREEN
                        ? com.fadcam.ui.lobby.comic.CaptureFirst.Way.SCREEN : com.fadcam.ui.lobby.comic.CaptureFirst.Way.FILM, false);
                routeTab(TAB_CAPTURE);
            }
            else if (r.id == ROOM_CAPTURE && !fresh && voiceIsLast) {
                com.fadcam.ui.capture.CaptureFragment.come(requireContext(), com.fadcam.ui.lobby.comic.CaptureFirst.Way.VOICE, false);
                routeTab(TAB_CAPTURE);
            }
            else if (r.id == ROOM_CAPTURE && (fresh || newestTake == null)) {
                com.fadcam.ui.lobby.comic.CaptureFirst.Way way =
                        com.fadcam.ui.lobby.comic.CaptureFirst.Way.of(com.fadcam.ui.lobby.comic.ComicPrefs.filmed(requireContext()));
                if (comic != null && (way == null || !fresh)) openCaptureFirst();      // nothing filmed yet: the panel shows what it can do
                else if (way == null) startNewInRoom();
                else film(way, false);
            }
            else if (fresh) startNewInRoom();
            else if (r.id == ROOM_CAPTURE && newestTake != null) openRecent(newestTake);
            else if (r.id == ROOM_JOYBRUSH && !drawings.isEmpty()) openDrawing(drawings.get(0).file);   // the one on the panel
            else enterRoom();
            return;
        }
    }

    /** What Capture can do, over the page: until something there was picked, and again when its corner is held. */
    @Nullable private com.fadcam.ui.lobby.comic.CaptureFirst captureFirst;

    private void openCaptureFirst() {
        if (captureFirst != null || comic == null) return;
        ViewGroup page = (ViewGroup) comic.getParent();
        captureFirst = new com.fadcam.ui.lobby.comic.CaptureFirst(requireContext(), Studio.ROOM_CAPTURE, Studio.ROOM_SPRITE, 
                new com.fadcam.dualcam.DualCameraCapability(requireContext()).isSupported(), new com.fadcam.ui.lobby.comic.CaptureFirst.Host() {
            @Override public boolean take(@NonNull com.fadcam.ui.lobby.comic.CaptureFirst.Way way) {
                if (!isAdded()) return false;
                if (way == com.fadcam.ui.lobby.comic.CaptureFirst.Way.FOUR) { askWhichPhone(); return false; }
                // the floating recorder needs a yes from Android first: remembered when it is there
                if (way != com.fadcam.ui.lobby.comic.CaptureFirst.Way.SCREEN || com.fadcam.fadrec.ui.OverlayLauncher.canDraw(requireContext())) {
                    com.fadcam.ui.lobby.comic.ComicPrefs.setFilmed(requireContext(), way.key);
                }
                film(way, true);
                return true;
            }
            @Override public void gone() {
                captureFirst = null;
                hideUnder(false);
                if (isAdded()) syncHeroMotion();           // the page is in front again, and flies back out of Capture
            }
        });
        page.addView(captureFirst, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        comic.setFront(false);                             // out of reach while the other one lies over it
        hideUnder(true);
        captureFirst.come(requireActivity().getOnBackPressedDispatcher(), getViewLifecycleOwner());
    }

    /** Back, while the lobby is in front: true when something over it was closed. */
    public boolean back() {
        if (captureFirst == null) return false;
        captureFirst.leave();
        return true;
    }

    /** What lies under Capture's first page is not read out, and no key goes there. */
    private void hideUnder(boolean on) {
        ViewGroup page = comic == null ? null : (ViewGroup) comic.getParent();
        if (page == null) return;
        for (int i = 0; i < page.getChildCount(); i++) {
            View v = page.getChildAt(i);
            if (v instanceof com.fadcam.ui.lobby.comic.CaptureFirst || !(v instanceof ViewGroup)) continue;
            v.setImportantForAccessibility(on ? View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS : View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
            ((ViewGroup) v).setDescendantFocusability(on ? ViewGroup.FOCUS_BLOCK_DESCENDANTS : ViewGroup.FOCUS_BEFORE_DESCENDANTS);
        }
    }

    /** Film together: both people tap it, each on a phone of their own, so each says which one theirs is. */
    private void askWhichPhone() {
        android.app.Activity a = requireActivity();
        com.google.android.material.bottomsheet.BottomSheetDialog d = new com.google.android.material.bottomsheet.BottomSheetDialog(a);
        LinearLayout all = new LinearLayout(a);
        all.setOrientation(LinearLayout.VERTICAL);
        all.setPadding(0, 0, 0, com.fadcam.ui.faditor.SheetKit.dp(a, 12));
        all.addView(com.fadcam.ui.faditor.SheetKit.header(a, getString(R.string.capture_first_four), null).view);
        boolean[] said = new boolean[1];
        for (int k = 0; k < 2; k++) {
            boolean joins = k == 1;
            LinearLayout row = com.fadcam.ui.faditor.SheetKit.row(a, joins ? "videocam" : "grid_view",
                    getString(joins ? R.string.fleet_join : R.string.capture_first_leads), false, com.fadcam.ui.faditor.SheetKit.Trail.NONE, v -> {
                        said[0] = true;
                        d.dismiss();
                        com.fadcam.ui.lobby.comic.ComicPrefs.setFilmed(a, com.fadcam.ui.lobby.comic.CaptureFirst.Way.FOUR.key);
                        com.fadcam.ui.lobby.comic.ComicPrefs.setJoined(a, joins);
                        if (captureFirst != null) captureFirst.go();
                        if (isAdded()) film(com.fadcam.ui.lobby.comic.CaptureFirst.Way.FOUR, true);
                    }).view;
            all.addView(row);
            TextView how = com.fadcam.ui.faditor.SheetKit.subtitle(a, getString(joins ? R.string.capture_first_joins_for : R.string.capture_first_leads_for));
            all.addView(how);
        }
        d.setContentView(com.fadcam.ui.faditor.SheetKit.fitNavBar(all));
        com.fadcam.ui.faditor.SheetKit.install(d, null);
        d.getBehavior().setSkipCollapsed(true);
        d.getBehavior().setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
        d.setOnDismissListener(x -> { if (!said[0] && captureFirst != null) captureFirst.answered(); });
        d.show();
    }

    /** Said once, when they come back from the first thing they picked: the other ways are one long press away. */
    private void tellOfCorner() {
        if (comic == null || captureFirst != null || !isResumed() || isHidden()) return;
        android.content.Context c = requireContext();
        if (com.fadcam.ui.lobby.comic.ComicPrefs.filmed(c).isEmpty() || !com.fadcam.ui.lobby.comic.ComicPrefs.once(c, "corner")) return;
        com.fadcam.ui.dialogkit.JoyToast.makeText(c, R.string.capture_first_others, com.fadcam.ui.dialogkit.JoyToast.LENGTH_LONG).show();
    }

    /** Filming in this way; {@code first}: picked just now, so its own choices open with it. */
    private void film(@NonNull com.fadcam.ui.lobby.comic.CaptureFirst.Way way, boolean first) {
        boolean floating = way == com.fadcam.ui.lobby.comic.CaptureFirst.Way.SCREEN;
        if (floating) { floatingMenu(); return; }
        if (way == com.fadcam.ui.lobby.comic.CaptureFirst.Way.FOUR) {
            android.app.Activity a = requireActivity();
            if (com.fadcam.ui.lobby.comic.ComicPrefs.joined(a)) { startActivity(cc.joycreator.fleet.JoinCameraActivity.intent(a)); return; }
            routeTab(TAB_REMOTE);                          // where the phones that film together are
            if (first) a.getWindow().getDecorView().postDelayed(() -> {
                if (!a.isFinishing() && !a.isDestroyed()) cc.joycreator.fleet.AddPhoneSheet.show(a);
            }, 450);
            return;
        }
        com.fadcam.ui.capture.CaptureFragment.come(requireContext(), way, first);
        routeTab(TAB_CAPTURE);
    }

    /** Joy Portal, in a version of the app that has it. */
    @Nullable
    private Intent portalDoor() {
        try {
            return (Intent) Class.forName("cc.joycreator.portal.PortalActivity")
                    .getMethod("intent", android.content.Context.class).invoke(null, requireContext());
        } catch (ReflectiveOperationException | RuntimeException none) {
            return null;
        }
    }

    /** DR2-e: the search palette, over the lobby. */
    private void openPalette() {
        if (isAdded()) com.fadcam.ui.nav.SearchPalette.show(this, this::openRoomByKey);
    }

    /** DR2-e: the palette and the floor fan enter a room (by its launch key) exactly as the dial and New do. */
    private void openRoomByKey(@NonNull String key, boolean makeNew) {
        if (comic != null) { openPanel(key, makeNew); return; }
        for (int i = 0; i < rooms.size(); i++) {
            if (!roomKey(rooms.get(i).id).equals(key)) continue;
            active = i; paintMarquee(); paintHero();
            if (makeNew) startNewInRoom(); else enterRoom();
            return;
        }
    }


    /** Set once the user waves the line away, so it does not nag within a session. */
    private boolean botDismissed = false;

    /**
     * JOYBOT'S ONE LINE — the only thing on this screen that changes because of what you
     * DID rather than what you tapped.
     *
     * <p><b>The rule that governs it: it may only say things it has verified.</b> Every
     * observation below is computed from data already in hand — a count, or a comparison of
     * two timestamps. There is deliberately no branch that estimates, predicts or rounds a
     * number up to sound impressive. A front door that invents a statistic is a front door
     * you stop believing, and then the AI everywhere else in the app inherits that doubt.</p>
     *
     * <p>When there is nothing true and useful to say, it says nothing and takes up no
     * height. Silence is a valid state.</p>
     */
    private void paintBotLine() {
        if (botLine == null) return;
        if (botDismissed || comic != null) { botLine.setVisibility(View.GONE); return; }

        String message = null;
        String yesLabel = null;
        Runnable onYes = null;

        int captures = 0;
        long newestCapture = 0L;
        for (Recent r : recents) {
            // Only what the camera or screen recorder made. Drawings, exports, photos and
            // streams also have no project, and counting them made this line say "3 recordings"
            // to someone who had only drawn three pictures.
            if (r.projectId == null && (r.kind == Kind.RECORDING || r.kind == Kind.SCREEN)) {
                captures++;
                if (r.when > newestCapture) newestCapture = r.when;
            }
        }
        long newestProject = projects.isEmpty() ? 0L : projects.get(0).usedAt;

        if (!projects.isEmpty() && newestCapture > newestProject && captures > 0) {
            // TRUE BY CONSTRUCTION: the newest thing you captured is more recent than the
            // newest thing you edited. It does not claim the clip is unused - only that it
            // arrived after your last edit, which is exactly what the sentence says.
            message = getString(R.string.lobbyv2_bot_newest_recording);
            yesLabel = getString(R.string.lobbyv2_bot_open_library);
            onYes = () -> openLibrary(false);
        } else if (projects.isEmpty() && captures > 0) {
            message = getResources().getQuantityString(
                    R.plurals.lobbyv2_bot_recordings_no_projects, captures, captures);
            yesLabel = getString(R.string.lobby_act_start);
            onYes = () -> openProjects(true);
        }

        if (message == null) { botLine.setVisibility(View.GONE); return; }

        botLineText.setText(message);
        botLineYes.setText(yesLabel);
        final Runnable action = onYes;
        botLineYes.setOnClickListener(v -> { if (action != null) action.run(); });
        androidx.appcompat.widget.TooltipCompat.setTooltipText(botLineYes, botLineYes.getText());
        Motion.press(botLineYes);
        if (botLine.getVisibility() != View.VISIBLE) {
            botLine.setVisibility(View.VISIBLE);
            Motion.enter(botLine, 0);
        }
    }

    // ── the cycling stat ────────────────────────────────────────────────────

    /**
     * Everything the old Home screen spent a third of the display on — storage, time left,
     * project count — in one line that changes every few seconds. When storage is genuinely
     * low it STOPS CYCLING and stays on the warning in amber, which is the only time that
     * number has ever deserved attention.
     */
    private boolean statLow;

    private void startStatCycle() {
        statTick = new Runnable() {
            @Override public void run() {
                if (!isAdded() || statText == null) return;
                // Measured off the main thread on resume (recordingVolumeFree); -1 when the
                // volume recordings go to cannot be known, and then storage is simply not shown.
                long free = freeBytes;
                boolean known = free > 0;
                boolean low = known && free < 2L * 1024 * 1024 * 1024;
                if (comic != null && low != statLow) {     // on the page of panels this line speaks up only when it matters
                    statLow = low;
                    View line = (View) statText.getParent();
                    line.setVisibility(low && line.getWidth() >= dp(56) ? View.VISIBLE : View.INVISIBLE);
                }
                if (low) {
                    statIcon.setText("warning");
                    statIcon.setTextColor(WARN);
                    statText.setTextColor(WARN);
                    statText.setText(getString(R.string.lobbyv2_stat_low, humanBytes(free)));
                } else {
                    statIcon.setTextColor(DIMMER);
                    statText.setTextColor(DIM);
                    // Without a known free space only the project count is true, so only it shows.
                    switch (known ? statIndex % 3 : 1) {
                        case 0:
                            statIcon.setText("storage");
                            statText.setText(getString(R.string.lobbyv2_stat_free, humanBytes(free)));
                            break;
                        case 1:
                            // Before the first read finishes the count is unknown, not zero: say nothing.
                            if (lastProjects == null && projects.isEmpty()) {
                                statIcon.setText("");
                                statText.setText("");
                                break;
                            }
                            statIcon.setText("movie_edit");
                            statText.setText(getResources().getQuantityString(
                                    R.plurals.lobbyv2_stat_projects, projects.size(), projects.size()));
                            break;
                        default:
                            statIcon.setText("timer");
                            statText.setText(getString(R.string.lobbyv2_time_left, approxRecordingTime(free)));
                            break;
                    }
                    statIndex++;
                }
                ui.postDelayed(this, 3400L);
            }
        };   // onResume starts it
    }


    // ── THE EXPORT HAIRLINE ─────────────────────────────────────────────────
    //
    // JoyRaptor, on the editor's version of this: "I like that it's out of the way and
    // it just adds a nice highlight color." It replaced a 58dp frosted strip in the
    // design, and the height that bought is what the New row and Joybot's line occupy.
    //
    // It is wired rather than merely drawn because a control that can never change is a
    // DEAD KNOB, and a dead knob is worse than a missing one. Export runs OUT OF PROCESS
    // so this listens to ExportService's broadcasts — LocalBroadcastManager is
    // in-process-only and would have silently received nothing.

    private final android.content.BroadcastReceiver exportWatch =
            new android.content.BroadcastReceiver() {
        @Override
        public void onReceive(android.content.Context c, android.content.Intent i) {
            if (i == null || i.getAction() == null || hairline == null) return;
            switch (i.getAction()) {
                case com.fadcam.ui.faditor.export.ExportService.ACTION_EXPORT_STARTED:
                    showHairline(0);
                    break;
                case com.fadcam.ui.faditor.export.ExportService.ACTION_EXPORT_PROGRESS:
                    // the extra is a fraction 0..1 (a float); read as an int it was always 0
                    showHairline(Math.max(0, com.fadcam.ui.livestrip.LiveJobs.percentOf(i.getFloatExtra(
                            com.fadcam.ui.faditor.export.ExportService.EXTRA_PROGRESS, 0f))));
                    break;
                default:
                    // completed, error or cancelled — all of them mean "stop showing a bar".
                    // The RESULT belongs in the recents row, which reloads on resume anyway.
                    hairline.setVisibility(View.GONE);
                    break;
            }
        }
    };

    private void showHairline(int percent) {
        if (hairline == null) return;
        hairline.setVisibility(View.VISIBLE);
        if (hairlineFill == null) {
            // One fill view, created once: a 2dp bar that grows. Animating a WIDTH would
            // relayout the whole screen every frame, so it scales on the X axis instead,
            // which is a compositor-only property.
            hairlineFill = new View(requireContext());
            hairlineFill.setBackground(linearGradient(Studio.GO, Studio.GO_END));
            ((ViewGroup) hairline.getParent()).addView(hairlineFill,
                    ((ViewGroup) hairline.getParent()).indexOfChild(hairline) + 1,
                    new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(2)));
            hairlineFill.setPivotX(0f);
        }
        hairlineFill.setVisibility(View.VISIBLE);
        float target = Math.max(0f, Math.min(1f, percent / 100f));
        hairlineFill.animate().cancel();
        hairlineFill.animate().scaleX(target)
                .setDuration(Motion.MENU).setInterpolator(Motion.LINEAR).start();
    }

    private void registerExportWatch() {
        android.content.IntentFilter f = new android.content.IntentFilter();
        f.addAction(com.fadcam.ui.faditor.export.ExportService.ACTION_EXPORT_STARTED);
        f.addAction(com.fadcam.ui.faditor.export.ExportService.ACTION_EXPORT_PROGRESS);
        f.addAction(com.fadcam.ui.faditor.export.ExportService.ACTION_EXPORT_COMPLETED);
        f.addAction(com.fadcam.ui.faditor.export.ExportService.ACTION_EXPORT_ERROR);
        f.addAction(com.fadcam.ui.faditor.export.ExportService.ACTION_EXPORT_CANCELLED);
        try {
            androidx.core.content.ContextCompat.registerReceiver(requireContext(), exportWatch, f,
                    androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
        } catch (Exception e) {
            FLog.w("Lobby", "export watch not registered", e);
        }
    }

    private void unregisterExportWatch() {
        try { requireContext().unregisterReceiver(exportWatch); } catch (Exception ignored) { }
    }

    // ── data ────────────────────────────────────────────────────────────────

    /**
     * The lobby's disk reads (projects, drawings), one at a time and never on the main thread:
     * {@code listProjects} parses every project's file, and a big library would stall the front door.
     */
    private static final ExecutorService DATA_IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "lobby-read");
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });

    /** What the last read found, kept across visits so a new lobby paints at once instead of empty. */
    @Nullable private static List<ProjectStorage.ProjectSummary> lastProjects;
    @Nullable private static List<cc.joycreator.joybrush.android.library.DrawingLibrary.Drawing> lastDrawings;
    @Nullable private static List<Recent> lastRecents;
    /** Free bytes where recordings go (recordingVolumeFree), or -1 when not known; kept across visits. */
    private static long freeBytes = -1L;

    /** Bumped by every read, so an older read that lands late is dropped rather than painted. */
    private int readGeneration;

    /** Read projects and drawings off the main thread, then repaint once with what was found. */
    private void reloadAsync() {
        final int gen = ++readGeneration;
        final android.content.Context app = requireContext().getApplicationContext();
        DATA_IO.execute(() -> {
            final List<ProjectStorage.ProjectSummary> p = readProjects(app);
            final List<cc.joycreator.joybrush.android.library.DrawingLibrary.Drawing> d = readDrawings(app);
            final long free = recordingVolumeFree(app);
            ui.post(() -> {
                if (gen != readGeneration || !isAdded() || getView() == null) return;
                freeBytes = free;
                projects = p;
                drawings = d;
                lastProjects = p;
                lastDrawings = d;
                paintHero();
                loadRecentsAsync();
            });
        });
    }

    @NonNull
    private static List<ProjectStorage.ProjectSummary> readProjects(@NonNull android.content.Context app) {
        try {
            List<ProjectStorage.ProjectSummary> all = new ProjectStorage(app).listProjects();
            return all == null ? new ArrayList<>() : all;
        } catch (Exception e) {
            FLog.w("Lobby", "listProjects failed", e);
            return new ArrayList<>();
        }
    }

    // ── Joy Brush drawings ──────────────────────────────────────────────────
    // The owner, 2026-10-14: the lobby "doesn't show any previews of your most recent work, or the
    // ability to organize or navigate files or even create new ones." The Joy Brush room now shows
    // the last drawing (its picture, Carry on, New), its row is the drawings, and the row's door
    // opens every drawing (DrawingsActivity: open, rename, delete to Trash).

    /** Read off the main thread on every resume (reloadAsync): paintHero runs on every marquee tick and must not touch the disk. */
    private List<cc.joycreator.joybrush.android.library.DrawingLibrary.Drawing> drawings = new ArrayList<>();

    /** When each drawing's picture was last written, at the last read. Only {@link #DATA_IO} touches it. */
    private static final java.util.Map<String, Long> DRAWN_AT = new java.util.HashMap<>();

    @NonNull
    private static List<cc.joycreator.joybrush.android.library.DrawingLibrary.Drawing> readDrawings(
            @NonNull android.content.Context app) {
        try {
            List<cc.joycreator.joybrush.android.library.DrawingLibrary.Drawing> out =
                    new ArrayList<>(cc.joycreator.joybrush.android.library.DrawingLibrary.list(app));
            // A thumbnail is redrawn in place as the drawing changes: forget the old picture when it was.
            for (cc.joycreator.joybrush.android.library.DrawingLibrary.Drawing d : out) {
                if (d.thumbPath == null) continue;
                Long at = new File(d.thumbPath).lastModified();
                if (!at.equals(DRAWN_AT.put(d.thumbPath, at))) THUMBS.remove(d.thumbPath);
            }
            return out;
        } catch (Exception e) {
            FLog.w("Lobby", "drawing list failed", e);
            return new ArrayList<>();
        }
    }

    /** Drawings in the Joy Creator folder the app doesn't have yet (a reinstall, Trash): once per visit. */
    private long drawingsSyncedAt = -1;
    /** Coming back to the lobby looks again after this long: another device may have changed the folder meanwhile (BAK-2). */
    private static final long LOOK_AGAIN_MS = 2 * 60_000L;

    private void syncDrawingsOnce() {
        long at = android.os.SystemClock.elapsedRealtime();
        if (drawingsSyncedAt >= 0 && at - drawingsSyncedAt < LOOK_AGAIN_MS) return;
        drawingsSyncedAt = at;
        final android.content.Context app = requireContext().getApplicationContext();
        final boolean folder = com.fadcam.joyfolder.android.JoyFolderHome.isChosen(app);
        // A few steps, each queued on the folder thread only when the one before is done, so something the person
        // asked for (a Move to Trash, a save) waits behind one step, never behind all three (LIB-trash, 12-11: a
        // Library Move to Trash waited 140 s on the Note 9 behind this). The folder is walked once, by the first step.
        final java.util.concurrent.ExecutorService io = com.fadcam.joyfolder.android.JoyFolderHome.io();
        final int[] added = {0};
        final Runnable thumbnails = () -> {
            try {
                added[0] += cc.joycreator.joybrush.android.library.DrawingLibrary.fillMissingThumbnails(app);
            } catch (Exception e) {
                FLog.w("Lobby", "drawing thumbnails failed", e);
            }
            if (added[0] > 0) ui.post(() -> {
                if (!isAdded()) return;
                reloadAsync();
            });
        };
        final Runnable supplies = () -> {
            try {
                // Characters and fonts: a copy for each that has none, and back what the folder holds (audit F6).
                added[0] += com.fadcam.joyfolder.studio.SuppliesFolderCopy.sync(app);
            } catch (Exception e) {
                FLog.w("Lobby", "supplies sync failed", e);
            }
            io.execute(thumbnails);
        };
        final Runnable projects = () -> {
            try {
                // Projects the folder has and the app has not (a restore cut short, a folder still being copied over), and
                // what another device changed (BAK-2). They used to wait for a visit to the folder's own screen.
                added[0] += com.fadcam.joyfolder.studio.StudioMirror.takeNews(app, null);
            } catch (Exception e) {
                FLog.w("Lobby", "projects not looked at in the folder", e);
            }
            io.execute(() -> {
                cc.joycreator.foldergone.GoneLook.run(app);   // after the news: what is new here is known by then
                io.execute(supplies);
            });
        };
        io.execute(() -> {
            try {
                if (folder) added[0] += cc.joycreator.joybrush.android.library.DrawingLibrary.syncFromFolder(app);
            } catch (Exception e) {
                FLog.w("Lobby", "drawing sync failed", e);
            }
            io.execute(folder ? projects : thumbnails);
        });
    }

    /** FOLDER-delete: what was deleted from the synced folder is in the Trash now, or is asked about when it is much. */
    private void goneSeen(@Nullable cc.joycreator.foldergone.GonePass.Outcome o, boolean answered) {
        if (!isAdded()) return;
        if (o != null && o.trashed > 0) {
            com.fadcam.ui.dialogkit.JoyToast.done(requireContext(),
                    getResources().getQuantityString(R.plurals.folder_gone_trashed, o.trashed, o.trashed), android.widget.Toast.LENGTH_LONG).show();
            reloadAsync();
            loadGlanceSoon();
        }
        if (answered && (o == null || o.failed > 0)) {
            com.fadcam.ui.dialogkit.JoyToast.makeText(requireContext(), R.string.folder_gone_failed, android.widget.Toast.LENGTH_LONG).show();
        }
        if (o == null || !isResumed()) return;
        if (o.askItems > 0 && !answered) cc.joycreator.foldergone.GoneLook.ask(requireActivity(), o, a -> goneSeen(a, true));
    }

    private void openDrawing(@Nullable String file) {
        android.content.Context c = requireContext();
        if (file == null) {
            // EVD-q: a new drawing is the screen's size at once ("New at size…" / a hold on New asks the size).
            startActivity(cc.joycreator.joybrush.android.picture.NewDrawingActivity.intent(c));
            return;
        }
        startActivity(cc.joycreator.joybrush.android.library.DrawingLibrary.openIntent(c, file));
    }

    private void openAllDrawings() {
        startActivity(new Intent(requireContext(), cc.joycreator.joybrush.android.library.DrawingsActivity.class));
    }

    private void openProject(String id) {
        Intent i = new Intent(requireContext(), FaditorEditorActivity.class);
        i.putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, id);
        startActivity(i);
    }

    /**
     * THUMBNAILS. The hero is the first thing anyone sees, and a flat gradient reads as an
     * unfinished screen rather than as a design. A real frame from the user's own project is
     * what makes the lobby feel like it belongs to them.
     *
     * <p>Three rules, because MediaMetadataRetriever is slow and unforgiving:</p>
     * <ol>
     *   <li><b>Never on the main thread.</b> A 4K frame decode is tens of milliseconds and
     *       this runs while the lobby is being laid out.</li>
     *   <li><b>Cache by URI.</b> The same project appears as the hero AND as a recents card,
     *       and the user will scroll back and forth over both.</li>
     *   <li><b>Fail silently to the room's wash.</b> A missing file must never be an error
     *       state on the front door — that is what the corner cut and the name are for.</li>
     * </ol>
     */
    private static final LruCache<String, Bitmap> THUMBS = new LruCache<String, Bitmap>(24) {
        @Override protected int sizeOf(@NonNull String key, @NonNull Bitmap value) { return 1; }
    };
    private static final ExecutorService THUMB_IO = Executors.newFixedThreadPool(2);

    /** Let go of the lobby's picture cache when the app goes to the background; cards reload their own. */
    public static int trimMemory() {
        int n = THUMBS.size();
        THUMBS.evictAll();
        LobbyMemory.trim();
        return n;
    }

    private void loadThumbInto(@NonNull ImageView target, @Nullable String uriString) {
        loadThumbInto(target, uriString, null);
    }

    /** As above; {@code shown} runs on the main thread once the real picture is in place. */
    private void loadThumbInto(@NonNull ImageView target, @Nullable String uriString, @Nullable Runnable shown) {
        if (uriString == null || uriString.isEmpty()) return;
        target.setTag(R.id.lobby_thumb_tag, uriString);

        Bitmap cached = THUMBS.get(uriString);
        if (cached != null) { target.setImageBitmap(cached); if (shown != null) shown.run(); return; }
        Bitmap last = LobbyMemory.picture(uriString);
        if (last != null) target.setImageBitmap(last);      // last time's small copy, until the real one is read

        final boolean big = target == heroArt;
        final android.content.Context app = requireContext().getApplicationContext();
        THUMB_IO.execute(() -> {
            Bitmap bmp = decodeFrame(uriString);
            if (bmp == null) { UNREADABLE.add(uriString); return; }
            UNREADABLE.remove(uriString);
            THUMBS.put(uriString, bmp);
            LobbyMemory.keepPicture(app, uriString, bmp, big);
            ui.post(() -> {
                if (!isAdded()) return;
                // The row recycles nothing, but the hero DOES change while a decode is in
                // flight. Without this check, switching rooms mid-decode paints the old
                // project's frame onto the new room's hero.
                Object want = target.getTag(R.id.lobby_thumb_tag);
                if (want instanceof String && want.equals(uriString)) {
                    target.setImageBitmap(bmp);
                    if (shown != null) shown.run();
                }
            });
        });
    }

    /** What a recents card is, in words (a TextLab look says the wing's one name). */
    @NonNull
    private String kindWords(@NonNull Kind k) {
        return k == Kind.TEXT_LOOK
                ? getString(k.label, getString(R.string.lobby_room_textlab).toUpperCase(Locale.getDefault()))
                : getString(k.label);
    }

    /**
     * A moving preview sheet on a recents card (a look's {@code .5x4.sprite.webp}): decoded only as large as its cells
     * need, played a frame at a time as the Library's card plays it ({@link com.fadcam.ui.library.SheetDrawable});
     * held on its first frame when the phone's animations are off. 12-05 Note 9: the card showed the whole sheet.
     */
    private void loadSheetInto(@NonNull ImageView target, @Nullable String path, @NonNull String sheet) {
        if (path == null || path.isEmpty()) return;
        final String key = path + "#sheet";
        target.setTag(R.id.lobby_thumb_tag, key);
        final boolean still = LobbyHeroMotion.animationsOff(requireContext());
        final int cellPx = dp(RECENT_THUMB_DP);
        Bitmap cached = THUMBS.get(key);
        if (cached != null) { showSheet(target, cached, sheet, still); return; }
        THUMB_IO.execute(() -> {
            Bitmap bmp = decodeSheet(path, sheet, cellPx);
            if (bmp == null) return;
            THUMBS.put(key, bmp);
            ui.post(() -> {
                if (!isAdded() || !key.equals(target.getTag(R.id.lobby_thumb_tag))) return;
                showSheet(target, bmp, sheet, still);
            });
        });
    }

    private static void showSheet(@NonNull ImageView target, @NonNull Bitmap bmp, @NonNull String sheet, boolean still) {
        com.fadcam.ui.library.SheetDrawable d = com.fadcam.ui.library.SheetDrawable.of(bmp, sheet);
        if (d == null) { target.setImageBitmap(bmp); return; }
        d.setPlaying(!still);
        target.setImageDrawable(d);
        if (!still && target.isShown()) d.start();
    }

    /** The sheet at the size its cells need (each cell about {@code cellPx} tall), never the whole 2 MP file. */
    @Nullable
    private Bitmap decodeSheet(@NonNull String path, @NonNull String sheet, int cellPx) {
        com.fadcam.joyfolder.SheetName grid = com.fadcam.joyfolder.SheetName.parse(sheet);
        if (grid == null) return decodeFrame(path);
        try {
            Uri u = Uri.parse(path);
            String file = u.getScheme() == null ? path : u.getPath();
            boolean onDisk = file != null && new File(file).exists();
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            if (onDisk) {
                android.graphics.BitmapFactory.decodeFile(file, o);
            } else {
                try (java.io.InputStream in = requireContext().getContentResolver().openInputStream(u)) {
                    android.graphics.BitmapFactory.decodeStream(in, null, o);
                }
            }
            int cellH = o.outHeight / Math.max(1, grid.rows);
            int sample = 1;
            while (cellH / (sample * 2) >= cellPx) sample *= 2;
            o.inJustDecodeBounds = false;
            o.inSampleSize = sample;
            if (onDisk) return android.graphics.BitmapFactory.decodeFile(file, o);
            try (java.io.InputStream in = requireContext().getContentResolver().openInputStream(u)) {
                return android.graphics.BitmapFactory.decodeStream(in, null, o);
            }
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }

    // ── a room's own example, before there is anything of the person's there (owner's picks, 12-23) ──

    @Nullable private com.fadcam.ui.lobby.hero.HeroExample example;
    /** The example's quiet button ("Try this one", "Just watch", "Look around"), at the start of the hero's row. */
    private TextView heroQuiet;
    /** The coloured button's own text size: the example's two shrink together when large text would push one off the row. */
    private float heroActionPx;

    private void fitExampleButtons() {
        View row = (View) heroAction.getParent();
        int room = (row.getWidth() > 0 ? row.getWidth() : getResources().getDisplayMetrics().widthPixels) - row.getPaddingLeft() - row.getPaddingRight() - dp(16);
        float size = heroActionPx;
        for (int i = 0; i < 12; i++, size *= 0.92f) {
            heroQuiet.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size);
            heroAction.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size);
            float need = heroQuiet.getPaint().measureText(heroQuiet.getText().toString()) + heroQuiet.getPaddingLeft() + heroQuiet.getPaddingRight()
                    + heroAction.getPaint().measureText(heroAction.getText().toString()) + heroAction.getPaddingLeft() + heroAction.getPaddingRight();
            if (need <= room) return;
        }
    }

    private void buildExample() {
        example = new com.fadcam.ui.lobby.hero.HeroExample(requireContext());
        example.setVisibility(View.GONE);
        hero.addView(example, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout row = (LinearLayout) heroAction.getParent();
        heroQuiet = new TextView(requireContext());
        heroQuiet.setGravity(android.view.Gravity.CENTER);
        heroQuiet.setSingleLine(true);
        heroActionPx = heroAction.getTextSize();
        heroQuiet.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, heroActionPx);
        heroQuiet.setTextColor(Studio.INK);
        heroQuiet.setPadding(dp(16), 0, dp(16), 0);
        heroQuiet.setBackground(pill(Studio.RAISED, dp(999)));
        heroQuiet.setTypeface(heroAction.getTypeface());
        heroQuiet.setVisibility(View.GONE);
        row.addView(heroQuiet, 0, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)));
        // the example goes on behind the buttons
        row.addOnLayoutChangeListener((x, l, t, rr, b, ol, ot, or, ob) -> {
            com.fadcam.ui.lobby.hero.HeroExample now = example;
            if (now != null && b - t != ob - ot) now.post(() -> now.setReach(b - t));
        });
    }

    /**
     * The example this room shows now, or null: only when there is nothing of the person's own, and never while that is not
     * known yet or their folder can't be reached. The newest sheet comes from the Library's reading; the other two rooms know at once.
     */
    @Nullable
    private com.fadcam.ui.lobby.hero.HeroExample.Kind exampleOf(@NonNull Room r, boolean hasContent) {
        if (comic != null) return null;                    // its buttons can't be reached inside a panel; the demo plays there
        if (hasContent || folderAway) return null;
        if (r.id == ROOM_VIZ) return com.fadcam.ui.lobby.hero.HeroExample.Kind.MUSIC;
        if (r.id == ROOM_TEXTLAB) return com.fadcam.ui.lobby.hero.HeroExample.Kind.TITLES;
        return r.id == ROOM_SPRITE && libraryItems >= 0 ? com.fadcam.ui.lobby.hero.HeroExample.Kind.SPRITES : null;
    }

    private void paintExample(@NonNull Room r, @Nullable com.fadcam.ui.lobby.hero.HeroExample.Kind ex) {
        if (example == null) return;
        boolean on = ex != null;
        heroQuiet.setVisibility(on ? View.VISIBLE : View.GONE);
        heroBar.setVisibility(on ? View.GONE : View.VISIBLE);
        // the box's edges hold a drifting picture in; the example reaches past the lower one, behind the buttons
        hero.setClipToOutline(!on);
        hero.setClipChildren(!on);
        if (!on) {
            example.hide();
            heroAction.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, heroActionPx);
            return;
        }
        heroEmpty.setVisibility(View.GONE);
        android.content.Context c = requireContext();
        example.show(ex, r.gradA, r.gradB, com.fadcam.ui.lobby.hero.HeroDemo.moves(com.fadcam.ui.lobby.hero.HeroPrefs.mode(c),
                LobbyHeroMotion.animationsOff(c), com.fadcam.ui.lobby.hero.HeroRest.batterySaver(c)));
    }

    /** The two buttons under the example, and the picture itself, which does what the quiet one does. */
    private void offerExample(@NonNull Room r, @NonNull com.fadcam.ui.lobby.hero.HeroExample.Kind ex) {
        View heroNew = getView() == null ? null : getView().findViewById(R.id.lobby_hero_new);
        if (heroNew != null) heroNew.setVisibility(View.GONE);
        heroQuiet.setText(ex.quiet);
        androidx.appcompat.widget.TooltipCompat.setTooltipText(heroQuiet, getString(ex.quietTip));
        heroQuiet.setOnClickListener(v -> tryExample(ex));
        Motion.press(heroQuiet);
        heroAction.setText(ex.go);
        androidx.appcompat.widget.TooltipCompat.setTooltipText(heroAction, getString(ex.goTip));
        heroAction.setOnClickListener(v -> startWithMine(ex));
        fitExampleButtons();
        hero.setOnClickListener(v -> tryExample(ex));
        hero.setContentDescription(getString(R.string.lobby_ex_a11y, r.title, getString(ex.title), getString(ex.quiet)));
    }

    private void tryExample(@NonNull com.fadcam.ui.lobby.hero.HeroExample.Kind ex) {
        if (ex != com.fadcam.ui.lobby.hero.HeroExample.Kind.SPRITES) { if (com.fadcam.ui.library.OpenOnce.ok()) enterRoom(); return; }
        if (!com.fadcam.ui.library.OpenOnce.ok()) return;
        startActivity(new Intent(requireContext(), com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity.class)
                .putExtra(com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity.EXTRA_NEW_PROJECT, true)
                .putExtra(com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity.EXTRA_EXAMPLE, com.fadcam.ui.lobby.hero.HeroExample.SPRITE));
    }

    private void startWithMine(@NonNull com.fadcam.ui.lobby.hero.HeroExample.Kind ex) {
        if (ex == com.fadcam.ui.lobby.hero.HeroExample.Kind.SPRITES) { newSheet(); return; }
        if (!com.fadcam.ui.library.OpenOnce.ok()) return;
        startActivity(ex == com.fadcam.ui.lobby.hero.HeroExample.Kind.MUSIC
                ? new Intent(requireContext(), com.fadcam.vislab.room.VisLabActivity.class)
                        .putExtra(com.fadcam.vislab.room.VisLabActivity.EXTRA_PICK_SONG, true)
                : new Intent(requireContext(), cc.joycreator.textlab.TextLabActivity.class)
                        .putExtra(cc.joycreator.textlab.TextLabActivity.EXTRA_TYPE, true));
    }

    // ── LOB-DEMO: a room's demo clip ───────────────────────────────────────────────────

    /** The demo the hero shows now ("demo:" and its link), or "" for none. */
    @NonNull private String heroDemo = "";
    /** Clips that could not be read: their rooms keep today's box. */
    private static final java.util.Set<String> BAD_DEMOS = new java.util.HashSet<>();
    private final com.fadcam.ui.lobby.hero.HeroRest heroRest = new com.fadcam.ui.lobby.hero.HeroRest();

    /** The room's own colour, filling a hero that has no picture. */
    private void paintNothingYet(@NonNull Room r) {
        heroArt.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{ withAlpha(r.gradA, 0x47), withAlpha(r.gradB, 0x2B), Studio.SURFACE }));
    }

    @NonNull
    private static com.fadcam.ui.lobby.hero.HeroDemo.Room demoRoom(@NonNull Room r) {
        switch (r.id) {
            case ROOM_CAPTURE:  return com.fadcam.ui.lobby.hero.HeroDemo.Room.CAPTURE;
            case ROOM_SPRITE:   return com.fadcam.ui.lobby.hero.HeroDemo.Room.SPRITELAB;
            case ROOM_AVATAR:   return com.fadcam.ui.lobby.hero.HeroDemo.Room.AVATAR;
            case ROOM_VIZ:      return com.fadcam.ui.lobby.hero.HeroDemo.Room.MUSICSCAPE;
            case ROOM_JOYBRUSH: return com.fadcam.ui.lobby.hero.HeroDemo.Room.JOYBRUSH;
            case ROOM_TEXTLAB:  return com.fadcam.ui.lobby.hero.HeroDemo.Room.TITLESCREEN;
            default:            return com.fadcam.ui.lobby.hero.HeroDemo.Room.STUDIO;
        }
    }

    @Nullable
    private Uri demoClip(@NonNull Room r) {
        Uri clip = com.fadcam.ui.lobby.hero.HeroDemoFiles.clipOf(requireContext(), demoRoom(r));
        return clip == null || BAD_DEMOS.contains("demo:" + clip) ? null : clip;
    }

    /** Nothing of the person's own is in this room, for certain, and it has a clip to show instead. */
    private boolean showsDemo(@NonNull Room r, boolean hasContent) {
        // Capture always says it is ready; what is the person's own there is what they have filmed
        boolean own = r.id == ROOM_CAPTURE ? filmed : hasContent;
        boolean read = libraryItems >= 0 && (r.id != ROOM_STUDIO || lastProjects != null)
                && (r.id != ROOM_JOYBRUSH || lastDrawings != null);
        return com.fadcam.ui.lobby.hero.HeroDemo.shows(read, own, false, folderAway, demoClip(r) != null);
    }

    /** The clip's first picture at once, then the clip over it. */
    private void playDemo(@NonNull Uri clip, @NonNull String tag) {
        if (heroMotion == null) return;
        android.content.Context app = requireContext().getApplicationContext();
        if (heroArt.getDrawable() != null) { moveDemo(clip, app); return; }
        THUMB_IO.execute(() -> {
            Bitmap known = THUMBS.get(tag);
            Bitmap first = known != null ? known : com.fadcam.ui.lobby.hero.HeroDemoFiles.firstPicture(app, clip);
            if (first != null) THUMBS.put(tag, first);
            ui.post(() -> {
                if (first == null) BAD_DEMOS.add(tag);
                if (!isAdded() || heroMotion == null || !tag.equals(heroArt.getTag(R.id.lobby_thumb_tag))) return;
                if (first == null) { paintHero(); return; }      // not a clip: today's box
                if (heroArt.getDrawable() == null) heroArt.setImageBitmap(first);
                moveDemo(clip, app);
            });
        });
    }

    private void moveDemo(@NonNull Uri clip, @NonNull android.content.Context app) {
        boolean moves = com.fadcam.ui.lobby.hero.HeroDemo.moves(com.fadcam.ui.lobby.hero.HeroPrefs.mode(app),
                LobbyHeroMotion.animationsOff(app), com.fadcam.ui.lobby.hero.HeroRest.batterySaver(app));
        heroMotion.playDemo(clip, moves);
        FLog.i("LobbyDemo", (moves ? "plays " : "rests ") + clip.getLastPathSegment());
    }

    /** The hero's picture is in: drift slowly over it. */
    private void driftHero() {
        if (heroMotion != null) heroMotion.drift();
    }

    /**
     * A VisLab or TextLab look (HERO-1): play its sharp clip when the room left one beside the still, else its older
     * moving sheet (decoded off the main thread), else drift over the still; the person's "Lobby pictures" choice and
     * the phone's "remove animations" decide first ({@link com.fadcam.ui.lobby.hero.HeroPick}). Checked against the
     * tag so a room switch mid-read changes nothing.
     */
    private void playHeroPreview(@Nullable String still) {
        playHeroPreview(still, 0);
    }

    /** A room makes its clip as the person leaves it, so it can land a moment after the lobby is back: look again. */
    private static final long[] HERO_LOOK_AGAIN_MS = {2500L, 6000L};

    /** @param tries how many times this still has been looked at already */
    private void playHeroPreview(@Nullable String still, int tries) {
        if (heroMotion == null || still == null) { driftHero(); return; }
        android.content.Context app = requireContext().getApplicationContext();
        THUMB_IO.execute(() -> {
            java.io.File clip = com.fadcam.ui.lobby.hero.HeroFiles.clipBeside(still);
            boolean hasSheet = LobbyHeroMotion.sheetBeside(still) != null;
            com.fadcam.ui.lobby.hero.HeroPick.Shown shown = com.fadcam.ui.lobby.hero.HeroPick.choose(
                    com.fadcam.ui.lobby.hero.HeroPrefs.mode(app), clip != null, hasSheet,
                    LobbyHeroMotion.animationsOff(app));
            String[] name = new String[1];
            Bitmap sheet = shown == com.fadcam.ui.lobby.hero.HeroPick.Shown.SHEET
                    ? LobbyHeroMotion.readSheetBeside(still, name) : null;
            ui.post(() -> {
                if (!isAdded() || heroMotion == null) return;
                if (!still.equals(heroArt.getTag(R.id.lobby_thumb_tag))) return;
                switch (shown) {
                    case CLIP:
                        // a clip that will not play falls back to the old sheet, then the drift
                        heroMotion.playClip(clip, () -> {
                            if (isAdded() && still.equals(heroArt.getTag(R.id.lobby_thumb_tag))) playSheetOrDrift(still);
                        });
                        return;   // the best there is: no need to look again
                    case STILL:
                        heroMotion.still();
                        return;
                    default:
                        heroMotion.play(sheet, name[0]);   // a null sheet drifts
                }
                boolean wantsClip = com.fadcam.ui.lobby.hero.HeroPrefs.mode(app)
                        == com.fadcam.ui.lobby.hero.HeroPick.Mode.SHARP;
                if ((sheet == null || wantsClip) && tries < HERO_LOOK_AGAIN_MS.length) {
                    ui.postDelayed(() -> {
                        if (isAdded() && still.equals(heroArt.getTag(R.id.lobby_thumb_tag))
                                && heroMotion != null && !heroMotion.hasClip())
                            playHeroPreview(still, tries + 1);
                    }, HERO_LOOK_AGAIN_MS[tries]);
                }
            });
        });
    }

    /**
     * Studio's hero (HERO-1), cheapest first: (a) the project's newest export, muted, jumping between a few one-second
     * moments with short crossfades (zero rendering; {@link com.fadcam.ui.lobby.hero.HeroStudio}); else (d) the slow
     * drift over the project's frame. The person's "Lobby pictures" choice and the phone's "remove animations" decide
     * first. Checked against the tag so a room switch mid-read changes nothing.
     */
    private void playStudioHero(@NonNull ProjectStorage.ProjectSummary p, @Nullable String tag) {
        if (heroMotion == null || tag == null) { driftHero(); return; }
        android.content.Context app = requireContext().getApplicationContext();
        THUMB_IO.execute(() -> {
            com.fadcam.ui.lobby.hero.HeroPick.Mode mode = com.fadcam.ui.lobby.hero.HeroPrefs.mode(app);
            Uri export = mode == com.fadcam.ui.lobby.hero.HeroPick.Mode.SHARP
                    ? com.fadcam.ui.lobby.hero.HeroStudio.exportOf(app, p.id) : null;
            long[] at = export == null ? null
                    : com.fadcam.ui.lobby.hero.HeroStudio.momentsOf(app, p.id, export, p.lastModified);
            com.fadcam.ui.lobby.hero.HeroPick.Shown shown = com.fadcam.ui.lobby.hero.HeroPick.choose(
                    mode, at != null && at.length > 0, false, LobbyHeroMotion.animationsOff(app));
            ui.post(() -> {
                if (!isAdded() || heroMotion == null || !tag.equals(heroArt.getTag(R.id.lobby_thumb_tag))) return;
                if (shown == com.fadcam.ui.lobby.hero.HeroPick.Shown.CLIP) {
                    heroMotion.playMoments(export, at, com.fadcam.ui.lobby.hero.HeroStudio.PIECE_MS, () -> {
                        if (isAdded() && tag.equals(heroArt.getTag(R.id.lobby_thumb_tag))) driftHero();
                    });
                } else if (shown == com.fadcam.ui.lobby.hero.HeroPick.Shown.STILL) {
                    heroMotion.still();
                } else {
                    driftHero();
                }
            });
        });
    }

    /**
     * SpriteLab's hero (HERO-1): the newest sheet itself, live, at its own resolution and frame timing (nearest-neighbour
     * for pixel art), whole in the card; the old lobby's drift over its picture for the person who chose it, or when
     * the sheet cannot be read.
     */
    private void playSpriteHero(@NonNull com.fadcam.ui.library.LibraryItem part, @Nullable String tag) {
        if (heroMotion == null || tag == null) { driftHero(); return; }
        android.content.Context app = requireContext().getApplicationContext();
        THUMB_IO.execute(() -> {
            com.fadcam.ui.lobby.hero.HeroPick.Mode mode = com.fadcam.ui.lobby.hero.HeroPrefs.mode(app);
            com.fadcam.ui.lobby.hero.HeroSheetDrawable d = mode == com.fadcam.ui.lobby.hero.HeroPick.Mode.CLASSIC
                    ? null : com.fadcam.ui.lobby.hero.HeroSprite.read(app, part);
            boolean moving = mode == com.fadcam.ui.lobby.hero.HeroPick.Mode.SHARP && !LobbyHeroMotion.animationsOff(app);
            ui.post(() -> {
                if (!isAdded() || heroMotion == null || !tag.equals(heroArt.getTag(R.id.lobby_thumb_tag))) return;
                if (d != null && d.frameCount() < 2) {
                    heroMotion.playLive(d, false);                    // a single picture: sharp and whole,
                    if (moving) heroMotion.drift();                   // with the slow drift over it
                } else if (d != null) heroMotion.playLive(d, moving);
                else if (mode == com.fadcam.ui.lobby.hero.HeroPick.Mode.STILL) heroMotion.still();
                else driftHero();
            });
        });
    }

    /**
     * JoyBrush's hero (HERO-1): the small thumbnail shows at once; the sharp still JoyBrush made at the card's real size
     * when the person left the drawing ({@code <drawing>.hero.jpg} beside the thumbnail) replaces it as soon as it is
     * read, then the slow drift (the owner's 11-13 wish for drawings) moves over it. A still older than the thumbnail
     * belongs to an earlier version of the drawing and is not used. The person who chose the old lobby keeps the
     * thumbnail.
     */
    private void sharpDrawingHero(@Nullable String thumb) {
        driftHero();
        if (thumb == null || heroMotion == null) return;
        android.content.Context app = requireContext().getApplicationContext();
        THUMB_IO.execute(() -> {
            if (com.fadcam.ui.lobby.hero.HeroPrefs.mode(app) == com.fadcam.ui.lobby.hero.HeroPick.Mode.CLASSIC) return;
            java.io.File t = new java.io.File(thumb);
            java.io.File hero = t.getName().endsWith(".png") ? new java.io.File(t.getParentFile(),
                    cc.joycreator.joybrush.android.library.DrawingLibrary.heroStillName(
                            t.getName().substring(0, t.getName().length() - 4))) : null;
            if (hero == null || !hero.isFile() || hero.lastModified() + 60_000L < t.lastModified()) return;
            String key = hero.getPath() + "@" + hero.lastModified();
            Bitmap b = THUMBS.get(key);
            if (b == null) {
                try {
                    b = android.graphics.BitmapFactory.decodeFile(hero.getPath());
                } catch (OutOfMemoryError e) {
                    b = null;
                }
                if (b == null) return;
                THUMBS.put(key, b);
            }
            Bitmap shown = b;
            ui.post(() -> {
                if (!isAdded() || heroMotion == null || !thumb.equals(heroArt.getTag(R.id.lobby_thumb_tag))) return;
                heroArt.setImageBitmap(shown);
            });
        });
    }

    /**
     * Avatar Studio's hero (HERO-1): a muted clip of the character's last take, kept by the Avatar room as the person
     * left it ({@link com.fadcam.ui.lobby.hero.HeroStageRecorder#avatarClip}); without one, the drift over its picture
     * (a character with no picture keeps its still stand-in: nothing to drift over).
     */
    private void playAvatarHero(@Nullable String file, @Nullable String who, @Nullable String tag, int tries) {
        boolean noPicture = tag != null && tag.startsWith("avatar:");
        Runnable otherwise = () -> { if (noPicture) { if (heroMotion != null) heroMotion.still(); } else driftHero(); };
        if (heroMotion == null || tag == null) { otherwise.run(); return; }
        android.content.Context app = requireContext().getApplicationContext();
        THUMB_IO.execute(() -> {
            // by the character's file (the room names its clip so), else by its name
            java.io.File byFile = file != null && !file.isEmpty()
                    ? com.fadcam.ui.lobby.hero.HeroStageRecorder.avatarClip(app, file) : null;
            java.io.File clip = byFile != null && byFile.isFile() ? byFile
                    : com.fadcam.ui.lobby.hero.HeroStageRecorder.avatarClip(app, who == null ? "" : who);
            boolean has = clip.isFile() && clip.length() > 0
                    && clip.length() <= com.fadcam.ui.lobby.hero.HeroFiles.MAX_BYTES;
            com.fadcam.ui.lobby.hero.HeroPick.Shown shown = com.fadcam.ui.lobby.hero.HeroPick.choose(
                    com.fadcam.ui.lobby.hero.HeroPrefs.mode(app), has, false, LobbyHeroMotion.animationsOff(app));
            ui.post(() -> {
                if (!isAdded() || heroMotion == null || !tag.equals(heroArt.getTag(R.id.lobby_thumb_tag))) return;
                if (shown == com.fadcam.ui.lobby.hero.HeroPick.Shown.CLIP) {
                    heroMotion.playClip(clip, () -> {
                        if (isAdded() && tag.equals(heroArt.getTag(R.id.lobby_thumb_tag))) otherwise.run();
                    });
                } else if (shown == com.fadcam.ui.lobby.hero.HeroPick.Shown.STILL) {
                    heroMotion.still();
                } else {
                    otherwise.run();
                    // the room may still be writing the clip it kept as the person left: one more look shortly
                    if (!has && tries > 0) ui.postDelayed(() -> {
                        if (isAdded() && tag.equals(heroArt.getTag(R.id.lobby_thumb_tag)))
                            playAvatarHero(file, who, tag, tries - 1);
                    }, 2500);
                }
            });
        });
    }

    /** The clip would not play: the old moving sheet, else the drift. */
    private void playSheetOrDrift(@NonNull String still) {
        THUMB_IO.execute(() -> {
            String[] name = new String[1];
            Bitmap sheet = LobbyHeroMotion.readSheetBeside(still, name);
            ui.post(() -> {
                if (isAdded() && heroMotion != null && still.equals(heroArt.getTag(R.id.lobby_thumb_tag)))
                    heroMotion.play(sheet, name[0]);
            });
        });
    }

    @Nullable
    private Bitmap decodeFrame(@NonNull String uriString) {
        // A still image project has no frame to seek — decode it directly.
        String lower = uriString.toLowerCase(Locale.US);
        boolean namedStill = lower.endsWith(".png") || lower.endsWith(".jpg")
                || lower.endsWith(".jpeg") || lower.endsWith(".webp");
        if (namedStill) {
            Bitmap b = decodeStill(uriString);
            if (b != null) return b;
        }
        Bitmap f = decodeVideoFrame(uriString);
        // DR2-d (Fold, 12-09): a picture-only project whose still has no picture ending (a content:// link, a
        // .heic) got no frame from the video reader, so the hero showed no picture. Read it as a picture instead.
        if (f == null && !namedStill) f = decodeStill(uriString);
        return f;
    }

    /** A picture file or link, decoded at a quarter size (a small drawing thumbnail at full size). */
    @Nullable
    private Bitmap decodeStill(@NonNull String uriString) {
        try {
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inSampleSize = 4;
            Uri u = Uri.parse(uriString);
            String path = u.getPath();
            if (u.getScheme() == null && new File(uriString).exists()) {
                // A drawing's own thumbnail is already small: full size, or the hero blurs.
                if (new File(uriString).length() < 1_500_000L) o.inSampleSize = 1;
                return android.graphics.BitmapFactory.decodeFile(uriString, o);
            }
            if (path != null && new File(path).exists()) {
                return android.graphics.BitmapFactory.decodeFile(path, o);
            }
            try (java.io.InputStream in =
                         requireContext().getContentResolver().openInputStream(u)) {
                return android.graphics.BitmapFactory.decodeStream(in, null, o);
            }
        } catch (Exception | OutOfMemoryError ignored) {
            return null;
        }
    }

    /** A frame one second into a video file or link, or null. */
    @Nullable
    private Bitmap decodeVideoFrame(@NonNull String uriString) {
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            Uri u = Uri.parse(uriString);
            if (u.getScheme() == null) {
                mmr.setDataSource(uriString);
            } else {
                mmr.setDataSource(requireContext(), u);
            }
            // One second in, not zero: the first frame of a recording is very often black.
            Bitmap f = mmr.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            if (f == null) f = mmr.getFrameAtTime();
            return f;
        } catch (Exception | OutOfMemoryError e) {
            return null;
        } finally {
            try { mmr.release(); } catch (Exception ignored) { }
        }
    }

    /**
     * The hero's meta line: {@code 6 LAYERS · 0:47 · 2 HOURS AGO}.
     *
     * <p>The mockup specifies all three parts and the screen was shipping only the last
     * one, which made the hero a picture with a timestamp rather than a picture with a
     * project under it. Layers and duration are the two facts that tell you whether the
     * thing you are about to reopen is the sketch or the real one.
     *
     * <h3>It reads a cache, never the disk</h3>
     * Getting the first two means parsing the project's JSON, and this is called from
     * {@code paintHero} — which runs on every marquee tick, so on the main thread several
     * times a second. So the line renders immediately from whatever is already known and
     * {@link #warmHeroMeta} fills the rest in from a background thread, repainting once
     * when it lands. Until then the line is the age alone: thinner, but true.
     *
     * <p>That ordering is the point. JoyRaptor's rule for Joybot — "it never invents a
     * number" — applies just as much here: a placeholder layer count that turns out to be
     * wrong is worse than no layer count, because the wrong one gets believed.
     */
    private String projectSub(ProjectStorage.ProjectSummary p) {
        String cached = heroMeta.get(p.id);
        String age = caps(ago(p.usedAt));
        warmHeroMeta(p);
        return cached == null ? age : cached + " \u00b7 " + age;
    }

    /** project id -> "6 LAYERS \u00b7 0:47", once it has been read. */
    private final java.util.Map<String, String> heroMeta = new java.util.HashMap<>();
    private final java.util.Set<String> heroMetaInFlight = new java.util.HashSet<>();

    /**
     * Read one project's layer count and duration off the main thread.
     *
     * <p>Guarded by an in-flight set as well as by the cache, because the marquee ticks
     * faster than a JSON parse completes — without it, four seconds of looking at the
     * lobby would queue a dozen reads of the same file.
     */
    private void warmHeroMeta(ProjectStorage.ProjectSummary p) {
        if (heroMeta.containsKey(p.id) || !heroMetaInFlight.add(p.id)) return;
        final String id = p.id;
        final android.content.res.Resources res = getResources();
        THUMB_IO.execute(() -> {
            String line = null;
            try {
                com.fadcam.ui.faditor.model.FaditorProject proj =
                        projectStorage.load(id);
                if (proj != null && proj.getTimeline() != null) {
                    com.fadcam.ui.faditor.model.Timeline t = proj.getTimeline();
                    // "Layers" as the user counts them: everything stacked ON the spine.
                    // The spine's own clips are the movie, not a layer of it.
                    int layers = t.getOverlayClips().size()
                            + t.getTextOverlays().size()
                            + t.getSpriteOverlays().size()
                            + t.getAudioClips().size()
                            + t.getAdjustmentLayers().size()
                            + t.getWaveformOverlays().size();
                    long ms = t.getTotalDurationMs();
                    StringBuilder sb = new StringBuilder();
                    if (layers > 0) {
                        sb.append(res.getQuantityString(R.plurals.lobbyv2_layers, layers, layers));
                    }
                    if (ms > 0) {
                        if (sb.length() > 0) sb.append(" \u00b7 ");
                        sb.append(mmss(ms));
                    }
                    if (sb.length() > 0) line = sb.toString();
                }
            } catch (Throwable ignored) {
                // A project that will not parse still has a name, a picture and an age.
                // The hero is not the place to report that; the editor is.
            }
            final String result = line;
            ui.post(() -> {
                heroMetaInFlight.remove(id);
                if (result == null || !isAdded()) return;
                heroMeta.put(id, result);
                paintHero();
            });
        });
    }

    /** m:ss, or h:mm:ss past the hour. */
    private static String mmss(long ms) {
        long total = ms / 1000L;
        long h = total / 3600L, m = (total / 60L) % 60L, sec = total % 60L;
        return h > 0 ? String.format(Locale.US, "%d:%02d:%02d", h, m, sec)
                     : String.format(Locale.US, "%d:%02d", m, sec);
    }

    /** The camera the recorder will use: its own setting, read the way RecordingService reads it. */
    private String cameraName() {
        com.fadcam.CameraType cam;
        try {
            cam = SharedPreferencesManager.getInstance(requireContext()).getCameraSelection();
        } catch (Exception e) {
            cam = null;
        }
        if (cam == null) return getString(R.string.lobbyv2_capture_ready);
        switch (cam) {
            case FRONT:    return getString(R.string.lobbyv2_camera_front);
            case DUAL_PIP: return getString(R.string.lobbyv2_camera_dual);
            default:       return getString(R.string.lobbyv2_camera_back);
        }
    }

    /** "READY · ~3H 20M LEFT", or just "READY" when the free space cannot be known truthfully. */
    private String capturedSummary() {
        String left = approxRecordingTime(freeBytes);
        return left == null ? getString(R.string.lobbyv2_capture_sub_plain)
                : getString(R.string.lobbyv2_capture_sub, caps(getString(R.string.lobbyv2_time_left_short, left)));
    }

    /**
     * Free bytes on the volume new recordings actually go to, or -1 when that cannot be known.
     * Off the main thread (reloadAsync). Recordings go to the app's external files folder
     * ({@link com.fadcam.utils.RecordingStoragePaths#getInternalBaseDir}) unless a custom folder
     * (or the Joy Creator folder) is chosen; a chosen folder on the phone's own storage
     * ("primary:") is measured there, and one anywhere else (an SD card, a cloud provider) is not
     * guessed at.
     */
    private static long recordingVolumeFree(@NonNull android.content.Context app) {
        try {
            SharedPreferencesManager sp = SharedPreferencesManager.getInstance(app);
            File dir;
            if (SharedPreferencesManager.STORAGE_MODE_CUSTOM.equals(sp.getStorageMode())) {
                String tree = sp.getCustomStorageUri();
                if (tree == null) return -1L;
                String doc = com.fadcam.joyfolder.StorageIds.plain(android.provider.DocumentsContract.getTreeDocumentId(Uri.parse(tree)));
                if (doc == null || !doc.startsWith("primary:")) return -1L;
                dir = android.os.Environment.getExternalStorageDirectory();
            } else {
                dir = com.fadcam.utils.RecordingStoragePaths.getInternalBaseDir(app);
                // The recordings folder may not exist yet; the volume it will be made on does.
                while (dir != null && !dir.exists()) dir = dir.getParentFile();
            }
            if (dir == null) return -1L;
            return new StatFs(dir.getAbsolutePath()).getAvailableBytes();
        } catch (Exception e) {
            return -1L;
        }
    }

    private String humanBytes(long b) {
        double gb = b / (1024d * 1024d * 1024d);
        if (gb >= 1) return getString(R.string.lobbyv2_bytes_gb, gb);
        return getString(R.string.lobbyv2_bytes_mb, b / (1024d * 1024d));
    }

    /**
     * An ESTIMATE, and every string it lands in says so ("~"): free bytes over ~9 MB a second,
     * a fair FHD30 working figure, not the user's actual bitrate. Null when the space is unknown.
     */
    @Nullable
    private String approxRecordingTime(long freeBytes) {
        if (freeBytes <= 0) return null;
        long seconds = freeBytes / (9L * 1024 * 1024);
        long h = TimeUnit.SECONDS.toHours(seconds);
        long m = TimeUnit.SECONDS.toMinutes(seconds) % 60;
        if (h >= 24) return getString(R.string.lobbyv2_dur_days, (int) (h / 24), (int) (h % 24));
        if (h >= 1) return getString(R.string.lobbyv2_dur_hours, (int) h, (int) m);
        return getString(R.string.lobbyv2_dur_minutes, (int) TimeUnit.SECONDS.toMinutes(seconds));
    }

    private String ago(long ts) {
        return cc.joycreator.clock.Ago.say(ts, System.currentTimeMillis(), this::getString,
                t -> com.fadcam.ui.library.LibraryFormat.day(requireContext(), t), R.string.lobbyv2_ago_now,
                R.string.lobbyv2_ago_minutes, R.string.lobbyv2_ago_hours, R.string.lobbyv2_ago_days, R.string.lobbyv2_ago_months);
    }

    /** Capitals for a tag or a meta line, in the reader's own language rules. */
    private static String caps(String s) {
        return s == null ? "" : s.toUpperCase(Locale.getDefault());
    }

    // ── drawing helpers ─────────────────────────────────────────────────────

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private float dpf(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    private static int withAlpha(int color, int alpha) {
        return (alpha << 24) | (color & 0x00FFFFFF);
    }

    private GradientDrawable linearGradient(int a, int b) {
        GradientDrawable g = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT, new int[]{a, b});
        g.setShape(GradientDrawable.RECTANGLE);
        return g;
    }

    private GradientDrawable pillGradient(int a, int b, int radius) {
        GradientDrawable g = linearGradient(a, b);
        g.setCornerRadius(radius);
        return g;
    }

    private GradientDrawable pill(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(color);
        g.setCornerRadius(radius);
        return g;
    }

    private GradientDrawable circleGradient(int a, int b) {
        GradientDrawable g = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR, new int[]{a, b});
        g.setShape(GradientDrawable.OVAL);
        return g;
    }

    /** The diagonal in a card's bottom-right corner, in the room's gradient. */
    private static final class CornerCut extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final int a, b;

        CornerCut(int a, int b) { this.a = a; this.b = b; }

        @Override protected void onBoundsChange(@NonNull Rect bounds) {
            path.reset();
            path.moveTo(bounds.right, bounds.top);
            path.lineTo(bounds.right, bounds.bottom);
            path.lineTo(bounds.left, bounds.bottom);
            path.close();
            paint.setShader(new android.graphics.LinearGradient(
                    bounds.left, bounds.top, bounds.right, bounds.bottom,
                    a, b, android.graphics.Shader.TileMode.CLAMP));
        }

        @Override public void draw(@NonNull Canvas canvas) { canvas.drawPath(path, paint); }
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(@Nullable ColorFilter cf) { paint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
