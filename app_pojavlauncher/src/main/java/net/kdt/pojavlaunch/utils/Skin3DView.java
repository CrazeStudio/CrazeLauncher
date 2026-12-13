package net.kdt.pojavlaunch.utils;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LightingColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Freeze-proof, hardware-accelerated Canvas 3D Minecraft character skin and cape viewer.
 * Avoids GLSurfaceView/AlertDialog surface deadlocks while supporting 360-degree
 * touch-drag rotation, 64x64 skins (classic 4px & slim 3px), outer overlay layers, and capes.
 */
public class Skin3DView extends View {
    private static final float PX = 1.0f / 16.0f;

    private static final class Face {
        final float[] verts = new float[12]; // 4 corners * (x, y, z)
        final float nx, ny, nz;
        final Bitmap tex;
        final float[] src = new float[8];
        final float[] dst = new float[8];
        final Paint paint;
        final int layerOrder; // 0 = inner body, 1 = outer overlay
        float depth;

        Face(float x0, float y0, float z0,
             float x1, float y1, float z1,
             float x2, float y2, float z2,
             float x3, float y3, float z3,
             float nx, float ny, float nz,
             Bitmap tex, int layerOrder) {
            verts[0] = x0; verts[1] = y0; verts[2] = z0;
            verts[3] = x1; verts[4] = y1; verts[5] = z1;
            verts[6] = x2; verts[7] = y2; verts[8] = z2;
            verts[9] = x3; verts[10] = y3; verts[11] = z3;
            this.nx = nx;
            this.ny = ny;
            this.nz = nz;
            this.tex = tex;
            this.layerOrder = layerOrder;
            float w = tex.getWidth();
            float h = tex.getHeight();
            src[0] = 0; src[1] = 0;
            src[2] = 0; src[3] = h;
            src[4] = w; src[5] = h;
            src[6] = w; src[7] = 0;
            this.paint = new Paint();
            this.paint.setFilterBitmap(false);
            this.paint.setAntiAlias(false);
        }
    }

    private final List<Face> faces = new ArrayList<>();
    private final List<Face> visibleFaces = new ArrayList<>();
    private final Matrix polyMatrix = new Matrix();

    private Bitmap skinSheet;
    private Bitmap capeSheet;
    private boolean slimModel;
    private float yawDeg = 24f;
    private float pitchDeg = -10f;
    private float lastTouchX;
    private float lastTouchY;
    private boolean isDragging;
    private long lastFrameNs;

    public Skin3DView(Context context) {
        super(context);
        setSkinAndCape(null, false, null);
    }

    public void setSkinBitmap(@Nullable Bitmap bmp, boolean slim) {
        setSkinAndCape(bmp, slim, capeSheet);
    }

    public void setCapeBitmap(@Nullable Bitmap capeBmp) {
        setSkinAndCape(skinSheet, slimModel, capeBmp);
    }

    public void setSkinAndCape(@Nullable Bitmap skinBmp, boolean slim, @Nullable Bitmap capeBmp) {
        Bitmap nextSkin = (skinBmp != null && !skinBmp.isRecycled())
                ? skinBmp.copy(Bitmap.Config.ARGB_8888, false)
                : createDefaultSteveBitmap();
        Bitmap nextCape = (capeBmp != null && !capeBmp.isRecycled())
                ? LocalSkinManager.normalizeCapeBitmap(capeBmp)
                : null;
        recycleResources();
        skinSheet = nextSkin;
        capeSheet = nextCape;
        slimModel = slim;
        rebuildFaces();
        invalidate();
    }

public void setCameraAngle(float yaw, float pitch) { this.yawDeg = yaw; this.pitchDeg = Math.max(-45f, Math.min(45f, pitch)); invalidate(); }

    private void recycleResources() {
        for (Face f : faces) {
            if (f.tex != null && !f.tex.isRecycled()) {
                f.tex.recycle();
            }
        }
        faces.clear();
        visibleFaces.clear();
        if (skinSheet != null && !skinSheet.isRecycled()) {
            skinSheet.recycle();
            skinSheet = null;
        }
        if (capeSheet != null && !capeSheet.isRecycled()) {
            capeSheet.recycle();
            capeSheet = null;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        recycleResources();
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
            yawDeg = (yawDeg + dx * 0.7f) % 360f;
            pitchDeg = Math.max(-45f, Math.min(45f, pitchDeg + dy * 0.45f));
            invalidate();
            return true;
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            isDragging = false;
            lastFrameNs = System.nanoTime();
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
            postInvalidateOnAnimation();
            return true;
        }
        return super.onTouchEvent(event);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0 || faces.isEmpty()) return;

        long now = System.nanoTime();
        if (lastFrameNs == 0L) lastFrameNs = now;
        float dt = Math.min(0.05f, (now - lastFrameNs) / 1_000_000_000f);
        lastFrameNs = now;

        if (!isDragging) {
            yawDeg = (yawDeg + dt * 28f) % 360f;
        }

        double yaw = Math.toRadians(yawDeg);
        double pitch = Math.toRadians(pitchDeg);
        float cy = (float) Math.cos(yaw);
        float sy = (float) Math.sin(yaw);
        float cp = (float) Math.cos(pitch);
        float sp = (float) Math.sin(pitch);

        float cx = w * 0.5f;
        float cyScreen = h * 0.5f;
        float camDist = 4.2f;
        float scale = Math.min(w, h * 0.85f) * 1.48f;

        visibleFaces.clear();
        for (int i = 0; i < faces.size(); i++) {
            Face f = faces.get(i);

            // Rotate face normal
            float nx1 = f.nx * cy + f.nz * sy;
            float nz1 = -f.nx * sy + f.nz * cy;
            float ny2 = f.ny * cp - nz1 * sp;
            float nz2 = f.ny * sp + nz1 * cp;

            // Back-face cull inner solid body faces; keep outer overlay faces visible from inside too
            if (f.layerOrder == 0 && nz2 <= 0.02f) continue;

            float zSum = 0f;
            float[] v = f.verts;
            for (int c = 0; c < 4; c++) {
                float vx = v[c * 3];
                float vy = v[c * 3 + 1];
                float vz = v[c * 3 + 2];

                // Yaw around Y
                float rx = vx * cy + vz * sy;
                float rz1 = -vx * sy + vz * cy;
                // Pitch around X
                float ry = vy * cp - rz1 * sp;
                float rz = vy * sp + rz1 * cp;

                float perspective = scale / (camDist - rz);
                f.dst[c * 2] = cx + rx * perspective;
                f.dst[c * 2 + 1] = cyScreen - ry * perspective;
                zSum += rz;
            }
            f.depth = zSum * 0.25f;

            // Directional lighting
            float light = Math.max(0f, nx1 * 0.30f + ny2 * 0.60f + Math.abs(nz2) * 0.72f);
            int shade = Math.min(255, Math.max(145, Math.round((0.62f + 0.38f * light) * 255f)));
            f.paint.setColorFilter(new LightingColorFilter(Color.rgb(shade, shade, shade), 0));
            visibleFaces.add(f);
        }

        Collections.sort(visibleFaces, (a, b) -> Float.compare(a.depth, b.depth));
        for (int i = 0; i < visibleFaces.size(); i++) {
            Face f = visibleFaces.get(i);
            if (polyMatrix.setPolyToPoly(f.src, 0, f.dst, 0, 4)) {
                canvas.drawBitmap(f.tex, polyMatrix, f.paint);
            }
        }

        if (!isDragging && isAttachedToWindow()) {
            postInvalidateOnAnimation();
        }
    }

    private void rebuildFaces() {
        faces.clear();
        if (skinSheet == null) return;
        int armW = slimModel ? 3 : 4;
        float armX = slimModel ? 5.5f * PX : 6.0f * PX;

        // Inner base layers (layerOrder = 0)
        addBox(0f, 12f * PX, 0f, 8f * PX, 8f * PX, 8f * PX, 0, 0, 8, 8, 8, 0);
        addBox(0f, 2f * PX, 0f, 8f * PX, 12f * PX, 4f * PX, 16, 16, 8, 12, 4, 0);
        addBox(-armX, 2f * PX, 0f, armW * PX, 12f * PX, 4f * PX, 40, 16, armW, 12, 4, 0);
        addBox(armX, 2f * PX, 0f, armW * PX, 12f * PX, 4f * PX, 32, 48, armW, 12, 4, 0);
        addBox(-2f * PX, -10f * PX, 0f, 4f * PX, 12f * PX, 4f * PX, 0, 16, 4, 12, 4, 0);
        addBox(2f * PX, -10f * PX, 0f, 4f * PX, 12f * PX, 4f * PX, 16, 48, 4, 12, 4, 0);

        // Outer overlay layers (layerOrder = 1)
        float infHead = 0.45f * PX;
        addBox(0f, 12f * PX, 0f, 8f * PX + infHead * 2f, 8f * PX + infHead * 2f, 8f * PX + infHead * 2f, 32, 0, 8, 8, 8, 1);
        float infBody = 0.35f * PX;
        addBox(0f, 2f * PX, 0f, 8f * PX + infBody * 2f, 12f * PX + infBody * 2f, 4f * PX + infBody * 2f, 16, 32, 8, 12, 4, 1);
        addBox(-armX, 2f * PX, 0f, armW * PX + infBody * 2f, 12f * PX + infBody * 2f, 4f * PX + infBody * 2f, 40, 32, armW, 12, 4, 1);
        addBox(armX, 2f * PX, 0f, armW * PX + infBody * 2f, 12f * PX + infBody * 2f, 4f * PX + infBody * 2f, 48, 48, armW, 12, 4, 1);
        addBox(-2f * PX, -10f * PX, 0f, 4f * PX + infBody * 2f, 12f * PX + infBody * 2f, 4f * PX + infBody * 2f, 0, 32, 4, 12, 4, 1);
        addBox(2f * PX, -10f * PX, 0f, 4f * PX + infBody * 2f, 12f * PX + infBody * 2f, 4f * PX + infBody * 2f, 0, 48, 4, 12, 4, 1);

        if (capeSheet != null && !capeSheet.isRecycled()) {
            addCapeFaces();
        }
    }

    private void addCapeFaces() {
        float w = 10f * PX;
        float h = 16f * PX;
        float d = 1f * PX;
        float pivotY = 8f * PX;
        float pivotZ = -2.2f * PX;
        float tiltRad = (float) Math.toRadians(12.0);
        float ct = (float) Math.cos(tiltRad);
        float st = (float) Math.sin(tiltRad);

        float x0 = -w * 0.5f, x1 = w * 0.5f;
        float y0 = pivotY - h, y1 = pivotY;
        float z0 = pivotZ - d, z1 = pivotZ;

        // Outer back (-Z), inner front (+Z), left (-X), right (+X), top (+Y), bottom (-Y)
        addTiltedCapeFace(x1, y1, z0, x1, y0, z0, x0, y0, z0, x0, y1, z0, 0, 0, -1, 1, 1, 10, 16, pivotY, pivotZ, ct, st);
        addTiltedCapeFace(x0, y1, z1, x0, y0, z1, x1, y0, z1, x1, y1, z1, 0, 0, 1, 12, 1, 10, 16, pivotY, pivotZ, ct, st);
        addTiltedCapeFace(x0, y1, z0, x0, y0, z0, x0, y0, z1, x0, y1, z1, -1, 0, 0, 0, 1, 1, 16, pivotY, pivotZ, ct, st);
        addTiltedCapeFace(x1, y1, z1, x1, y0, z1, x1, y0, z0, x1, y1, z0, 1, 0, 0, 11, 1, 1, 16, pivotY, pivotZ, ct, st);
        addTiltedCapeFace(x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, 0, 1, 0, 1, 0, 10, 1, pivotY, pivotZ, ct, st);
        addTiltedCapeFace(x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1, 0, -1, 0, 11, 0, 10, 1, pivotY, pivotZ, ct, st);
    }

    private void addTiltedCapeFace(
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            float nx, float ny, float nz,
            int ux, int uy, int uw, int uh,
            float pivotY, float pivotZ, float ct, float st) {
        int scale = Math.max(1, capeSheet.getWidth() / 64);
        int sx = ux * scale;
        int sy = uy * scale;
        int sw = uw * scale;
        int sh = uh * scale;
        if (sx + sw > capeSheet.getWidth() || sy + sh > capeSheet.getHeight()) return;

        Bitmap slice = Bitmap.createBitmap(capeSheet, sx, sy, sw, sh);
        float[] p0 = rotateAroundX(x0, y0, z0, pivotY, pivotZ, ct, st);
        float[] p1 = rotateAroundX(x1, y1, z1, pivotY, pivotZ, ct, st);
        float[] p2 = rotateAroundX(x2, y2, z2, pivotY, pivotZ, ct, st);
        float[] p3 = rotateAroundX(x3, y3, z3, pivotY, pivotZ, ct, st);
        float rny = ny * ct - nz * st;
        float rnz = ny * st + nz * ct;

        faces.add(new Face(
                p0[0], p0[1], p0[2],
                p1[0], p1[1], p1[2],
                p2[0], p2[1], p2[2],
                p3[0], p3[1], p3[2],
                nx, rny, rnz, slice, 0));
    }

    private static float[] rotateAroundX(float x, float y, float z, float py, float pz, float ct, float st) {
        float dy = y - py;
        float dz = z - pz;
        float ry = py + dy * ct - dz * st;
        float rz = pz + dy * st + dz * ct;
        return new float[]{x, ry, rz};
    }

    private void addBox(float cx, float cy, float cz,
                        float sx, float sy, float sz,
                        int tx, int ty, int tw, int th, int td, int layer) {
        float hx = sx * 0.5f, hy = sy * 0.5f, hz = sz * 0.5f;
        float x0 = cx - hx, x1 = cx + hx;
        float y0 = cy - hy, y1 = cy + hy;
        float z0 = cz - hz, z1 = cz + hz;

        addFace(x0, y1, z1, x0, y0, z1, x1, y0, z1, x1, y1, z1, 0, 0, 1, tx + td, ty + td, tw, th, layer);
        addFace(x1, y1, z0, x1, y0, z0, x0, y0, z0, x0, y1, z0, 0, 0, -1, tx + 2 * td + tw, ty + td, tw, th, layer);
        addFace(x0, y1, z0, x0, y0, z0, x0, y0, z1, x0, y1, z1, -1, 0, 0, tx, ty + td, td, th, layer);
        addFace(x1, y1, z1, x1, y0, z1, x1, y0, z0, x1, y1, z0, 1, 0, 0, tx + td + tw, ty + td, td, th, layer);
        addFace(x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, 0, 1, 0, tx + td, ty, tw, td, layer);
        addFace(x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1, 0, -1, 0, tx + td + tw, ty, tw, td, layer);
    }

    private void addFace(float x0, float y0, float z0,
                         float x1, float y1, float z1,
                         float x2, float y2, float z2,
                         float x3, float y3, float z3,
                         float nx, float ny, float nz,
                         int ux, int uy, int uw, int uh, int layer) {
        int scale = Math.max(1, skinSheet.getWidth() / 64);
        int sx = ux * scale;
        int sy = uy * scale;
        int sw = uw * scale;
        int sh = uh * scale;
        if (sx + sw > skinSheet.getWidth() || sy + sh > skinSheet.getHeight()) return;

        Bitmap slice = Bitmap.createBitmap(skinSheet, sx, sy, sw, sh);
        if (layer == 1 && isFullyTransparent(slice)) {
            slice.recycle();
            return;
        }
        faces.add(new Face(x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3, nx, ny, nz, slice, layer));
    }

    private static boolean isFullyTransparent(Bitmap bmp) {
        int w = bmp.getWidth();
        int h = bmp.getHeight();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (Color.alpha(bmp.getPixel(x, y)) > 10) return false;
            }
        }
        return true;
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
}
