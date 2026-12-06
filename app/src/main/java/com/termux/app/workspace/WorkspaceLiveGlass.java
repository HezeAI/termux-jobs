package com.termux.app.workspace;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RecordingCanvas;
import android.graphics.Rect;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.os.Build;
import android.view.View;

import androidx.annotation.RequiresApi;

import com.termux.view.TerminalView;

/** A per-surface, hardware-rendered backdrop. The caller guards capture recursion. */
@RequiresApi(33)
final class WorkspaceLiveGlass {
    /** One recorded viewport shared by all glass surfaces in a workspace. */
    static final class Scene {
        private final RenderNode node = new RenderNode("Workspace glass backdrop");
        private View source;
        private int width, height, scrollX, scrollY, topRow;
        private boolean dirty = true;

        void invalidate() { dirty = true; }

        void draw(Canvas canvas, View view) {
            int w = view.getWidth(), h = view.getHeight();
            int x = view.getScrollX(), y = view.getScrollY();
            int row = view instanceof TerminalView ? ((TerminalView) view).getTopRow() : 0;
            if (w <= 0 || h <= 0) return;
            if (dirty || source != view || width != w || height != h || scrollX != x
                || scrollY != y || topRow != row) {
                dirty = true;
                node.setPosition(0, 0, w, h);
                RecordingCanvas recorded = node.beginRecording(w, h);
                try {
                    recorded.translate(-x, -y);
                    view.draw(recorded);
                } finally {
                    node.endRecording();
                }
                source = view;
                width = w;
                height = h;
                scrollX = x;
                scrollY = y;
                topRow = row;
                dirty = false;
            }
            canvas.drawRenderNode(node);
        }
    }

    // Runtime shaders return premultiplied colors. Coordinates here are top-down,
    // unlike the WebGL framebuffer used by workspace-glass.html.
    private static final String SHADER =
        "uniform shader backdrop;\n" +
        "uniform float2 size;\n" +
        "uniform float radius;\n" +
        "uniform float density;\n" +
        "uniform float fluted;\n" +
        "float box(float2 p, float2 h, float r) {\n" +
        "  float2 q = abs(p) - h + r;\n" +
        "  return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;\n" +
        "}\n" +
        "half4 sampleBackdrop(float2 p) {\n" +
        "  return backdrop.eval(clamp(p, float2(0.5), size - float2(0.5)));\n" +
        "}\n" +
        "half4 main(float2 xy) {\n" +
        "  float2 p = xy - size * 0.5;\n" +
        "  float inset = min(3.0 * density, min(size.x, size.y) * 0.14);\n" +
        "  float2 h = max(size * 0.5 - float2(inset), float2(0.5));\n" +
        "  float r = clamp(radius, 0.0, min(h.x, h.y));\n" +
        "  float d = box(p, h, r);\n" +
        "  float mask = 1.0 - smoothstep(-0.75, 0.75, d);\n" +
        "  float sd = box(p - float2(0.0, 1.5 * density), h, r);\n" +
        "  float shadow = (1.0 - smoothstep(0.0, max(3.0 * density, 0.75), sd)) * (1.0 - mask) * 0.24;\n" +
        "  if (fluted < 0.5 && -d >= max(2.0 * density, 0.001)) {\n" +
        "    float coverage = mask * 0.8;\n" +
        "    return half4(half3(float3(0.08, 0.09, 0.10) * coverage), half(coverage + shadow));\n" +
        "  }\n" +
        "  float2 grad = float2(box(p + float2(0.75, 0.0), h, r) - box(p - float2(0.75, 0.0), h, r),\n" +
        "                       box(p + float2(0.0, 0.75), h, r) - box(p - float2(0.0, 0.75), h, r));\n" +
        "  float2 normal = grad / max(length(grad), 0.0001);\n" +
        "  float edge = exp(-abs(d) / max(8.0 * density, 1.0));\n" +
        "  float2 displacement = -normal * edge * (4.0 * density);\n" +
        "  float ridge = 0.0;\n" +
        "  if (fluted > 0.5) {\n" +
        "    float wave = cos((xy.x / density) / 18.0 * 6.28318530718);\n" +
        "    displacement += float2(3.2 * density * wave, 0.0);\n" +
        "    ridge = pow(max(wave, 0.0), 8.0) * 0.03;\n" +
        "  }\n" +
        "  half4 cr = sampleBackdrop(xy + displacement * 1.12);\n" +
        "  half4 cg = sampleBackdrop(xy + displacement);\n" +
        "  half4 cb = sampleBackdrop(xy + displacement * 0.88);\n" +
        "  float3 rgb = float3(cr.r, cg.g, cb.b);\n" +
        "  if (fluted > 0.5) {\n" +
        "    float2 blur = float2(0.0, 1.1 * density);\n" +
        "    rgb = rgb * 0.6 + float3(sampleBackdrop(xy + displacement + blur).rgb + sampleBackdrop(xy + displacement - blur).rgb) * 0.2;\n" +
        "  }\n" +
        "  rgb = mix(rgb, float3(0.08, 0.09, 0.10), fluted > 0.5 ? 0.43 : 0.27);\n" +
        "  float peak = max(rgb.r, max(rgb.g, rgb.b));\n" +
        "  rgb *= min(1.0, 0.20 / max(peak, 0.0001));\n" +
        "  float directional = max(dot(normal, normalize(float2(-0.65, -1.0))), 0.0) * 0.32\n" +
        "                    + max(dot(normal, normalize(float2(0.65, 1.0))), 0.0) * 0.18;\n" +
        "  rgb = mix(rgb, float3(1.0), clamp(exp(-abs(d) / max(1.5 * density, 0.75)) * directional + ridge, 0.0, 0.5));\n" +
        "  if (fluted < 0.5) {\n" +
        "    float rim = 1.0 - smoothstep(0.0, max(2.0 * density, 0.001), max(-d, 0.0));\n" +
        "    float coverage = mask * mix(0.8, 1.0, rim);\n" +
        "    float3 liquid = mix(float3(0.08, 0.09, 0.10), rgb, rim);\n" +
        "    return half4(half3(liquid * coverage), half(coverage + shadow));\n" +
        "  }\n" +
        "  float coverage = mask * float(cg.a);\n" +
        "  return half4(half3(rgb * coverage), half(coverage + shadow));\n" +
        "}\n";

    private final RenderNode node = new RenderNode("Workspace live glass");
    private final RuntimeShader shader = new RuntimeShader(SHADER);
    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final int[] sourceLocation = new int[2];
    private int shaderWidth, shaderHeight;
    private float shaderRadius = -1, shaderDensity = -1;
    private WorkspaceGlass.Kind shaderKind;

    WorkspaceLiveGlass() {}

    boolean draw(Canvas output, Rect bounds, Rect areaOnScreen, View source, Bitmap frozen,
                 Rect frozenArea, WorkspaceGlass.Kind kind, float radiusDp, float density, int alpha,
                 Scene scene) {
        if (Build.VERSION.SDK_INT < 33 || !output.isHardwareAccelerated() || bounds.isEmpty()
            || areaOnScreen.isEmpty() || density <= 0 || !Float.isFinite(density)
            || !Float.isFinite(radiusDp) || radiusDp < 0 || kind == null) return false;
        int width = bounds.width(), height = bounds.height();
        if (width != areaOnScreen.width() || height != areaOnScreen.height()) return false;
        try {
            if (width != shaderWidth || height != shaderHeight || radiusDp != shaderRadius
                || density != shaderDensity || kind != shaderKind) {
                shader.setFloatUniform("size", (float) width, (float) height);
                shader.setFloatUniform("radius", radiusDp * density);
                shader.setFloatUniform("density", density);
                shader.setFloatUniform("fluted", kind == WorkspaceGlass.Kind.FLUTED ? 1f : 0f);
                node.setRenderEffect(RenderEffect.createRuntimeShaderEffect(shader, "backdrop"));
                shaderWidth = width;
                shaderHeight = height;
                shaderRadius = radiusDp;
                shaderDensity = density;
                shaderKind = kind;
            }
            node.setPosition(0, 0, width, height);
            node.setAlpha(Math.max(0, Math.min(255, alpha)) / 255f);
            RecordingCanvas recording = node.beginRecording(width, height);
            try {
                recording.drawColor(WorkspaceDialogs.BG);
                recording.translate(-areaOnScreen.left, -areaOnScreen.top);
                if (source != null && source.isShown()) {
                    if (scene == null) return false;
                    source.getLocationOnScreen(sourceLocation);
                    recording.save();
                    recording.clipRect(sourceLocation[0], sourceLocation[1],
                        sourceLocation[0] + source.getWidth(), sourceLocation[1] + source.getHeight());
                    recording.translate(sourceLocation[0], sourceLocation[1]);
                    scene.draw(recording, source);
                    recording.restore();
                } else if (kind == WorkspaceGlass.Kind.FLUTED && frozen != null && !frozen.isRecycled()
                    && frozenArea != null && !frozenArea.isEmpty()) {
                    recording.drawBitmap(frozen, null, frozenArea, bitmapPaint);
                }
            } finally {
                node.endRecording();
            }
            int save = output.save();
            try {
                output.translate(bounds.left, bounds.top);
                output.drawRenderNode(node);
            } finally {
                output.restoreToCount(save);
            }
            return true;
        } catch (RuntimeException failure) {
            return false;
        }
    }
}
