package net.kdt.pojavlaunch.utils;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.GLUtils;
import android.opengl.Matrix;
import android.os.SystemClock;
import android.view.MotionEvent;

import androidx.annotation.Nullable;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public class Skin3DView extends GLSurfaceView {
    private final SkinRenderer renderer;
    private float lastTouchX;
    private float lastTouchY;
    private volatile boolean isDragging;

    public Skin3DView(Context context) {
        super(context);
        setEGLContextClientVersion(2);
        setEGLConfigChooser(8, 8, 8, 8, 16, 0);
        renderer = new SkinRenderer();
        setRenderer(renderer);
        setRenderMode(RENDERMODE_CONTINUOUSLY);
    }

    public void setSkinBitmap(@Nullable Bitmap bmp, boolean slim) {
        Bitmap safeCopy = createSafeSkinBitmap(bmp);
        renderer.updateSkin(safeCopy, slim);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            lastTouchX = event.getX();
            lastTouchY = event.getY();
            isDragging = true;
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            return true;
        } else if (action == MotionEvent.ACTION_MOVE) {
            float dx = event.getX() - lastTouchX;
            float dy = event.getY() - lastTouchY;
            lastTouchX = event.getX();
            lastTouchY = event.getY();
            renderer.addRotation(dx * 0.65f, dy * 0.45f);
            return true;
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            isDragging = false;
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
            return true;
        }
        return super.onTouchEvent(event);
    }

    private static Bitmap createSafeSkinBitmap(@Nullable Bitmap src) {
        if (src != null && !src.isRecycled()) {
            return src.copy(Bitmap.Config.ARGB_8888, false);
        }
        return createDefaultSteveBitmap();
    }

    private static Bitmap createDefaultSteveBitmap() {
        Bitmap b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint();
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFC89B7B);
        c.drawRect(0, 0, 32, 16, p);
        p.setColor(0xFF3E2723);
        c.drawRect(8, 0, 16, 8, p);
        c.drawRect(0, 8, 32, 10, p);
        p.setColor(0xFFFFFFFF);
        c.drawRect(9, 11, 11, 12, p);
        c.drawRect(13, 11, 15, 12, p);
        p.setColor(0xFF3B5998);
        c.drawRect(10, 11, 11, 12, p);
        c.drawRect(13, 11, 14, 12, p);
        p.setColor(0xFF00BFA5);
        c.drawRect(16, 16, 40, 32, p);
        p.setColor(0xFFC89B7B);
        c.drawRect(40, 16, 56, 32, p);
        c.drawRect(32, 48, 48, 64, p);
        p.setColor(0xFF00BFA5);
        c.drawRect(40, 20, 56, 24, p);
        c.drawRect(32, 52, 48, 56, p);
        p.setColor(0xFF283593);
        c.drawRect(0, 16, 16, 32, p);
        c.drawRect(16, 48, 32, 64, p);
        p.setColor(0xFF37474F);
        c.drawRect(4, 28, 12, 32, p);
        c.drawRect(20, 60, 28, 64, p);
        return b;
    }

    private final class SkinRenderer implements Renderer {
        private static final int FLOATS_PER_VERTEX = 8;
        private static final int STRIDE_BYTES = FLOATS_PER_VERTEX * 4;
        private static final float PX = 1.0f / 16.0f;

        private final Object lock = new Object();
        private final float[] projMatrix = new float[16];
        private final float[] viewMatrix = new float[16];
        private final float[] modelMatrix = new float[16];
        private final float[] vpMatrix = new float[16];
        private final float[] mvpMatrix = new float[16];

        private int programId;
        private int textureId;
        private int aPosLoc;
        private int aNormLoc;
        private int aUvLoc;
        private int uMvpLoc;
        private int uModelLoc;
        private int uTexLoc;

        private float yaw = 24f;
        private float pitch = -10f;
        private long lastFrameMs;

        private Bitmap pendingBitmap = createDefaultSteveBitmap();
        private boolean textureDirty = true;
        private boolean slimModel = false;
        private boolean geometryDirty = true;

        private FloatBuffer vertexBuffer;
        private int vertexCount;

        void updateSkin(Bitmap bmp, boolean slim) {
            synchronized (lock) {
                if (pendingBitmap != null && !pendingBitmap.isRecycled()) {
                    pendingBitmap.recycle();
                }
                pendingBitmap = bmp;
                textureDirty = true;
                if (slimModel != slim) {
                    slimModel = slim;
                    geometryDirty = true;
                }
            }
        }

        void addRotation(float dYaw, float dPitch) {
            synchronized (lock) {
                yaw = (yaw + dYaw) % 360f;
                pitch = Math.max(-45f, Math.min(45f, pitch + dPitch));
            }
        }

        @Override
        public void onSurfaceCreated(GL10 gl, EGLConfig config) {
            GLES20.glClearColor(0x14 / 255f, 0x16 / 255f, 0x1B / 255f, 1.0f);
            GLES20.glEnable(GLES20.GL_DEPTH_TEST);
            GLES20.glDepthFunc(GLES20.GL_LEQUAL);

            programId = buildProgram();
            aPosLoc = GLES20.glGetAttribLocation(programId, "aPos");
            aNormLoc = GLES20.glGetAttribLocation(programId, "aNorm");
            aUvLoc = GLES20.glGetAttribLocation(programId, "aUv");
            uMvpLoc = GLES20.glGetUniformLocation(programId, "uMvp");
            uModelLoc = GLES20.glGetUniformLocation(programId, "uModel");
            uTexLoc = GLES20.glGetUniformLocation(programId, "uTex");

            int[] tex = new int[1];
            GLES20.glGenTextures(1, tex, 0);
            textureId = tex[0];
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);

            synchronized (lock) {
                textureDirty = true;
                geometryDirty = true;
            }
            lastFrameMs = SystemClock.uptimeMillis();
        }

        @Override
        public void onSurfaceChanged(GL10 gl, int width, int height) {
            GLES20.glViewport(0, 0, width, height);
            float aspect = height > 0 ? (float) width / (float) height : 1f;
            Matrix.perspectiveM(projMatrix, 0, 36f, aspect, 0.5f, 20f);
            Matrix.setLookAtM(viewMatrix, 0, 0f, 0.05f, 3.65f, 0f, 0.0f, 0f, 0f, 1f, 0f);
            Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0);
        }

        @Override
        public void onDrawFrame(GL10 gl) {
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);

            long now = SystemClock.uptimeMillis();
            float dt = Math.min(0.05f, (now - lastFrameMs) / 1000f);
            lastFrameMs = now;

            float curYaw;
            float curPitch;
            boolean slimNow;
            boolean rebuildGeo = false;
            Bitmap uploadBmp = null;

            synchronized (lock) {
                if (!isDragging) {
                    yaw = (yaw + dt * 26f) % 360f;
                }
                curYaw = yaw;
                curPitch = pitch;
                slimNow = slimModel;
                if (geometryDirty) {
                    rebuildGeo = true;
                    geometryDirty = false;
                }
                if (textureDirty && pendingBitmap != null && !pendingBitmap.isRecycled()) {
                    uploadBmp = pendingBitmap;
                    pendingBitmap = null;
                    textureDirty = false;
                }
            }

            if (rebuildGeo || vertexBuffer == null) {
                rebuildCharacterMesh(slimNow);
            }
            if (uploadBmp != null) {
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId);
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, uploadBmp, 0);
                uploadBmp.recycle();
            }

            if (vertexBuffer == null || vertexCount == 0) return;

            Matrix.setIdentityM(modelMatrix, 0);
            Matrix.rotateM(modelMatrix, 0, curPitch, 1f, 0f, 0f);
            Matrix.rotateM(modelMatrix, 0, curYaw, 0f, 1f, 0f);
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0);

            GLES20.glUseProgram(programId);
            GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0);
            GLES20.glUniformMatrix4fv(uModelLoc, 1, false, modelMatrix, 0);

            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId);
            GLES20.glUniform1i(uTexLoc, 0);

            vertexBuffer.position(0);
            GLES20.glEnableVertexAttribArray(aPosLoc);
            GLES20.glVertexAttribPointer(aPosLoc, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, vertexBuffer);

            vertexBuffer.position(3);
            GLES20.glEnableVertexAttribArray(aNormLoc);
            GLES20.glVertexAttribPointer(aNormLoc, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, vertexBuffer);

            vertexBuffer.position(6);
            GLES20.glEnableVertexAttribArray(aUvLoc);
            GLES20.glVertexAttribPointer(aUvLoc, 2, GLES20.GL_FLOAT, false, STRIDE_BYTES, vertexBuffer);

            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount);

            GLES20.glDisableVertexAttribArray(aPosLoc);
            GLES20.glDisableVertexAttribArray(aNormLoc);
            GLES20.glDisableVertexAttribArray(aUvLoc);
        }

        private void rebuildCharacterMesh(boolean slim) {
            List<Float> v = new ArrayList<>(12 * 36 * FLOATS_PER_VERTEX);
            float armW = slim ? 3f : 4f;
            float armX = slim ? 5.5f * PX : 6.0f * PX;

            addBox(v, 0f, 12f * PX, 0f, 8f * PX, 8f * PX, 8f * PX, 0, 0, 8, 8, 8);
            addBox(v, 0f, 2f * PX, 0f, 8f * PX, 12f * PX, 4f * PX, 16, 16, 8, 12, 4);
            addBox(v, -armX, 2f * PX, 0f, armW * PX, 12f * PX, 4f * PX, 40, 16, (int) armW, 12, 4);
            addBox(v, armX, 2f * PX, 0f, armW * PX, 12f * PX, 4f * PX, 32, 48, (int) armW, 12, 4);
            addBox(v, -2f * PX, -10f * PX, 0f, 4f * PX, 12f * PX, 4f * PX, 0, 16, 4, 12, 4);
            addBox(v, 2f * PX, -10f * PX, 0f, 4f * PX, 12f * PX, 4f * PX, 16, 48, 4, 12, 4);

            float inf = 0.45f * PX;
            addBox(v, 0f, 12f * PX, 0f, 8f * PX + inf * 2f, 8f * PX + inf * 2f, 8f * PX + inf * 2f, 32, 0, 8, 8, 8);
            float infBody = 0.35f * PX;
            addBox(v, 0f, 2f * PX, 0f, 8f * PX + infBody * 2f, 12f * PX + infBody * 2f, 4f * PX + infBody * 2f, 16, 32, 8, 12, 4);
            addBox(v, -armX, 2f * PX, 0f, armW * PX + infBody * 2f, 12f * PX + infBody * 2f, 4f * PX + infBody * 2f, 40, 32, (int) armW, 12, 4);
            addBox(v, armX, 2f * PX, 0f, armW * PX + infBody * 2f, 12f * PX + infBody * 2f, 4f * PX + infBody * 2f, 48, 48, (int) armW, 12, 4);
            addBox(v, -2f * PX, -10f * PX, 0f, 4f * PX + infBody * 2f, 12f * PX + infBody * 2f, 4f * PX + infBody * 2f, 0, 32, 4, 12, 4);
            addBox(v, 2f * PX, -10f * PX, 0f, 4f * PX + infBody * 2f, 12f * PX + infBody * 2f, 4f * PX + infBody * 2f, 0, 48, 4, 12, 4);

            float[] arr = new float[v.size()];
            for (int i = 0; i < arr.length; i++) arr[i] = v.get(i);
            vertexCount = arr.length / FLOATS_PER_VERTEX;
            ByteBuffer bb = ByteBuffer.allocateDirect(arr.length * 4);
            bb.order(ByteOrder.nativeOrder());
            vertexBuffer = bb.asFloatBuffer();
            vertexBuffer.put(arr);
            vertexBuffer.position(0);
        }

        private void addBox(List<Float> v, float cx, float cy, float cz,
                            float sx, float sy, float sz,
                            int tx, int ty, int tw, int th, int td) {
            float hx = sx * 0.5f;
            float hy = sy * 0.5f;
            float hz = sz * 0.5f;
            float x0 = cx - hx, x1 = cx + hx;
            float y0 = cy - hy, y1 = cy + hy;
            float z0 = cz - hz, z1 = cz + hz;

            addQuad(v, x0, y1, z1, x0, y0, z1, x1, y0, z1, x1, y1, z1, 0, 0, 1,
                    tx + td, ty + td, tw, th);
            addQuad(v, x1, y1, z0, x1, y0, z0, x0, y0, z0, x0, y1, z0, 0, 0, -1,
                    tx + 2 * td + tw, ty + td, tw, th);
            addQuad(v, x0, y1, z0, x0, y0, z0, x0, y0, z1, x0, y1, z1, -1, 0, 0,
                    tx, ty + td, td, th);
            addQuad(v, x1, y1, z1, x1, y0, z1, x1, y0, z0, x1, y1, z0, 1, 0, 0,
                    tx + td + tw, ty + td, td, th);
            addQuad(v, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, 0, 1, 0,
                    tx + td, ty, tw, td);
            addQuad(v, x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1, 0, -1, 0,
                    tx + td + tw, ty, tw, td);
        }

        private void addQuad(List<Float> v,
                             float x0, float y0, float z0,
                             float x1, float y1, float z1,
                             float x2, float y2, float z2,
                             float x3, float y3, float z3,
                             float nx, float ny, float nz,
                             int ux, int uy, int uw, int uh) {
            float u0 = ux / 64f, u1 = (ux + uw) / 64f;
            float v0 = uy / 64f, v1 = (uy + uh) / 64f;
            putVert(v, x0, y0, z0, nx, ny, nz, u0, v0);
            putVert(v, x1, y1, z1, nx, ny, nz, u0, v1);
            putVert(v, x2, y2, z2, nx, ny, nz, u1, v1);
            putVert(v, x0, y0, z0, nx, ny, nz, u0, v0);
            putVert(v, x2, y2, z2, nx, ny, nz, u1, v1);
            putVert(v, x3, y3, z3, nx, ny, nz, u1, v0);
        }

        private void putVert(List<Float> v, float x, float y, float z,
                             float nx, float ny, float nz, float u, float tv) {
            v.add(x); v.add(y); v.add(z);
            v.add(nx); v.add(ny); v.add(nz);
            v.add(u); v.add(tv);
        }

        private int buildProgram() {
            String vs =
                    "uniform mat4 uMvp;" +
                    "uniform mat4 uModel;" +
                    "attribute vec3 aPos;" +
                    "attribute vec3 aNorm;" +
                    "attribute vec2 aUv;" +
                    "varying vec2 vUv;" +
                    "varying vec3 vNorm;" +
                    "void main() {" +
                    "  vUv = aUv;" +
                    "  vNorm = mat3(uModel) * aNorm;" +
                    "  gl_Position = uMvp * vec4(aPos, 1.0);" +
                    "}";
            String fs =
                    "precision mediump float;" +
                    "uniform sampler2D uTex;" +
                    "varying vec2 vUv;" +
                    "varying vec3 vNorm;" +
                    "void main() {" +
                    "  vec4 c = texture2D(uTex, vUv);" +
                    "  if (c.a < 0.1) discard;" +
                    "  float light = max(dot(normalize(vNorm), normalize(vec3(0.35, 0.7, 0.65))), 0.0) * 0.35 + 0.65;" +
                    "  gl_FragColor = vec4(c.rgb * light, 1.0);" +
                    "}";
            int vShader = compileShader(GLES20.GL_VERTEX_SHADER, vs);
            int fShader = compileShader(GLES20.GL_FRAGMENT_SHADER, fs);
            int prog = GLES20.glCreateProgram();
            GLES20.glAttachShader(prog, vShader);
            GLES20.glAttachShader(prog, fShader);
            GLES20.glLinkProgram(prog);
            return prog;
        }

        private int compileShader(int type, String src) {
            int s = GLES20.glCreateShader(type);
            GLES20.glShaderSource(s, src);
            GLES20.glCompileShader(s);
            return s;
        }
    }
}
