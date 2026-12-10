package com.fadcam.vislab.packs;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a pack element's fragment shader may be (W1-P038). The host assembles every VisLab shader the same way
 * ({@code ShaderLib.assemble}: version, precision, {@code common.glsl}, then the body), and {@code common.glsl} already
 * declares every uniform a fullscreen layer gets ({@code uP[12]}, {@code uPal[5]}, {@code uPx}, {@code uSeed},
 * {@code uAdd}, {@code uOpacity}, {@code uView}, the sound textures and the Audio block). So a pack's body:
 * <ul>
 *   <li>is at most {@link #MAX_BYTES} long;</li>
 *   <li>declares no uniforms, blocks or layouts of its own (the renderer would never set them);</li>
 *   <li>has no {@code #version} or {@code #extension} line (the host writes the version);</li>
 *   <li>reads the knob block only at {@code uP[0]} .. {@code uP[11]};</li>
 *   <li>has a {@code main} and an {@code out vec4}.</li>
 * </ul>
 * Pure Java. Returns a reason for the log, never shown to the person.
 */
public final class ShaderRules {

    /** The largest built-in fullscreen shader is about 8 KB; 32 KB leaves room and keeps compile times short. */
    public static final int MAX_BYTES = 32 * 1024;
    /** The knob block's size in vec4s (common.glsl {@code uniform vec4 uP[12]}). */
    public static final int KNOB_VECS = 12;

    private static final Pattern UNIFORM = Pattern.compile("\\b(uniform|layout|buffer)\\b");
    private static final Pattern DIRECTIVE = Pattern.compile("(?m)^\\s*#\\s*(version|extension)\\b");
    private static final Pattern KNOB_INDEX = Pattern.compile("\\buP\\s*\\[\\s*(\\d+)\\s*\\]");
    private static final Pattern MAIN = Pattern.compile("\\bvoid\\s+main\\s*\\(");
    private static final Pattern OUT = Pattern.compile("\\bout\\s+(highp\\s+|mediump\\s+|lowp\\s+)?vec4\\b");
    private static final Pattern COMMENTS = Pattern.compile("(?s)/\\*.*?\\*/|//[^\\n]*");

    private ShaderRules() {}

    /** Null when the shader may be tried, else why not (for the log). */
    @Nullable
    public static String problem(@NonNull String source) {
        if (source.trim().isEmpty()) return "the shader file is empty";
        if (source.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            return "the shader is larger than " + (MAX_BYTES / 1024) + " KB";
        }
        String code = COMMENTS.matcher(source).replaceAll(" ");
        if (DIRECTIVE.matcher(code).find()) return "the shader has its own #version or #extension line";
        Matcher u = UNIFORM.matcher(code);
        if (u.find()) return "the shader declares its own \"" + u.group(1) + "\" (only the host's uniforms are set)";
        Matcher k = KNOB_INDEX.matcher(code);
        while (k.find()) {
            try {
                if (Integer.parseInt(k.group(1)) >= KNOB_VECS) return "the shader reads uP[" + k.group(1) + "], past uP[11]";
            } catch (NumberFormatException e) {
                return "the shader reads uP[" + k.group(1) + "]";
            }
        }
        if (!MAIN.matcher(code).find()) return "the shader has no main()";
        if (!OUT.matcher(code).find()) return "the shader has no \"out vec4\" colour";
        return null;
    }
}
