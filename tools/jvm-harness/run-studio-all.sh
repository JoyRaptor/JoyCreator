#!/usr/bin/env bash
# Every Studio harness suite, one after another, with one PASS/FAIL line each and a total.
# STU-H1 (11-13): Studio had ~50 run-*.sh scripts and no single command; nothing ran them all.
#
# Usage:  bash tools/jvm-harness/run-studio-all.sh            (all Studio suites)
#         bash tools/jvm-harness/run-studio-all.sh timemap fx  (only these, by run-<name>.sh)
#
# Heavy: each suite compiles part of the app with javac. It takes the machine's build lock
# (jb-gradle.lock, see tasks/AGENT_START.md) for the whole run and refuses if someone holds it.
# Logs: tools/jvm-harness/out-studio-all/<suite>.log. Exit code = number of failed suites (0 = none failed).
# A suite that cannot run here prints "NOT RUN: <what>: <why>" and exits 77: it is counted by itself, neither passed nor
# failed. One that leaves only a part out prints the same line and exits 0: it is counted as partly run, not as passed. 77
# without that line is a failure, and so is a suite that ends well without a word, with nothing counted or with a last line that says FAIL. Each such line
# stands in not-run.txt beside this file (tools/check_no_silent_skips.py).
set -u
cd "$(dirname "$0")/../.." || exit 1
# Windows: Git 2.56 garbles the class lists given to java. Every runner below reads this file first; it says how.
if [ -n "${MSYSTEM:-}" ] && [ -z "${BASH_ENV:-}" ]; then export BASH_ENV="$PWD/tools/jvm-harness/java-lists.sh"; fi

STUDIO_SUITES="audiobuses undoreopen frameclamp wipereveal adjust dialogkit align anchor audio-fx audio-fx2 audioid avatar-draw avatar-edit avatar-format avatar-marks avatar-psd avatar-solve avatar-take avatar-voice avatar-share avatar-lipcal avatar-blink avatar-lids avatar-tone avatar-walk avatar-depth avatar-stick avatar-behaviours avatar-stack avatar-reshape avatar-whole avatar-sheet avatar-cutout avatar-signalmap avatar-ledger avatar-jobs avatar-look avatar-stagefit avatar-puppetblur avatar-stagehint avatar-motion avatar-frost avatar-joytips avatar-icons avatar-cardorder avatar-panelhead avatar-pathtabs avatar-chipicons avatar-cardleads avatar-charcard avatar-limbs avatar-partops avatar-angles avatar-shapes avatar-round avatar-stream avatar-newavatar avatar-scene-leaving avatar-still voiceover-tap solid-colour avatar-studio avatar-autolips captionrich captiontalk batchtrim batchfade bakepop beats caption
clipwarp consolidate flipped-handles cutjumps textfxpreview ripplecheck rippleanswer spinetail justadded overlapclock spritefx gaplesselig spritekfwrite pipvolume reversebake pingpong mastersound cutspan downmix duck envelope flextime flip frame-parity frame-time drawpacer worksize exportsize fx footagetrail gestureangle pipaudiolanes
key lane lanechain live-flow-gl mask matte mesh motion motionflow motioncard motionmodes motionrange objtime para pinbudget pip preview-parity puppet rebase resample
rotation scalesnap sequence sidecars specj-suite stereo speck specq specr spect splitcopy sheetcopies sheet-library sprite spritelab-audit spritescrub spritesplit textstyle
transvol timemap footagespans motionlayer titlestyle titlecase undo visfollow snap previewclock studiopath pathplan workloss diskstamp vislab-home heroclips lobbyidle looks-home recording-room dualstream capture-trigger app-names dual-files english-lint plain-errors undo-lint undosteps copy-lint deadstate-lint orphan-lint persist-lint stub-lint marks spriteglpose finegesture captionhide itemlabel addimage rowrefresh drawerkit sharedstart vis-keyknobs chatplace vislabplace pictureshift studioback livesteps paintroundtrip updates labs-audit textlabroom drawnspan shareinprogress nofilmcanvas lobbyresize audiorows leadfiller trimtap soundcenter soundscrub textfxroute transcripthome playerhandback transparams trimbracket glslascii transdirection spritelab-post markerclock filmmarks cutpieces wordcuts wordedit wordsapart sheetreload paneswipe videosheet pipfade widetools drawertoggle doubletapdrawer doubletapclock assetpins slidermagnets audiorecut cleanalign pipsound exportdeath transtotal pipkeytwice spritelab-web knobfollow visknobfollow landingseam surround stems audiofxcards tabpreview exportinplace remotelogin remotepage remotering"
STUDIO_SUITES="$STUDIO_SUITES playheadcatch" # W1-P013 (own line so the list above merges cleanly)
STUDIO_SUITES="$STUDIO_SUITES exportholes" # STU-exportholes
STUDIO_SUITES="$STUDIO_SUITES holesread" # STU-holesread
STUDIO_SUITES="$STUDIO_SUITES avatar-drawingupdate avatar-filemoves avatar-joybrushdoor avatar-lidlimit avatar-looktones avatar-looseends avatar-meshlines avatar-topps-upgrade avatar-walkeralloc" # forgotten until 12-25: Avatar (own line)
STUDIO_SUITES="$STUDIO_SUITES look-bench-judge sprite-v4bench spritelab-bench spritelab-features spritelab-edge" # forgotten until 12-25: the verdicts of the phone benches (own line)
STUDIO_SUITES="$STUDIO_SUITES transcripts avatarcore timelinecore trashformat voicepreview bakerace exportgates tooltests" # 12-29: tests that no runner or list named (own line)
# tledges, tlgrow (and vis-letteredges) compile shaders with the NDK's glslc (glslc.sh finds it). Without one they pass on their
# text checks alone, and are counted as partly run.
STUDIO_SUITES="$STUDIO_SUITES tledges tlgrow tlruns transitiontouch griddetector siblingrelink scenedrops sheethold stretch" # forgotten until 12-25: the timeline and transitions (own line)
STUDIO_SUITES="$STUDIO_SUITES bundle docdrafts drawercover fontconsolidate mappedshorts oldlookpictures ownfolders projectcover recentslots storageids lookstakein" # forgotten until 12-25: files, covers and folders (own line)
STUDIO_SUITES="$STUDIO_SUITES crashreport detailsfacts exporttimeleft gadgetmath lobbynote loudness" # forgotten until 12-25: the rest (own line)
STUDIO_SUITES="$STUDIO_SUITES capturerules libraryrules playerrules trashrules voicerules keyguard motionref" # forgotten until 12-25: tests in folders of their own (own line)
STUDIO_SUITES="$STUDIO_SUITES filepick" # the file chooser's plain rules (own line)
STUDIO_SUITES="$STUDIO_SUITES gradlewretry" # Gradle is run again after its own known faults, never after a red test (own line)
STUDIO_SUITES="$STUDIO_SUITES notrun" # a suite that cannot run here is told as that, neither passed nor failed (own line)
STUDIO_SUITES="$STUDIO_SUITES testlists" # every test script is on a list GitHub runs (own line)
STUDIO_SUITES="$STUDIO_SUITES timemove playheadclock splitpoint" # P011 move-in-time (TimeMoveControllerTest; had no runner entry since 12-03)
STUDIO_SUITES="$STUDIO_SUITES presetblob" # P017 saved looks (own line so the list above merges cleanly)
STUDIO_SUITES="$STUDIO_SUITES lookpictures samepicture" # W1-P086, DR4-b (own line so the list above merges cleanly)
STUDIO_SUITES="$STUDIO_SUITES brollplaces" # SH1-d B-roll bucket without all-files access (own line)
STUDIO_SUITES="$STUDIO_SUITES folderbackup" # BAK-1 whole-folder backup and restore (own line)
STUDIO_SUITES="$STUDIO_SUITES settingshub" # Settings: every key has its row, its words and its place; what the search finds (own line)
STUDIO_SUITES="$STUDIO_SUITES overpicture" # FREE-1: compass, meter, level and metal finder: the saved choices, each switch only itself (own line)
STUDIO_SUITES="$STUDIO_SUITES framegrid" # STU-8c frames by deep zoom (own line)
STUDIO_SUITES="$STUDIO_SUITES speedmaths-lint" # STU-8e speed maths through PreviewClock, play through the manager (own line)
STUDIO_SUITES="$STUDIO_SUITES soundspeed" # STU-8p a sound clip's own speed (own line)
STUDIO_SUITES="$STUDIO_SUITES speedmoments" # layers over a clip whose speed changes stay on its footage (own line)
STUDIO_SUITES="$STUDIO_SUITES filmsize" # STU-g1 the film's pixel size for every shape (own line)
STUDIO_SUITES="$STUDIO_SUITES fullfilmcost" # what an hour of film costs per edit (own line)
STUDIO_SUITES="$STUDIO_SUITES compsession" # Mask, Key and Blend in an open drawer (own line)
STUDIO_SUITES="$STUDIO_SUITES turned-screen" # REC-TURN a screen turned mid-recording (own line)
STUDIO_SUITES="$STUDIO_SUITES voiceover" # P073 voiceover from text (own line)
STUDIO_SUITES="$STUDIO_SUITES oldages" # how old a Library card and the lobby say a thing is (own line)
STUDIO_SUITES="$STUDIO_SUITES detectmoments" # Detect used hard (own line)
STUDIO_SUITES="$STUDIO_SUITES saverun" # saving into Downloads (own line)
STUDIO_SUITES="$STUDIO_SUITES move-hunt" # the recordings move and saving at their edges; known faults say so and pass (own line)
STUDIO_SUITES="$STUDIO_SUITES remotefeed" # Remote shows the camera only (12-23)
STUDIO_SUITES="$STUDIO_SUITES onlylooked" # a project only looked at is not saved anew, and its copy is not the newer one (own line)
STUDIO_SUITES="$STUDIO_SUITES versions" # P084 earlier versions kept in the folder (own line)
STUDIO_SUITES="$STUDIO_SUITES ideas" # P002 lecture mode card + Joybot's suggestion tree (IdeaEngineTest; own line)
STUDIO_SUITES="$STUDIO_SUITES templates" # P095 template gallery (TemplatesTest; own line so the list above merges cleanly)
STUDIO_SUITES="$STUDIO_SUITES themes" # P101 fewer themes + P094 theme packs (ThemesTest; own line so the list above merges cleanly)
STUDIO_SUITES="$STUDIO_SUITES sounddrawer" # AUD-1 sound drawer (SoundDrawerTest; own line so the list above merges cleanly)
STUDIO_SUITES="$STUDIO_SUITES blendsound" # STU-transfade both clips heard under a transition (BlendSoundTest; own line)
STUDIO_SUITES="$STUDIO_SUITES blendfollow" # STU-transfade the preview keeps the second clip's sound beside the film (BlendFollowTest; own line)
STUDIO_SUITES="$STUDIO_SUITES clippan" # AUD-1b video/PiP sound pan (ClipPanTest; own line so the list above merges cleanly)
STUDIO_SUITES="$STUDIO_SUITES gifcarried" # STU-giflift which GIF may become a sprite (GifCarriedTest; own line)
STUDIO_SUITES="$STUDIO_SUITES docobject" # DOC-1j/k/s Studio document object: model, keys, save/reopen, copy, DocWindow
STUDIO_SUITES="$STUDIO_SUITES cleansound" # AUD-1c clean-up copy of a video clip's / PiP's sound: model, save/reopen, card On/Off/x/Undo
STUDIO_SUITES="$STUDIO_SUITES pippuppet" # P010 stage 2 pins on a video PiP (PipPuppetFrameTest; own line so the list above merges cleanly)
STUDIO_SUITES="$STUDIO_SUITES pippintab" # P010 stage 2: a fresh video PiP's drawer gets the Puppet tab (PipPinTabTest; own line)
STUDIO_SUITES="$STUDIO_SUITES oneicon oldsettings aboutleftovers actions aiapps automarks avatar-bodyangles avatar-bodyviews avatar-dotlabels avatar-mask avatar-scene avatar-stageaids avatar-stagetools avatar-stancekinds avatar-stances avatar-turnpads avatarfont-copy barpadding beforeafter boardattach captionstylecopy capture-column cellnaming chapters classictabs clipboard-picture clipgif gifnote gifroom colornames colorrecents drawerplace dsp envelopeclear escape exportfailreport exportprofile exportrange exportretry face floorfan gaplessseek gif handoff itemname keypick launchdoors layerswatch libindex libraryclassifier libraryfontsample librarytags livejobs lookfallback lookquad loudmoments lutmath midi mod no-dead-ends onset overlaydoors overlayopen pack-element palette particle-sprite preview-zoom projectassets promote promptbudget puppetdrawerpeek reactive recording-geometry remote-lock revisionguard sheetrig sizeclass source-rail spech sprite-keys sprite-pick steprouter storagegauge stranded tlink tlmatcap tlshape tlweld topbar trashundo videochip vis-letteredges vis-wordpace vislab vislab-edit voicechain wordsync xfade" # P107: Studio suites that existed but were never in the list (export, timeline, undo, layers...); one that fails on the cloud is dropped here and named in tasks/POINTS.md
STUDIO_SUITES="$STUDIO_SUITES avatar-partreturn" # AVA-k: a part sent to JoyBrush and back (PartReturnSwapTest; own line so the list above merges cleanly)
STUDIO_SUITES="$STUDIO_SUITES avatar-face avatar-doors bakedparse exportsafe" # AVA-t 12-10: back on the list (face grey fixed b0694aac9, doors pass, bakedparse reads committed fixtures, exportsafe fetches its jars)
STUDIO_SUITES="$STUDIO_SUITES chatkeep classic-mouth" # P070 ChatKeepTest; classic mouths in the new Avatar room (own line)
STUDIO_SUITES="$STUDIO_SUITES steadyserver livepieces fleet angles" # REM-fleet, FLD-e: the crowd at Remote's door, phones as cameras, cutting between angles (own line)
STUDIO_SUITES="$STUDIO_SUITES bonetap" # ANI-a: a tap on a bone's shaft is claimed on the DOWN (PuppetBoneTapTest; own line)
STUDIO_SUITES="$STUDIO_SUITES avatar-joybot-reach" # BOT4-f: character, pose and head-turn words for Joybot's Avatar tools (JoybotReachTest; own line)
STUDIO_SUITES="$STUDIO_SUITES clipinsert" # owner 12-13: insert ripples layers, undo restores them exactly (ClipInsertUndoTest; own line)
STUDIO_SUITES="$STUDIO_SUITES avatar-keyslooks" # AVA-j: pose keys on a take and saved looks (PoseKeysLooksTest; own line)
STUDIO_SUITES="$STUDIO_SUITES avatar-firstrun" # AVA-i: the first-run door and Joybot's walk-through (FirstRunWalkTest; own line)
STUDIO_SUITES="$STUDIO_SUITES avatar-livegrab" # AVA-g2/g4/g5 12-29: fingers take the head and the paws (own line)
STUDIO_SUITES="$STUDIO_SUITES markdoc" # DOC-1a: Markdown engine parse, layout, scroll (own line)
STUDIO_SUITES="$STUDIO_SUITES trashstore" # REB-TRASH: the rewritten Trash store against a Trash the old app wrote (own line)
STUDIO_SUITES="$STUDIO_SUITES capturestatus" # BOT4-a: "is it recording" answered locally, no model (CaptureStatusTest; own line)
STUDIO_SUITES="$STUDIO_SUITES durationcorrection" # STU-5a: the player's duration correction changes the loaded clip, not the one under the playhead (own line)
STUDIO_SUITES="$STUDIO_SUITES blendhandover" # STU-5p: after a blend the incoming clip starts where its head ended, even after the outgoing clip ENDED (own line)
STUDIO_SUITES="$STUDIO_SUITES doorfreshtask" # Debug door: a Studio door opens a fresh task, never a stale one with a leftover system chooser (own line)
STUDIO_SUITES="$STUDIO_SUITES itemops" # STU-8f: one cut-and-trim rule for lane objects; the old PiP cut, front trim and sound trim are its controls (own line)
STUDIO_SUITES="$STUDIO_SUITES itemopsbind" # STU-8f: the same rule on the real Clip and AudioClip: both pieces kept, curves follow, undo exact (own line)
STUDIO_SUITES="$STUDIO_SUITES clipgrade" # STU-filterreopen: the Filter sheet writes where the picture reads (own line)
STUDIO_SUITES="$STUDIO_SUITES filterupdate" # STU-filterreopen: a saved clip with a look keeps its film through the update (own line)
STUDIO_SUITES="$STUDIO_SUITES thumbpick" # STU-8r reorder pictures (own line)
STUDIO_SUITES="$STUDIO_SUITES slicetarget" # STU-8q the cut line marks the object that will be cut (own line)
STUDIO_SUITES="$STUDIO_SUITES lookstandin" # STU-8l TextLab stand-in picture (own line)
STUDIO_SUITES="$STUDIO_SUITES snapshotfail" # STU-8j: "could not read your project" names its case, is retryable, keeps the file (own line)
STUDIO_SUITES="$STUDIO_SUITES soundcut" # W1-P014a-c: gap cuts keep lanes in step, duck under every piece, meant repeats kept (own line)
STUDIO_SUITES="$STUDIO_SUITES avatar-hoverlabels" # HOV-b: the Avatar stage handles tell a hovering pen what they do (StageHoverLabelsTest; own line)
STUDIO_SUITES="$STUDIO_SUITES finishsteps" # STU-8k: each step after the encoder has its own line; done is told before the prune (own line)
STUDIO_SUITES="$STUDIO_SUITES deepfilternet" # VOX-1 voice clean-up: DeepFilterNet3 port, hum finder, chains (own line)
STUDIO_SUITES="$STUDIO_SUITES ontimeaudio" # AUD-late: an export's sound starts at 0 and each piece ends where its place ends (own line)
STUDIO_SUITES="$STUDIO_SUITES soundcuts" # AUD-late: a sound in 25 and in 200 pieces comes out sample for sample; needs our media3 patch (own line)
STUDIO_SUITES="$STUDIO_SUITES fragmenttimes" # AUD-rec: pictures and sounds of our own recordings stand in the file where they were seen and heard; needs our media3 patch (own line)
STUDIO_SUITES="$STUDIO_SUITES oldtaketimes" # AUD-old: screen recordings from before 12-24 are told by their numbers and put right (own line)
STUDIO_SUITES="$STUDIO_SUITES oldfilm" # AUD-old: the repair of an old recording, stopped, out of room, on a film in many pieces (own line)
STUDIO_SUITES="$STUDIO_SUITES voicesides" # voice clean-up: a voice on one side, sides that cancel out, nothing over full scale into the de-esser (own line)
STUDIO_SUITES="$STUDIO_SUITES taketimes" # AUD-rec: a take's clock and its pauses, when a sound was heard, one 0 for pictures and sound (own line)
STUDIO_SUITES="$STUDIO_SUITES joinlist" # AUD-late: the parts of a long film are joined in their places (own line)
STUDIO_SUITES="$STUDIO_SUITES livelanes" # AUD-live: the preview lanes, one mixed sound, stay with the film on a made-up phone (own line)
STUDIO_SUITES="$STUDIO_SUITES stretch longtalk" # W1-P014: cutting a recording and putting pieces back; a 20 minute talk in 300 pieces saves within 512 MB (own line)
STUDIO_SUITES="$STUDIO_SUITES soundlayer" # GEN-1: adjustment layers for sound; key marks (own line)
STUDIO_SUITES="$STUDIO_SUITES oldreports" # usage reports an older version left on the phone are cleared once (own line)
STUDIO_SUITES="$STUDIO_SUITES tonecard" # GEN-1: the Tone card: pitch, keys to the sample, cover, card order (own line)
STUDIO_SUITES="$STUDIO_SUITES stretchcard" # W1-P014 E1: Quiet, Bleep and Clean on only a stretch (own line)
STUDIO_SUITES="$STUDIO_SUITES voiceturns" # W1-P014 F3: two voices, the quiet one brought up, names that stay on their words (own line)
STUDIO_SUITES="$STUDIO_SUITES cardkeys" # STU-cardkeys: a sound card with many keys: light to read, every sample as it was (own line)
STUDIO_SUITES="$STUDIO_SUITES eqcard eqscale" # EQ-1: curve drawn = curve heard, no clicks, Linear phase in step; the graph's places and colours (own line)
STUDIO_SUITES="$STUDIO_SUITES previewtape" # VOX-3c/d: a clean-up preview's tapes share one scale; run-time maths (own line)
STUDIO_SUITES="$STUDIO_SUITES stepcosts" # VOX-3d: how long a clean-up takes and what is left, by this phone's own step times (own line)
STUDIO_SUITES="$STUDIO_SUITES voicetake" # a voice take on its way into a project: file, note, place in step with the film (own line)
STUDIO_SUITES="$STUDIO_SUITES roomecho" # VOX-2 Remove room echo: LocalVQE mask on the 48 kHz voice (own line)
STUDIO_SUITES="$STUDIO_SUITES pushslide" # STU-1m: Push and Wipe slide in place beside the older squeeze; old projects keep it (own line)
STUDIO_SUITES="$STUDIO_SUITES captionfade" # STU-5g: an outgoing clip's captions fade across an overlapping blend, or end at the cut (own line)
STUDIO_SUITES="$STUDIO_SUITES exportnotes" # STU-8i: an export that leaves something out or draws it simply says so; the notes cross the process as one String (own line)
STUDIO_SUITES="$STUDIO_SUITES lanerules" # STU-8g: a lane button may not put an object on an occupied stretch of a lane (own line)
STUDIO_SUITES="$STUDIO_SUITES editbracket bracket-lint" # STU-8h: one edit bracket; replacing a file and re-rendering a slide move the layers; the check sees layers off their footage (own line)
STUDIO_SUITES="$STUDIO_SUITES lanepick" # STU-8t: a new object goes into the lane he touched last when it fits, else the nearest free lane above, else a new one on top (own line)
STUDIO_SUITES="$STUDIO_SUITES moveplan" # STU-8v: the merged Move tab's rules (hop, insert, flags, Full length, line up, nearest); the old lane step and trim-only flags are its controls (own line)
STUDIO_SUITES="$STUDIO_SUITES movesubject" # W1-P011: the Move tab moves a visualiser and an adjustment layer: range, length, keys, undo (own line)
STUDIO_SUITES="$STUDIO_SUITES extractsound" # STU-1s: Extract audio keeps the clip's place, trim, speed and cut-out silences (own line)
STUDIO_SUITES="$STUDIO_SUITES editpulse" # STU-8a: every edit asks for one redraw of the picture; many edits in a frame give one, a redraw that edits does not loop (own line)
STUDIO_SUITES="$STUDIO_SUITES pausedseek" # STU-8c: a paused picture-in-picture follows a one-frame move of the playhead; the old 40 ms band is the control (own line)
STUDIO_SUITES="$STUDIO_SUITES drawerowner" # STU-8b: an open drawer belongs to what is selected, or it goes; the old rule (it stayed) is the control (own line)
STUDIO_SUITES="$STUDIO_SUITES librarymoves" # LIB-v5: rename and move recordings and exports; the folder's index follows (own line)
STUDIO_SUITES="$STUDIO_SUITES rainvoice" # PERF-a / AUD-RAIN: the live Voice chain does not make speech in rain worse (own line)
STUDIO_SUITES="$STUDIO_SUITES quickedit" # PTK-1: the player toolkit (names, recipes, crops, shrink, cuts, the tidy offer) (own line)
STUDIO_SUITES="$STUDIO_SUITES recipeedit" # PTK-r: quick edits as a recipe; one cached render per source under a budget; exports refused when space is low (own line)
STUDIO_SUITES="$STUDIO_SUITES libraryshelf" # LIB-x2: a new export shows in the Library at once and never vanishes and comes back; the old two-pass paint is the control (own line)
STUDIO_SUITES="$STUDIO_SUITES playintent" # STU-8 B-1: a pause tap while play is still starting pauses; no restart after the user's pause
STUDIO_SUITES="$STUDIO_SUITES typednumber" # ACC-1: a number box takes "0,5" as it takes "0.5" (own line)
STUDIO_SUITES="$STUDIO_SUITES tapelabel" # STU-8s: a tape shows the object's own name, cut with an ellipsis to fit (own line)
STUDIO_SUITES="$STUDIO_SUITES tapeclip" # STU-tapeclip: where a sound is over the ceiling, and how high its bands stand when the tape follows the volume (own line)
STUDIO_SUITES="$STUDIO_SUITES tapelook" # STU-tapeproj: a tape's settings as text, kept in a project and pasted into another (own line)
STUDIO_SUITES="$STUDIO_SUITES tapegrowth" # STU-tapefirst: a long sound's tape while it is read, the stretch in sight first (own line)
STUDIO_SUITES="$STUDIO_SUITES heardtape" # STU-tapeheard: the tape of a sound as it is heard, over the recording's own (own line)
STUDIO_SUITES="$STUDIO_SUITES halftape" # STU-tapebehind: what is read of a long sound's tape so far is kept through a close and a kill (own line)
STUDIO_SUITES="$STUDIO_SUITES pausedframe" # STU-8c: a paused film rests on the frame on screen; picture, exact seek and one-frame export are one frame (own line)
STUDIO_SUITES="$STUDIO_SUITES cutskip" # STU-cutskip: a player late over a cut keeps the playhead, the clip and its look; the screen's own tick runs (own line)
STUDIO_SUITES="$STUDIO_SUITES scrubseek" # STU-8c: a slow or resting finger gets the exact frame while it scrubs, one exact seek at a time; the last position is always exact (own line)
STUDIO_SUITES="$STUDIO_SUITES blendrest" # STU-8d: a film stopped inside a blend rests on the blend moment on screen; play goes on from there (own line)
STUDIO_SUITES="$STUDIO_SUITES pictureblend" # STU-5q: a picture plays through the blend that ends it; the next picture goes on from the head the blend showed (own line)
STUDIO_SUITES="$STUDIO_SUITES tickplan" # STU-8m: a VisLab look's memory steps on the 60 Hz grid and pre-rolls after a jump; the old per-frame rule is the control (own line)
STUDIO_SUITES="$STUDIO_SUITES soundpast" # STU-1tp: after a jump a VisLab look hears the song's own earlier moments (own line)
STUDIO_SUITES="$STUDIO_SUITES land" # NORTH-1: the land a song makes is one land live, in Studio and in the web pilot (own line)
STUDIO_SUITES="$STUDIO_SUITES enginehandover" # STU-8d: the gapless engine takes over and the old player stops (own line)
STUDIO_SUITES="$STUDIO_SUITES videokeep" # LIB-m1/m2: a video's sound and frame names (exact moment, sortable) and FFmpeg commands (M4A copies AAC as is, MP3 via libmp3lame)
STUDIO_SUITES="$STUDIO_SUITES renamelinks" # LIB-m3: a Library rename carries Studio projects, folder copies, TextLab/VisLab looks; remembered moves never loop on Undo
STUDIO_SUITES="$STUDIO_SUITES fmp4open" # owner 12-19: a long raw recording opens with no main-thread scan, kept index, one whole background copy (own line)
STUDIO_SUITES="$STUDIO_SUITES extractsound" # 12-22: Extract audio lands where its clip plays, with its trim, speed, level, fades and pan (own line)
STUDIO_SUITES="$STUDIO_SUITES endgrab" # STF-b: a flick that begins on an end looks along the film, a trim starts at once (own line)
STUDIO_SUITES="$STUDIO_SUITES linknames" # NAME-2: names on pins, links by name, a pin taken away (own line)
STUDIO_SUITES="$STUDIO_SUITES pickmove" # UX-GRP: the picked set and the push tab move film clips, layers and sounds together; one Undo; no desync (own line)
STUDIO_SUITES="$STUDIO_SUITES wikicard" # P122: a card from a Wikipedia article: its words, picture, licence and credit, from recorded answers (own line)
STUDIO_SUITES="$STUDIO_SUITES vizmask" # STU-maskwhere: a visualizer's mask saved, keyed, riding along; an older app opens it read-only (own line)
STUDIO_SUITES="$STUDIO_SUITES slideloss" # 12-25: a card whose web page Android took away: one quiet try, then the person chooses (own line)
STUDIO_SUITES="$STUDIO_SUITES heldcopy" # 12-22: nothing on the screen waits for a copy into the folder; the folder's own tests (own line)
STUDIO_SUITES="$STUDIO_SUITES clipkeys layersplit keyride keymoments" # keyframes stay on their footage through split, trim, speed and heal, and ride with what moves (own line)
STUDIO_SUITES="$STUDIO_SUITES picturelook" # FREE-1: our picture viewer: whole, 1 to 5 times about the fingers, never past an edge, pull down to put away, its words (own line)
STUDIO_SUITES="$STUDIO_SUITES torchbeat" # FREE-1: our torch: its patterns, the time it goes out, a lamp that refuses (own line)
STUDIO_SUITES="$STUDIO_SUITES scanread" # FREE-1: our scanner: every kind of code, turned every way, links, what is kept (own line)
STUDIO_SUITES="$STUDIO_SUITES filmrule" # FREE-1: whether a recorder has the camera, asked by the scanner and the torch (own line)
STUDIO_SUITES="$STUDIO_SUITES safefetch" # P120: the one web fetcher: never home, limits, redirects, one try (SafeFetchTest; own line)
STUDIO_SUITES="$STUDIO_SUITES onlinelibrary" # P121: My online library, from the address to the card, and what it asks of a website (own line)
STUDIO_SUITES="$STUDIO_SUITES slidepictures" # a card with pictures inside it is checked quickly, and as strictly as before (own line)
STUDIO_SUITES="$STUDIO_SUITES htmlfile" # an HTML file from the phone as a card: its letters, its size, and what isn't one (own line)
STUDIO_SUITES="$STUDIO_SUITES constants debuglog bits" # FR1-bits: no saved name in Constants changes its value; the debug log holds nothing private; photo stamp words (own line)
STUDIO_SUITES="$STUDIO_SUITES plaintrouble" # 12-25: plain words when the speech model cannot come; an export's process is not the app (own line)
STUDIO_SUITES="$STUDIO_SUITES aboutlibraries" # every library About names from the ffmpeg kit is in it and has its licence text (own line)
STUDIO_SUITES="$STUDIO_SUITES watch watcholdnew" # FR1-d3: our own watching for movement, and the old one beside it on the same pictures (own line)
STUDIO_SUITES="$STUDIO_SUITES record-film" # FR1-engine: a take whose file fails it is told at once and goes on in another (own line)
STUDIO_SUITES="$STUDIO_SUITES recorder-choice" # FR1-engine: every take test says which recorder it films with (own line)
STUDIO_SUITES="$STUDIO_SUITES watch-hook" # FR1-engine: the camera recorder's old body is joined to our own watching (own line)
STUDIO_SUITES="$STUDIO_SUITES fleet-edges" # adding a phone at the edges: late, twice, another phone, the last moment, somebody in between (own line)
STUDIO_SUITES="$STUDIO_SUITES finescrub latefilm" # PLAY-g2, g3: every frame in reach of a finger; a film whose clock starts late (own line)
STUDIO_SUITES="$STUDIO_SUITES filepick" # FILES-1: the film chooser's plain rules (own line)
STUDIO_SUITES="$STUDIO_SUITES flow-ready" # motion blur on slow storage: a result is used at once and stored behind, whole, within a memory limit (own line)
STUDIO_SUITES="$STUDIO_SUITES cutandheal" # reorder, heal, a cut near a transition or in a looped clip, a silence cut: transitions, struck words, titles, Undo (own line)
STUDIO_SUITES="$STUDIO_SUITES aikey" # the AI key is never kept unlocked: saved, left over by an earlier build, stopped half way (own line)
STUDIO_SUITES="$STUDIO_SUITES flow-ready" # motion blur on slow storage: a result waits for its file; the known fault says so and passes (own line)
STUDIO_SUITES="$STUDIO_SUITES avatar-mouthsheet avatar-pintalk" # a sheet of mouths cut and sorted by sound; words that pin a part (own line)
STUDIO_SUITES="$STUDIO_SUITES foldergone" # FOLDER-delete: deleted from the synced folder is in the Trash; what only looks like a deletion is not (own line)
STUDIO_SUITES="$STUDIO_SUITES screenback" # a phone test that was ended leaves no small screen to the next; a real phone is only read (own line)
STUDIO_SUITES="$STUDIO_SUITES sharpness" # HOV-visualstill: a live look whose frames run long gets less sharp, however few they are (own line)
SUITES="${*:-$STUDIO_SUITES}"
LOCK="${TEMP:-$HOME/AppData/Local/Temp}/jb-gradle.lock"
[ -d "$HOME/AppData/Local/Temp" ] && LOCK="$HOME/AppData/Local/Temp/jb-gradle.lock"
if ! ( set -o noclobber; echo "run-studio-all.sh $(date -Iseconds)" > "$LOCK" ) 2>/dev/null; then
  echo "Build lock held by: $(head -1 "$LOCK" 2>/dev/null). Try again when it is free."; exit 99
fi
trap 'rm -f "$LOCK"' EXIT

LOGS=tools/jvm-harness/out-studio-all
mkdir -p "$LOGS"
pass=0; fail=0; failed=""; notrun=0; skipped=""; partly=0; parts=""
for s in $SUITES; do
  script="tools/jvm-harness/run-$s.sh"
  if [ ! -f "$script" ]; then echo "MISSING  $s"; fail=$((fail+1)); failed="$failed $s"; continue; fi
  start=$(date +%s)
  bash "$script" > "$LOGS/$s.log" 2>&1; rc=$?
  took=$(( $(date +%s) - start ))
  if [ "$rc" = 0 ] && ! grep -q '[^[:space:]]' "$LOGS/$s.log"; then
    printf 'FAIL     %-16s %3ss  it ended well without a word: nothing shows that it tested anything\n' "$s" "$took"
    fail=$((fail+1)); failed="$failed $s"
  elif [ "$rc" = 0 ] && tail -1 "$LOGS/$s.log" | grep -qE '(^|[^0-9.])0 (pass(ed)?|checks|tests|assertions)\b'; then
    printf 'FAIL     %-16s %3ss  it ended well and tested nothing: %s\n' "$s" "$took" "$(tail -1 "$LOGS/$s.log" | cut -c1-120)"
    fail=$((fail+1)); failed="$failed $s"
  elif [ "$rc" = 0 ] && tail -1 "$LOGS/$s.log" | grep -qE '^(FAIL|RED)([^A-Za-z]|$)|RESULT: RED|(^|[^0-9.])[1-9][0-9]* (failed|failures?)([^A-Za-z]|$)'; then
    printf 'FAIL     %-16s %3ss  its last line says it failed, and it answered well: %s\n' "$s" "$took" "$(tail -1 "$LOGS/$s.log" | cut -c1-120)"
    fail=$((fail+1)); failed="$failed $s"
  elif [ "$rc" = 0 ] && grep -qE '^NOT RUN: .+: .+' "$LOGS/$s.log"; then
    grep -E '^NOT RUN: .+: .+' "$LOGS/$s.log" | while IFS= read -r why; do
      printf 'PARTLY   %-16s %3ss  not run: %s\n' "$s" "$took" "${why#NOT RUN: }"; done
    partly=$((partly+1)); parts="$parts $s"
  elif [ "$rc" = 0 ]; then
    printf 'PASS     %-16s %3ss\n' "$s" "$took"; pass=$((pass+1))
  elif [ "$rc" = 77 ] && why=$(grep -m1 -E '^NOT RUN: .+: .+' "$LOGS/$s.log"); then
    printf 'NOT RUN  %-16s %3ss  %s\n' "$s" "$took" "${why#NOT RUN: }"
    notrun=$((notrun+1)); skipped="$skipped $s"
  else
    printf 'FAIL     %-16s %3ss  (see %s)\n' "$s" "$took" "$LOGS/$s.log"
    fail=$((fail+1)); failed="$failed $s"
  fi
done
echo "Studio harness: $pass passed, $fail failed${failed:+ ->$failed}${skipped:+, $notrun not run ->$skipped}${parts:+, $partly partly run ->$parts}"
exit "$fail"
