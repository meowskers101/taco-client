package net.tacoplus;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

/**
 * Renders Taco's ImGui overlay into an offscreen premultiplied-alpha texture at a capped rate and
 * composites that texture on the frames in between, so the overlay is not rebuilt and re-drawn every
 * frame. The click GUI is never cached (it needs live input).
 */
public final class HudCache {
    public static final HudCache INSTANCE = new HudCache();

    private static final String VS = """
        #version 150
        void main() {
            vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
            gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
        }
        """;
    private static final String FS = """
        #version 150
        uniform sampler2D uTex;
        out vec4 color;
        void main() {
            color = texelFetch(uTex, ivec2(gl_FragCoord.xy), 0);
        }
        """;

    /** Refresh rate in Hz; 0 disables caching. Written by Performance+. */
    public volatile int rateHz;

    private int fbo;
    private int tex;
    private int width;
    private int height;
    private int program = -1;
    private int vao;
    private boolean valid;
    private long lastCapture;
    private boolean capturing;
    private boolean drewIntoTarget;
    private boolean broken;

    private HudCache() {
    }

    /** Called at the start of a frame's overlay pass. Returns true when the cached image was drawn and the pass can be skipped. */
    public boolean begin(boolean guiOpen, int w, int h) {
        this.capturing = false;
        if (this.broken || this.rateHz <= 0 || guiOpen || w <= 0 || h <= 0) {
            this.valid = false;
            return false;
        }
        long now = System.nanoTime();
        if (this.valid && w == this.width && h == this.height && now - this.lastCapture < 1_000_000_000L / this.rateHz) {
            this.composite();
            return true;
        }
        try {
            this.ensureTarget(w, h);
        } catch (RuntimeException e) {
            this.broken = true;
            return false;
        }
        this.capturing = true;
        this.drewIntoTarget = false;
        this.lastCapture = now;
        return false;
    }

    /** Replacement for the overlay pass binding the window framebuffer. */
    public void bindFramebuffer(int target, int id) {
        if (this.capturing && id == 0) {
            GL30.glBindFramebuffer(target, this.fbo);
            if (!this.drewIntoTarget) {
                GL11.glClearColor(0.0F, 0.0F, 0.0F, 0.0F);
                GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
                this.drewIntoTarget = true;
            }
            return;
        }
        GL30.glBindFramebuffer(target, id);
    }

    /** Called when the overlay pass returns. */
    public void end() {
        if (!this.capturing) {
            return;
        }
        this.capturing = false;
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
        this.valid = this.drewIntoTarget;
        if (this.valid) {
            this.composite();
        }
    }

    public void invalidate() {
        this.valid = false;
    }

    private void ensureTarget(int w, int h) {
        if (this.fbo != 0 && w == this.width && h == this.height) {
            return;
        }
        int prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        if (this.tex == 0) {
            this.tex = GL11.glGenTextures();
        }
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, this.tex);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, w, h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (java.nio.ByteBuffer) null);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevTex);
        int prevFbo = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        if (this.fbo == 0) {
            this.fbo = GL30.glGenFramebuffers();
        }
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, this.fbo);
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, this.tex, 0);
        int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, prevFbo);
        if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
            throw new IllegalStateException("HUD cache framebuffer incomplete: " + status);
        }
        this.width = w;
        this.height = h;
        this.valid = false;
    }

    private void ensureProgram() {
        if (this.program != -1) {
            return;
        }
        int vs = compile(GL20.GL_VERTEX_SHADER, VS);
        int fs = compile(GL20.GL_FRAGMENT_SHADER, FS);
        int p = GL20.glCreateProgram();
        GL20.glAttachShader(p, vs);
        GL20.glAttachShader(p, fs);
        GL30.glBindFragDataLocation(p, 0, "color");
        GL20.glLinkProgram(p);
        GL20.glDeleteShader(vs);
        GL20.glDeleteShader(fs);
        if (GL20.glGetProgrami(p, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
            String log = GL20.glGetProgramInfoLog(p);
            GL20.glDeleteProgram(p);
            throw new IllegalStateException("HUD cache shader link failed: " + log);
        }
        this.program = p;
        this.vao = GL30.glGenVertexArrays();
    }

    private static int compile(int type, String src) {
        int s = GL20.glCreateShader(type);
        GL20.glShaderSource(s, src);
        GL20.glCompileShader(s);
        if (GL20.glGetShaderi(s, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            String log = GL20.glGetShaderInfoLog(s);
            GL20.glDeleteShader(s);
            throw new IllegalStateException("HUD cache shader compile failed: " + log);
        }
        return s;
    }

    private void composite() {
        try {
            this.ensureProgram();
        } catch (RuntimeException e) {
            this.broken = true;
            this.valid = false;
            return;
        }
        // save the state we touch
        int prevProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int prevActive = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int prevVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int prevFbo = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        int prevArray = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        int srcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
        int dstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int srcA = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
        int dstA = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        int[] viewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);

        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
        GL11.glViewport(0, 0, this.width, this.height);
        GL11.glEnable(GL11.GL_BLEND);
        GL14.glBlendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        GL20.glUseProgram(this.program);
        GL20.glUniform1i(GL20.glGetUniformLocation(this.program, "uTex"), 0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, this.tex);
        GL30.glBindVertexArray(this.vao);
        GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);

        // restore
        GL30.glBindVertexArray(prevVao);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, prevArray);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevTex);
        GL13.glActiveTexture(prevActive);
        GL20.glUseProgram(prevProgram);
        GL14.glBlendFuncSeparate(srcRgb, dstRgb, srcA, dstA);
        setEnabled(GL11.GL_BLEND, blend);
        setEnabled(GL11.GL_DEPTH_TEST, depth);
        setEnabled(GL11.GL_CULL_FACE, cull);
        setEnabled(GL11.GL_SCISSOR_TEST, scissor);
        GL11.glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, prevFbo);
    }

    private static void setEnabled(int cap, boolean on) {
        if (on) {
            GL11.glEnable(cap);
        } else {
            GL11.glDisable(cap);
        }
    }
}
