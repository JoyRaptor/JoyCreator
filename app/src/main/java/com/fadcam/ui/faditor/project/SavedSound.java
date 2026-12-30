package com.fadcam.ui.faditor.project;

import static com.fadcam.ui.faditor.project.ProjectStorage.hasValue;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.audio.fx.AudioFxStack;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptPoolCodec;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * One sound in a project's file, written and read side by side. Nothing here goes by itself: a setting that is added to
 * {@link AudioClip} and not to both halves below is lost when the project is saved (it happened to pan; persist_lint
 * watches for it now). A setting that came later is written only when it is used, so an older project's file stays as it
 * was byte for byte, and is read as its default when it is not there.
 */
final class SavedSound {

    private SavedSound() {}

    /** @param pool where transcripts shared by several clips are kept once; null writes them into the sound itself */
    @NonNull
    static JsonObject write(@NonNull AudioClip s, @NonNull File projectDir, @Nullable TranscriptPoolCodec.Pool pool,
                            @NonNull Map<int[], String> waveOwner) {
        JsonObject o = new JsonObject();
        o.addProperty("id", s.getId());
        o.addProperty("sourceUri", ProjectStorage.toStorageUri(projectDir, s.getSourceUri().toString()));
        o.addProperty("sourceDurationMs", s.getSourceDurationMs());
        o.addProperty("inPointMs", s.getInPointMs());
        o.addProperty("outPointMs", s.getOutPointMs());
        o.addProperty("offsetMs", s.getOffsetMs());
        if (s.getLayerId() != null) o.addProperty("layerId", s.getLayerId());   // none = the first sound lane
        o.addProperty("volumeLevel", s.getVolumeLevel());
        o.addProperty("pan", s.getPan());
        o.addProperty("muted", s.isMuted());
        if (s.getSpeed() != 1f) o.addProperty("speed", s.getSpeed());
        if (s.isVoiceFxEnabled()) o.addProperty("voiceFx", true);
        if (s.getAudioFx() != null && !s.getAudioFx().isEmpty()) o.add("audioFx", s.getAudioFx().toJson());
        o.addProperty("label", s.getLabel());
        // The pieces of one recording share its drawn wave: written on the first, named by the others (W1-P014).
        String sameWave = s.getWaveform() == null ? null : waveOwner.putIfAbsent(s.getWaveform(), s.getId());
        if (sameWave != null) {
            o.addProperty("waveformOf", sameWave);   // an older build draws this piece without a wave
        } else if (s.getWaveform() != null) {
            JsonArray bars = new JsonArray();
            for (int bar : s.getWaveform()) bars.add(bar);
            o.add("waveform", bars);
        }
        if (s.hasVolumeKeyframes()) {
            JsonArray keys = new JsonArray();
            for (AudioClip.VolumeKeyframe k : s.getVolumeKeyframes()) {
                JsonObject key = new JsonObject();
                key.addProperty("t", k.timeMs);
                key.addProperty("v", k.volume);
                keys.add(key);
            }
            o.add("volumeKeyframes", keys);
            // The keys multiply the sound's own level. Without this mark they are loudness itself, as they once were.
            if (s.isEnvelopeMultiplier()) o.addProperty("envMul", true);
        }
        // A cleaned-up copy that plays instead of the original, and one that is switched off for now.
        if (s.getBakedFromUri() != null) {
            o.addProperty("bakedFromUri", s.getBakedFromUri());
            o.addProperty("bakedFromFile", s.getBakedFromFile());
        }
        ProjectStorage.writePanShape(o, s);
        if (s.getParkedBakeFile() != null) o.addProperty("parkedBakeFile", s.getParkedBakeFile());
        if (s.getBakeKind() != null) o.addProperty("bakeKind", s.getBakeKind());
        if (s.hasTranscript()) {
            JsonArray versions = new JsonArray();
            for (NamedTranscript t : s.getTranscripts()) {
                if (pool != null) versions.add(pool.intern(t));
                else versions.add(TranscriptPoolCodec.serializeVersion(t));
            }
            o.add(pool != null ? TranscriptPoolCodec.REFS_KEY : TranscriptPoolCodec.INLINE_KEY, versions);
            o.addProperty("activeTranscript", s.getActiveTranscriptIndex());
        }
        o.addProperty("captionsEnabled", s.isCaptionsEnabled());
        o.addProperty("captionStyleId", s.getCaptionStyleId());
        o.addProperty("captionCenterX", s.getCaptionCenterX());
        o.addProperty("captionCenterY", s.getCaptionCenterY());
        o.addProperty("captionSizeFraction", s.getCaptionSizeFraction());
        o.addProperty("captionAnimPreset", s.getCaptionAnimPreset());
        o.addProperty("captionAnimGranularity", s.getCaptionAnimGranularity());
        o.addProperty("captionAnimInPct", s.getCaptionAnimInPct());
        o.addProperty("captionAnimOutPct", s.getCaptionAnimOutPct());
        if (!s.getCaptionBindings().isEmpty()) {
            JsonArray shown = new JsonArray();
            for (AudioClip.CaptionBinding b : s.getCaptionBindings()) shown.add(writeCaptions(b));
            o.add("captionBindings", shown);
        }
        if (s.isLocked()) o.addProperty("objLocked", true);
        if (s.isFreeOfFilm()) o.addProperty("freeOfFilm", true);
        if (!s.getRemovedSpans().isEmpty()) {   // what was struck out of the words
            JsonArray cuts = new JsonArray();
            for (long[] span : s.getRemovedSpans()) {
                JsonArray cut = new JsonArray();
                cut.add(span[0]);
                cut.add(span[1]);
                cuts.add(cut);
            }
            o.add("removedSpans", cuts);
        }
        return o;
    }

    /**
     * @param others the sounds read before this one: two may never share an id, so a repeated (or missing) one is
     *               replaced by a fresh one
     * @throws RuntimeException when what every sound must have is not there; the caller leaves that sound out and says so
     */
    @NonNull
    static AudioClip read(@NonNull JsonObject o, @NonNull File projectDir, @NonNull List<AudioClip> others,
                          @NonNull com.fadcam.ui.faditor.transcript.OneWordList words) {
        Uri source = ProjectStorage.fromStorageUri(projectDir, o.get("sourceUri").getAsString());
        long length = o.get("sourceDurationMs").getAsLong();
        String id = hasValue(o, "id") ? o.get("id").getAsString() : null;
        for (AudioClip other : others) if (other.getId().equals(id)) { id = null; break; }
        AudioClip s = id != null ? new AudioClip(id, source, length) : new AudioClip(source, length);
        s.setInPointMs(o.get("inPointMs").getAsLong());
        s.setOutPointMs(o.get("outPointMs").getAsLong());
        if (hasValue(o, "offsetMs")) s.setOffsetMs(o.get("offsetMs").getAsLong());
        if (hasValue(o, "layerId")) s.setLayerId(o.get("layerId").getAsString());
        if (hasValue(o, "volumeLevel")) s.setVolumeLevel(o.get("volumeLevel").getAsFloat());
        if (hasValue(o, "pan")) s.setPan(o.get("pan").getAsFloat());
        if (hasValue(o, "muted")) s.setMuted(o.get("muted").getAsBoolean());
        if (hasValue(o, "speed")) s.setSpeed(o.get("speed").getAsFloat());
        if (hasValue(o, "voiceFx")) s.setVoiceFxEnabled(o.get("voiceFx").getAsBoolean());
        if (hasValue(o, "audioFx") && o.get("audioFx").isJsonObject()) {
            AudioFxStack effects = AudioFxStack.fromJson(o.getAsJsonObject("audioFx"));
            if (!effects.isEmpty()) s.setAudioFx(effects);
        }
        if (hasValue(o, "label")) s.setLabel(o.get("label").getAsString());
        if (hasValue(o, "volumeKeyframes")) {
            List<AudioClip.VolumeKeyframe> keys = new ArrayList<>();
            for (JsonElement e : o.getAsJsonArray("volumeKeyframes")) {
                JsonObject key = e.getAsJsonObject();
                keys.add(new AudioClip.VolumeKeyframe(key.get("t").getAsLong(), key.get("v").getAsFloat()));
            }
            s.setVolumeKeyframes(keys);
            if (!hasValue(o, "envMul") || !o.get("envMul").getAsBoolean()) {
                // Saved when a key was loudness itself: turned, once, into a part of the sound's own level (read above).
                s.setEnvelopeMultiplier(false);
                s.migrateLegacyAbsoluteEnvelope();
            }
        }
        if (hasValue(o, "bakedFromUri")) {
            s.setBakedFrom(o.get("bakedFromUri").getAsString(),
                    hasValue(o, "bakedFromFile") ? o.get("bakedFromFile").getAsString() : null);
        }
        if (hasValue(o, "parkedBakeFile")) s.setParkedBakeFile(o.get("parkedBakeFile").getAsString());
        ProjectStorage.readPanShape(o, s);
        if (hasValue(o, "bakeKind")) s.setBakeKind(o.get("bakeKind").getAsString());
        if (hasValue(o, "waveform")) {
            JsonArray bars = o.getAsJsonArray("waveform");
            int[] wave = new int[bars.size()];
            for (int i = 0; i < wave.length; i++) wave[i] = bars.get(i).getAsInt();
            for (AudioClip other : others) {   // saved before pieces shared it
                if (other.getWaveform() != null && java.util.Arrays.equals(other.getWaveform(), wave)) {
                    wave = other.getWaveform();
                    break;
                }
            }
            s.setWaveform(wave);
        } else if (hasValue(o, "waveformOf")) {
            String owner = o.get("waveformOf").getAsString();
            for (AudioClip other : others) {
                if (other.getId().equals(owner)) {
                    s.setWaveform(other.getWaveform());
                    break;
                }
            }
        }
        if (hasValue(o, "transcripts")) {
            // The pieces of one recording share its words, read once.
            for (JsonElement e : o.getAsJsonArray("transcripts")) {
                JsonObject saved = e.getAsJsonObject();
                s.addTranscript(words.of(saved, () -> readTranscript(saved)));
            }
            if (hasValue(o, "activeTranscript")) s.setActiveTranscriptIndex(o.get("activeTranscript").getAsInt());
        }
        if (hasValue(o, "captionsEnabled")) s.setCaptionsEnabled(o.get("captionsEnabled").getAsBoolean());
        if (hasValue(o, "captionStyleId")) s.setCaptionStyleId(o.get("captionStyleId").getAsString());
        if (hasValue(o, "captionCenterX") && hasValue(o, "captionCenterY")) {
            s.setCaptionCenter(o.get("captionCenterX").getAsFloat(), o.get("captionCenterY").getAsFloat());
        }
        if (hasValue(o, "captionAnimPreset")) s.setCaptionAnimPreset(o.get("captionAnimPreset").getAsString());
        if (hasValue(o, "captionAnimGranularity")) s.setCaptionAnimGranularity(o.get("captionAnimGranularity").getAsString());
        if (hasValue(o, "captionAnimInPct") || hasValue(o, "captionAnimOutPct")) {
            s.setCaptionAnimZones(hasValue(o, "captionAnimInPct") ? o.get("captionAnimInPct").getAsFloat() : 0f,
                    hasValue(o, "captionAnimOutPct") ? o.get("captionAnimOutPct").getAsFloat() : 0f);
        }
        if (hasValue(o, "captionSizeFraction")) s.setCaptionSizeFraction(o.get("captionSizeFraction").getAsFloat());
        if (hasValue(o, "captionBindings")) {
            List<AudioClip.CaptionBinding> shown = new ArrayList<>();
            for (JsonElement e : o.getAsJsonArray("captionBindings")) {
                if (shown.size() >= AudioClip.MAX_CAPTION_BINDINGS) break;
                shown.add(readCaptions(e.getAsJsonObject()));
            }
            s.setCaptionBindings(shown);
        } else {
            captionsOfOldFile(o, s);
        }
        if (hasValue(o, "objLocked")) s.setLocked(o.get("objLocked").getAsBoolean());
        if (hasValue(o, "freeOfFilm")) s.setFreeOfFilm(o.get("freeOfFilm").getAsBoolean());
        if (hasValue(o, "removedSpans")) {
            List<long[]> cuts = new ArrayList<>();
            for (JsonElement e : o.getAsJsonArray("removedSpans")) {
                JsonArray cut = e.getAsJsonArray();
                cuts.add(new long[]{cut.get(0).getAsLong(), cut.get(1).getAsLong()});
            }
            s.setRemovedSpans(cuts);
        }
        return s;
    }

    /** One set of captions on the picture: which words, and how they look. */
    @NonNull
    private static JsonObject writeCaptions(@NonNull AudioClip.CaptionBinding b) {
        JsonObject o = new JsonObject();
        o.addProperty("transcriptId", b.transcriptId);
        o.addProperty("styleId", b.styleId);
        o.addProperty("enabled", b.enabled);
        o.addProperty("centerX", b.centerX);
        o.addProperty("centerY", b.centerY);
        o.addProperty("sizeFraction", b.sizeFraction);
        o.addProperty("label", b.label);
        if (b.fadeInMs != 0) o.addProperty("fadeInMs", b.fadeInMs);
        if (b.fadeOutMs != 0) o.addProperty("fadeOutMs", b.fadeOutMs);
        if (b.boxWidthFraction != 0.9f) o.addProperty("boxW", b.boxWidthFraction);
        if (b.anchor != 0) o.addProperty("anchor", b.anchor);
        if (b.justify != 0) o.addProperty("justify", b.justify);
        return o;
    }

    @NonNull
    private static AudioClip.CaptionBinding readCaptions(@NonNull JsonObject o) {
        AudioClip.CaptionBinding b = new AudioClip.CaptionBinding();
        if (hasValue(o, "transcriptId")) b.transcriptId = o.get("transcriptId").getAsString();
        if (hasValue(o, "styleId")) b.styleId = o.get("styleId").getAsString();
        if (hasValue(o, "enabled")) b.enabled = o.get("enabled").getAsBoolean();
        if (hasValue(o, "centerX")) b.centerX = o.get("centerX").getAsFloat();
        if (hasValue(o, "centerY")) b.centerY = o.get("centerY").getAsFloat();
        if (hasValue(o, "sizeFraction")) b.sizeFraction = o.get("sizeFraction").getAsFloat();
        if (hasValue(o, "label")) b.label = o.get("label").getAsString();
        if (hasValue(o, "fadeInMs")) b.fadeInMs = o.get("fadeInMs").getAsLong();
        if (hasValue(o, "fadeOutMs")) b.fadeOutMs = o.get("fadeOutMs").getAsLong();
        if (hasValue(o, "boxW")) b.boxWidthFraction = o.get("boxW").getAsFloat();
        if (hasValue(o, "anchor")) b.anchor = o.get("anchor").getAsInt();
        if (hasValue(o, "justify")) b.justify = o.get("justify").getAsInt();
        return b;
    }

    /** A file from before a sound could show several sets: its one set, from the sound's own caption settings. */
    private static void captionsOfOldFile(@NonNull JsonObject o, @NonNull AudioClip s) {
        int active = s.getActiveTranscriptIndex();
        if (active < 0 || active >= s.getTranscripts().size()) return;
        List<AudioClip.CaptionBinding> one = new ArrayList<>();
        one.add(new AudioClip.CaptionBinding(s.getTranscripts().get(active).id,
                hasValue(o, "captionStyleId") ? o.get("captionStyleId").getAsString() : "pop",
                hasValue(o, "captionsEnabled") && o.get("captionsEnabled").getAsBoolean(),
                hasValue(o, "captionCenterX") ? o.get("captionCenterX").getAsFloat() : 0.5f,
                hasValue(o, "captionCenterY") ? o.get("captionCenterY").getAsFloat() : 0.82f,
                hasValue(o, "captionSizeFraction") ? o.get("captionSizeFraction").getAsFloat() : 0.06f, "Captions"));
        s.setCaptionBindings(one);
    }

    @NonNull
    private static NamedTranscript readTranscript(@NonNull JsonObject o) {
        Transcript words = ProjectStorage.parseWordsArray(o.getAsJsonArray("words"));
        readNumbered(o, "chapters", words.chapterTitles);
        readNumbered(o, "speakers", words.paragraphSpeakers);
        return new NamedTranscript(o.has("id") ? o.get("id").getAsString() : UUID.randomUUID().toString(),
                hasValue(o, "label") ? o.get("label").getAsString() : "Transcript",
                hasValue(o, "engine") ? o.get("engine").getAsString() : "vosk", words);
    }

    /** Names under numbers; an entry that is not one is left out. */
    private static void readNumbered(@NonNull JsonObject o, @NonNull String key, @NonNull Map<Integer, String> into) {
        if (!hasValue(o, key) || !o.get(key).isJsonObject()) return;
        for (Map.Entry<String, JsonElement> e : o.getAsJsonObject(key).entrySet()) {
            try {
                int number = Integer.parseInt(e.getKey());
                if (e.getValue().isJsonPrimitive()) into.put(number, e.getValue().getAsString());
            } catch (NumberFormatException notANumber) {
                // not one of ours
            }
        }
    }
}
