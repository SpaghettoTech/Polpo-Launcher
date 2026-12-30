package io.github.spaghettotech.polpo;

import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.Matrix;
import android.util.Log;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * GPU background blur (1.18.7), OpenGL ES 2.0, used on a dedicated render
 * thread (never the UI thread) by {@link GlVideoBlurRenderer} (video
 * wallpaper) and {@link GpuBlurSceneView} (animated scenes).
 *
 * <p>Per frame, all on the GPU, no CPU readback:
 * <ol>
 * <li>the source (the decoder's external OES texture, or a small 2D texture)
 * is drawn into a half-size buffer, then halved again as many times as the
 * blur strength allows (each halving is an exact 2x2 average with a single
 * bilinear fetch: a box-filter pyramid, so nothing shimmers);</li>
 * <li>a separable Gaussian (horizontal + vertical pass, linear-sampled taps)
 * runs on the smallest level, with the sigma left after the pyramid;</li>
 * <li>the result is stretched (bilinear) over the output surface.</li>
 * </ol>
 * The strength follows the platform blur used before: sigma = 0.57735 * radius
 * + 0.5 screen pixels, so the look of every slider position is unchanged.
 */
final class GlBlurPipeline {

    private static final String TAG = "PolpoGlBlur";
    static final int SRC_OES = 0;
    static final int SRC_2D = 1;
    private static final int MAX_PAIRS = 8;
    private static final int MAX_LEVELS = 6;

    private static final String VS = ""
            + "attribute vec4 aPos;\n"
            + "uniform mat4 uTexM;\n"
            + "varying vec2 vTex;\n"
            + "void main() {\n"
            + "  gl_Position = aPos;\n"
            + "  vTex = (uTexM * vec4(aPos.xy * 0.5 + 0.5, 0.0, 1.0)).xy;\n"
            + "}\n";

    private static final String PRECISION = ""
            + "#ifdef GL_FRAGMENT_PRECISION_HIGH\n"
            + "precision highp float;\n"
            + "#else\n"
            + "precision mediump float;\n"
            + "#endif\n";

    private static final String FS_OES = ""
            + "#extension GL_OES_EGL_image_external : require\n"
            + PRECISION
            + "uniform samplerExternalOES uTex;\n"
            + "varying vec2 vTex;\n"
            + "void main() { gl_FragColor = vec4(texture2D(uTex, vTex).rgb, 1.0); }\n";

    private static final String FS_2D = PRECISION
            + "uniform sampler2D uTex;\n"
            + "varying vec2 vTex;\n"
            + "void main() { gl_FragColor = vec4(texture2D(uTex, vTex).rgb, 1.0); }\n";

    private static final String FS_BLUR = PRECISION
            + "uniform sampler2D uTex;\n"
            + "uniform vec2 uStep;\n"
            + "uniform float uW0;\n"
            + "uniform float uW[" + MAX_PAIRS + "];\n"
            + "uniform float uO[" + MAX_PAIRS + "];\n"
            + "uniform float uCount;\n"
            + "varying vec2 vTex;\n"
            + "void main() {\n"
            + "  vec3 c = texture2D(uTex, vTex).rgb * uW0;\n"
            + "  for (int i = 0; i < " + MAX_PAIRS + "; i++) {\n"
            + "    if (float(i) >= uCount) break;\n"
            + "    vec2 d = uStep * uO[i];\n"
            + "    c += (texture2D(uTex, vTex + d).rgb + texture2D(uTex, vTex - d).rgb) * uW[i];\n"
            + "  }\n"
            + "  gl_FragColor = vec4(c, 1.0);\n"
            + "}\n";

    private int progOes, prog2d, progBlur;
    private FloatBuffer quad;
    private final float[] identity = new float[16];
    private final float[] flipY = new float[16];

    // Pyramid level k (1..n) is (baseW >> k) x (baseH >> k); level 0 only
    // exists when no halving is needed (very weak blur).
    private final int[] lvTex = new int[MAX_LEVELS];
    private final int[] lvFbo = new int[MAX_LEVELS];
    private final int[] lvW = new int[MAX_LEVELS];
    private final int[] lvH = new int[MAX_LEVELS];
    // Readback target (Glass backdrop / poster copies).
    private final int[] rbTex = new int[1];
    private final int[] rbFbo = new int[1];
    private int rbW, rbH;
    private final int[] tmpTex = new int[2];
    private final int[] tmpFbo = new int[2];
    private int tmpW, tmpH;

    private float configuredSigma = -1f;
    private int configuredBaseW, configuredBaseH;
    private int levels; // n
    private int count;
    private float w0;
    private final float[] weights = new float[MAX_PAIRS];
    private final float[] offsets = new float[MAX_PAIRS];
    private boolean blurOn;
    private boolean ready;

    boolean init() {
        Matrix.setIdentityM(identity, 0);
        Matrix.setIdentityM(flipY, 0);
        flipY[5] = -1f;
        flipY[13] = 1f;
        float[] v = { -1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f };
        quad = ByteBuffer.allocateDirect(v.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        quad.put(v).position(0);
        progOes = program(VS, FS_OES);
        prog2d = program(VS, FS_2D);
        progBlur = program(VS, FS_BLUR);
        ready = progOes != 0 && prog2d != 0 && progBlur != 0;
        return ready;
    }

    float[] flipYMatrix() {
        return flipY;
    }

    /**
     * Sets up the levels for a source whose full size is {@code baseW x
     * baseH} and a blur of {@code sigma} pixels of that size.
     */
    void configure(int baseW, int baseH, float sigma) {
        if (baseW <= 0 || baseH <= 0)
            return;
        if (baseW == configuredBaseW && baseH == configuredBaseH && Math.abs(sigma - configuredSigma) < 0.01f)
            return;
        configuredBaseW = baseW;
        configuredBaseH = baseH;
        configuredSigma = sigma;
        blurOn = sigma >= 0.4f;
        int n = 0;
        if (blurOn) {
            n = (int) Math.floor(Math.log(Math.max(1f, sigma / 2f)) / Math.log(2));
            n = Math.max(0, Math.min(MAX_LEVELS - 2, n));
            while (n > 0 && ((baseW >> n) < 8 || (baseH >> n) < 8))
                n--;
        }
        levels = n;
        float d = 1 << n;
        float rest = sigma * sigma - (d * d - 1f) / 12f;
        float s = (float) Math.sqrt(Math.max(0.16f, rest)) / d;
        computeWeights(s);
        for (int k = 0; k < MAX_LEVELS; k++) {
            int w = Math.max(1, baseW >> k);
            int h = Math.max(1, baseH >> k);
            if (lvW[k] != w || lvH[k] != h)
                freeTarget(lvTex, lvFbo, k);
            lvW[k] = w;
            lvH[k] = h;
        }
        int sw = lvW[n], sh = lvH[n];
        if (tmpW != sw || tmpH != sh) {
            freeTarget(tmpTex, tmpFbo, 0);
            freeTarget(tmpTex, tmpFbo, 1);
            tmpW = sw;
            tmpH = sh;
        }
    }

    private void computeWeights(float sigma) {
        int k = Math.max(1, Math.min(MAX_PAIRS * 2, (int) Math.ceil(sigma * 3f)));
        float[] g = new float[k + 2];
        float sum = 0f;
        for (int i = 0; i <= k; i++) {
            g[i] = (float) Math.exp(-(i * i) / (2f * sigma * sigma));
            sum += i == 0 ? g[i] : 2f * g[i];
        }
        for (int i = 0; i <= k; i++)
            g[i] /= sum;
        w0 = g[0];
        int c = 0;
        for (int i = 1; i <= k && c < MAX_PAIRS; i += 2) {
            float a = g[i];
            float b = i + 1 <= k ? g[i + 1] : 0f;
            float wsum = a + b;
            weights[c] = wsum;
            offsets[c] = wsum > 0f ? (i * a + (i + 1) * b) / wsum : i;
            c++;
        }
        count = c;
    }

    /**
     * Renders one frame into the currently bound default framebuffer
     * ({@code outW x outH}). {@code srcTex} is an OES or a 2D texture,
     * sampled through {@code texM}.
     */
    void render(int srcType, int srcTex, float[] texM, int outW, int outH) {
        if (!ready || outW <= 0 || outH <= 0)
            return;
        GLES20.glDisable(GLES20.GL_BLEND);
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        if (!blurOn) {
            bindTarget(0, outW, outH);
            drawSource(srcType, srcTex, texM);
            return;
        }
        int n = levels;
        int first = n == 0 ? 0 : 1;
        ensureTarget(lvTex, lvFbo, first, lvW[first], lvH[first]);
        bindTarget(lvFbo[first], lvW[first], lvH[first]);
        drawSource(srcType, srcTex, texM);
        for (int k = first + 1; k <= n; k++) {
            ensureTarget(lvTex, lvFbo, k, lvW[k], lvH[k]);
            bindTarget(lvFbo[k], lvW[k], lvH[k]);
            draw2d(lvTex[k - 1], identity);
        }
        ensureTarget(tmpTex, tmpFbo, 0, tmpW, tmpH);
        ensureTarget(tmpTex, tmpFbo, 1, tmpW, tmpH);
        // Horizontal: level n -> tmp0, vertical: tmp0 -> tmp1.
        bindTarget(tmpFbo[0], tmpW, tmpH);
        blurPass(lvTex[n], 1f / tmpW, 0f);
        bindTarget(tmpFbo[1], tmpW, tmpH);
        blurPass(tmpTex[0], 0f, 1f / tmpH);
        bindTarget(0, outW, outH);
        draw2d(tmpTex[1], identity);
    }

    /**
     * Copies the unblurred source into a {@code w x h} RGBA readback (rows
     * bottom-up, GL order) for the Glass backdrop or a poster. Builds the
     * pyramid levels it needs; the caller re-binds its own target afterwards.
     */
    boolean readSource(int srcType, int srcTex, float[] texM, int w, int h, ByteBuffer out) {
        if (!ready || w <= 0 || h <= 0 || out == null || out.capacity() < w * h * 4)
            return false;
        // Pick the pyramid level just larger than the request, then a final
        // bilinear step to the exact size.
        int k = 1;
        while (k < MAX_LEVELS - 1 && lvW[k + 1] >= w && lvH[k + 1] >= h)
            k++;
        if (lvW[1] < w || lvH[1] < h)
            k = 0;
        if (rbTex[0] != 0 && (rbW != w || rbH != h))
            freeTarget(rbTex, rbFbo, 0);
        rbW = w;
        rbH = h;
        if (k == 0) {
            ensureTarget(rbTex, rbFbo, 0, w, h);
            bindTarget(rbFbo[0], w, h);
            drawSource(srcType, srcTex, texM);
        } else {
            ensureTarget(lvTex, lvFbo, 1, lvW[1], lvH[1]);
            bindTarget(lvFbo[1], lvW[1], lvH[1]);
            drawSource(srcType, srcTex, texM);
            for (int i = 2; i <= k; i++) {
                ensureTarget(lvTex, lvFbo, i, lvW[i], lvH[i]);
                bindTarget(lvFbo[i], lvW[i], lvH[i]);
                draw2d(lvTex[i - 1], identity);
            }
            ensureTarget(rbTex, rbFbo, 0, w, h);
            bindTarget(rbFbo[0], w, h);
            draw2d(lvTex[k], identity);
        }
        out.position(0);
        GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, out);
        out.position(0);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        return GLES20.glGetError() == GLES20.GL_NO_ERROR;
    }

    private void ensureTarget(int[] tex, int[] fbo, int i, int w, int h) {
        if (tex[i] != 0)
            return;
        int[] t = new int[1];
        GLES20.glGenTextures(1, t, 0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t[0]);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA,
                GLES20.GL_UNSIGNED_BYTE, null);
        int[] f = new int[1];
        GLES20.glGenFramebuffers(1, f, 0);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, f[0]);
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0,
                GLES20.GL_TEXTURE_2D, t[0], 0);
        tex[i] = t[0];
        fbo[i] = f[0];
    }

    private void freeTarget(int[] tex, int[] fbo, int i) {
        if (fbo[i] != 0)
            GLES20.glDeleteFramebuffers(1, new int[] { fbo[i] }, 0);
        if (tex[i] != 0)
            GLES20.glDeleteTextures(1, new int[] { tex[i] }, 0);
        fbo[i] = 0;
        tex[i] = 0;
    }

    private void bindTarget(int fbo, int w, int h) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo);
        GLES20.glViewport(0, 0, w, h);
    }

    private void drawSource(int srcType, int srcTex, float[] texM) {
        if (srcType == SRC_OES) {
            useProgram(progOes, texM);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, srcTex);
            GLES20.glUniform1i(GLES20.glGetUniformLocation(progOes, "uTex"), 0);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        } else {
            draw2d(srcTex, texM);
        }
    }

    private void draw2d(int tex, float[] texM) {
        useProgram(prog2d, texM);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex);
        GLES20.glUniform1i(GLES20.glGetUniformLocation(prog2d, "uTex"), 0);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
    }

    private void blurPass(int tex, float sx, float sy) {
        useProgram(progBlur, identity);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex);
        GLES20.glUniform1i(GLES20.glGetUniformLocation(progBlur, "uTex"), 0);
        GLES20.glUniform2f(GLES20.glGetUniformLocation(progBlur, "uStep"), sx, sy);
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progBlur, "uW0"), w0);
        GLES20.glUniform1fv(GLES20.glGetUniformLocation(progBlur, "uW"), MAX_PAIRS, weights, 0);
        GLES20.glUniform1fv(GLES20.glGetUniformLocation(progBlur, "uO"), MAX_PAIRS, offsets, 0);
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progBlur, "uCount"), count);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
    }

    private void useProgram(int prog, float[] texM) {
        GLES20.glUseProgram(prog);
        int aPos = GLES20.glGetAttribLocation(prog, "aPos");
        GLES20.glEnableVertexAttribArray(aPos);
        quad.position(0);
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 8, quad);
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(prog, "uTexM"), 1, false, texM, 0);
    }

    void release() {
        for (int i = 0; i < MAX_LEVELS; i++)
            freeTarget(lvTex, lvFbo, i);
        freeTarget(rbTex, rbFbo, 0);
        rbW = rbH = 0;
        freeTarget(tmpTex, tmpFbo, 0);
        freeTarget(tmpTex, tmpFbo, 1);
        if (progOes != 0)
            GLES20.glDeleteProgram(progOes);
        if (prog2d != 0)
            GLES20.glDeleteProgram(prog2d);
        if (progBlur != 0)
            GLES20.glDeleteProgram(progBlur);
        progOes = prog2d = progBlur = 0;
        ready = false;
        configuredSigma = -1f;
        configuredBaseW = configuredBaseH = 0;
        tmpW = tmpH = 0;
        for (int i = 0; i < MAX_LEVELS; i++)
            lvW[i] = lvH[i] = 0;
    }

    private static int program(String vs, String fs) {
        int v = shader(GLES20.GL_VERTEX_SHADER, vs);
        int f = shader(GLES20.GL_FRAGMENT_SHADER, fs);
        if (v == 0 || f == 0)
            return 0;
        int p = GLES20.glCreateProgram();
        GLES20.glAttachShader(p, v);
        GLES20.glAttachShader(p, f);
        GLES20.glLinkProgram(p);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0);
        GLES20.glDeleteShader(v);
        GLES20.glDeleteShader(f);
        if (ok[0] == 0) {
            Log.w(TAG, "link: " + GLES20.glGetProgramInfoLog(p));
            GLES20.glDeleteProgram(p);
            return 0;
        }
        return p;
    }

    private static int shader(int type, String src) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) {
            Log.w(TAG, "compile: " + GLES20.glGetShaderInfoLog(s));
            GLES20.glDeleteShader(s);
            return 0;
        }
        return s;
    }

    /** Sigma (screen pixels) of the platform blur of {@code radiusPx}. */
    static float sigmaForRadius(float radiusPx) {
        return radiusPx <= 0f ? 0f : 0.57735f * radiusPx + 0.5f;
    }

    /** RGBA rows (bottom-up) to an upright ARGB_8888 bitmap of w x h. */
    static void readbackToBitmap(ByteBuffer rgba, int w, int h, Bitmap dst, ByteBuffer flipScratch) {
        int row = w * 4;
        flipScratch.position(0);
        for (int y = h - 1; y >= 0; y--) {
            rgba.limit((y + 1) * row);
            rgba.position(y * row);
            flipScratch.put(rgba);
        }
        rgba.clear();
        flipScratch.position(0);
        dst.copyPixelsFromBuffer(flipScratch);
        flipScratch.position(0);
    }

    // ── EGL ─────────────────────────────────────────────────────────────────

    /** One EGL context with a 1x1 pbuffer and, once possible, a window surface. */
    static final class Egl {
        EGLDisplay display = EGL14.EGL_NO_DISPLAY;
        EGLContext context = EGL14.EGL_NO_CONTEXT;
        EGLConfig config;
        EGLSurface pbuffer = EGL14.EGL_NO_SURFACE;
        EGLSurface window = EGL14.EGL_NO_SURFACE;

        boolean init() {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            if (display == EGL14.EGL_NO_DISPLAY)
                return false;
            int[] ver = new int[2];
            if (!EGL14.eglInitialize(display, ver, 0, ver, 1))
                return false;
            int[] attribs = { EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                    EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT | EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE };
            EGLConfig[] configs = new EGLConfig[1];
            int[] num = new int[1];
            if (!EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, num, 0) || num[0] <= 0)
                return false;
            config = configs[0];
            context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT,
                    new int[] { EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE }, 0);
            if (context == null || context == EGL14.EGL_NO_CONTEXT)
                return false;
            pbuffer = EGL14.eglCreatePbufferSurface(display, config,
                    new int[] { EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE }, 0);
            if (pbuffer == null || pbuffer == EGL14.EGL_NO_SURFACE)
                return false;
            return EGL14.eglMakeCurrent(display, pbuffer, pbuffer, context);
        }

        /** Connects to the output texture; false while another producer still holds it. */
        boolean createWindow(SurfaceTexture output) {
            if (window != EGL14.EGL_NO_SURFACE)
                return true;
            try {
                if (output == null || output.isReleased())
                    return false;
                EGLSurface s = EGL14.eglCreateWindowSurface(display, config, output,
                        new int[] { EGL14.EGL_NONE }, 0);
                if (s == null || s == EGL14.EGL_NO_SURFACE)
                    return false;
                window = s;
                return true;
            } catch (Throwable t) {
                return false;
            }
        }

        boolean makeWindowCurrent() {
            return window != EGL14.EGL_NO_SURFACE && EGL14.eglMakeCurrent(display, window, window, context);
        }

        void makePbufferCurrent() {
            EGL14.eglMakeCurrent(display, pbuffer, pbuffer, context);
        }

        int windowWidth() {
            int[] v = new int[1];
            EGL14.eglQuerySurface(display, window, EGL14.EGL_WIDTH, v, 0);
            return v[0];
        }

        int windowHeight() {
            int[] v = new int[1];
            EGL14.eglQuerySurface(display, window, EGL14.EGL_HEIGHT, v, 0);
            return v[0];
        }

        /** False when the window surface is gone (the caller drops it). */
        boolean swap() {
            return EGL14.eglSwapBuffers(display, window);
        }

        void destroyWindow() {
            if (window != EGL14.EGL_NO_SURFACE) {
                EGL14.eglMakeCurrent(display, pbuffer, pbuffer, context);
                EGL14.eglDestroySurface(display, window);
                window = EGL14.EGL_NO_SURFACE;
            }
        }

        void release() {
            if (display == EGL14.EGL_NO_DISPLAY)
                return;
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            if (window != EGL14.EGL_NO_SURFACE)
                EGL14.eglDestroySurface(display, window);
            if (pbuffer != EGL14.EGL_NO_SURFACE)
                EGL14.eglDestroySurface(display, pbuffer);
            if (context != EGL14.EGL_NO_CONTEXT)
                EGL14.eglDestroyContext(display, context);
            EGL14.eglReleaseThread();
            window = pbuffer = EGL14.EGL_NO_SURFACE;
            context = EGL14.EGL_NO_CONTEXT;
            display = EGL14.EGL_NO_DISPLAY;
        }
    }
}
