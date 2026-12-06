package com.termux.app.workspace;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import com.termux.app.TermuxActivity;
import com.termux.view.TerminalView;

import org.json.JSONArray;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/** A single local WebGL2 renderer per workspace. Only the backdrop enters the shader. */
final class WorkspaceGlass {
    enum Kind {
        LIQUID("liquid"), FLUTED("fluted");
        final String shader;
        Kind(String shader) { this.shader = shader; }
    }

    private static final int MAX_PIXELS = 72_000;
    private static final int MAX_PAYLOAD = MAX_PIXELS * 6 + 1024;
    private static final int MAX_SURFACES_PER_FRAME = 8;
    private static final long INTERVAL = 32;
    private static final long DEADLINE = 2500;
    private static final Map<Activity, WorkspaceGlass> ACTIVE = new WeakHashMap<>();

    private final TermuxActivity activity;
    private final Supplier<View> backdrop;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService codec = Executors.newSingleThreadExecutor();
    private final ArrayList<GlassDrawable> surfaces = new ArrayList<>();
    private final Runnable tick = this::renderNext;
    private WebView renderer;
    private ArrayList<Sample> pending;
    private final ViewTreeObserver.OnScrollChangedListener scroll = this::backdropScrolled;
    private ViewTreeObserver observer;
    private long revision;
    private final ViewTreeObserver.OnPreDrawListener liveScene = this::beforeWorkspaceDraw;
    private ViewTreeObserver liveObserver;
    private WorkspaceLiveGlass.Scene liveBackdrop;
    private boolean liveRefreshPending;

    private boolean beforeWorkspaceDraw() {
        if (closed || paused) return true;
        View source = backdrop.get();
        if (source != captureSource || owner != activity.getCurrentSession()) syncOwner();
        boolean moved = updateScrollPosition();
        if (source != null && (moved || source.isDirty())) requestRender();
        return true;
    }

    private void invalidateLiveLayers() {
        for (int i = surfaces.size() - 1; i >= 0; i--) {
            GlassDrawable layer = surfaces.get(i);
            if (layer.current()) layer.invalidateSelf();
            else layer.unregisterLive();
        }
    }
    private int scrollY;
    private View captureSource;
    private Bitmap frozen;
    private Rect frozenArea;
    private Object owner;
    private long generation, started, rendererStarted;
    private int next;
    private boolean ready, unavailable, paused, closed, capturing;
    private boolean sidebarAction, sidebarPage;

    WorkspaceGlass(TermuxActivity activity, Supplier<View> backdrop) {
        this.activity = activity;
        this.backdrop = backdrop;
        ACTIVE.put(activity, this);
    }

    static WorkspaceGlass find(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) return ACTIVE.get(context);
            Context next = ((ContextWrapper) context).getBaseContext();
            if (next == context) break;
            context = next;
        }
        return null;
    }

    static void fromSidebar(Context context, Runnable action) {
        WorkspaceGlass glass = find(context);
        if (glass == null) {
            action.run();
            return;
        }
        boolean previous = glass.sidebarAction;
        glass.sidebarAction = true;
        try { action.run(); }
        finally { glass.sidebarAction = previous; }
    }

    static Kind menuKind(Context context) {
        WorkspaceGlass glass = find(context);
        if (glass == null) return null;
        if (glass.sidebarAction || glass.sidebarPage) return Kind.FLUTED;
        View decor = glass.activity.getWindow().getDecorView();
        for (GlassDrawable layer : glass.surfaces) {
            if (layer.kind == Kind.FLUTED && layer.current() && layer.target.isShown() && layer.target.hasWindowFocus()
                && (layer.target.getRootView() != decor || "project-files-screen".equals(layer.target.getTag())))
                return Kind.FLUTED;
        }
        return null;
    }

    static Drawable background(View view, Drawable fallback, Kind kind, float radiusDp) {
        WorkspaceGlass glass = find(view.getContext());
        return kind != null && glass != null ? new GlassDrawable(glass, view, fallback, kind, radiusDp) : fallback;
    }

    static void surface(View view, Kind kind, float radiusDp) {
        Drawable old = view.getBackground();
        if (old instanceof GlassDrawable) {
            GlassDrawable current = (GlassDrawable) old;
            if (current.kind == kind && current.radiusDp == radiusDp) return;
            old = current.fallback;
        }
        Drawable replacement = background(view, old, kind, radiusDp);
        view.setBackground(replacement);
        if (replacement instanceof GlassDrawable && old != null) old.setCallback((GlassDrawable) replacement);
    }

    static void window(Window window, Kind kind, float radiusDp) {
        if (window == null || kind == null
            || (window.getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) != 0) return;
        View decor = window.getDecorView();
        Drawable old = decor.getBackground();
        if (old instanceof GlassDrawable) {
            GlassDrawable current = (GlassDrawable) old;
            if (current.kind == kind && current.radiusDp == radiusDp) return;
            old = current.fallback;
        }
        Drawable replacement = background(decor, old, kind, radiusDp);
        if (replacement == old) return;
        window.setBackgroundDrawable(replacement);
        if (old != null) old.setCallback((GlassDrawable) replacement);
    }

    static boolean hasSurface(View view) {
        return view.getBackground() instanceof GlassDrawable;
    }

    void navigate(boolean wasTerminal, boolean isTerminal) {
        if (wasTerminal != isTerminal) invalidateFrames();
        if (isTerminal) {
            sidebarPage = false;
            frozen = null;
            frozenArea = null;
        } else if (wasTerminal) {
            sidebarPage = sidebarAction;
            if (sidebarPage && !secure()) {
                syncOwner();
                View source = backdrop.get();
                if (source != null && source.isShown() && source.getWidth() > 0 && source.getHeight() > 0) {
                    Rect area = location(source);
                    frozen = capture(source, area);
                    frozenArea = area;
                }
            }
        }
        schedule(0);
    }

    static void invalidateHistory(Context context) {
        WorkspaceGlass glass = find(context);
        if (glass == null || glass.closed) return;
        glass.invalidateScene();
        glass.schedule(0);
    }

    static void refresh(Context context) {
        WorkspaceGlass glass = find(context);
        if (glass != null) glass.requestRender();
    }

    void synchronizeBackdrop() {
        if (!paused && !closed) {
            syncOwner();
            schedule(0);
        }
    }

    void pause(boolean value) {
        paused = value;
        if (renderer != null) {
            if (value) renderer.onPause(); else renderer.onResume();
        }
        if (value) {
            ui.removeCallbacks(tick);
            if (sidebarPage && owner == activity.getCurrentSession() && !secure()) invalidateFrames();
            else invalidateScene();
        } else {
            if (Build.VERSION.SDK_INT >= 33) invalidateLiveLayers();
            // Recover from a previous renderer failure upon the next foreground visit.
            unavailable = false;
            syncOwner();
            schedule(0);
        }
    }

    void close() {
        if (closed) return;
        closed = true;
        if (ACTIVE.get(activity) == this) ACTIVE.remove(activity);
        ui.removeCallbacksAndMessages(null);
        invalidateScene();
        if (observer != null && observer.isAlive()) {
            observer.removeOnScrollChangedListener(scroll);
            observer.removeOnPreDrawListener(liveScene);
        }
        if (liveObserver != null && liveObserver.isAlive()) liveObserver.removeOnPreDrawListener(liveScene);
        if (Build.VERSION.SDK_INT >= 33) {
            for (GlassDrawable layer : new ArrayList<>(surfaces)) layer.unregisterLive();
        }
        surfaces.clear();
        codec.shutdown();
        removeRenderer();
    }

    private void invalidateScene() {
        frozen = null;
        frozenArea = null;
        invalidateFrames();
    }

    private void invalidateFrames() {
        liveBackdrop = null;
        liveRefreshPending = false;
        generation++;
        pending = null;
        for (GlassDrawable drawable : surfaces) drawable.clear();
    }

    private void syncOwner() {
        Object currentOwner = activity.getCurrentSession();
        View currentSource = backdrop.get();
        if (owner == currentOwner && (sidebarPage || captureSource == currentSource)) return;
        invalidateScene();
        owner = currentOwner;
        captureSource = currentSource;
        scrollY = scrollPosition(currentSource);
    }

    private boolean secure() {
        return (activity.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) != 0;
    }

    private void schedule(long delay) {
        if (Build.VERSION.SDK_INT >= 33) return;
        ui.removeCallbacks(tick);
        if (!paused && !closed && !unavailable && !surfaces.isEmpty()) ui.postDelayed(tick, delay);
    }

    void requestRender() {
        if (closed || paused || unavailable) return;
        if (Build.VERSION.SDK_INT >= 33) {
            if (capturing || liveRefreshPending || surfaces.isEmpty()) return;
            liveRefreshPending = true;
            if (liveBackdrop != null) liveBackdrop.invalidate();
            invalidateLiveLayers();
            return;
        }
        revision++;
        if (pending == null) schedule(0);
    }

    private static int scrollPosition(View source) {
        if (source instanceof TerminalView) return ((TerminalView) source).getTopRow();
        return source == null ? 0 : source.getScrollY();
    }

    private void backdropScrolled() {
        if (updateScrollPosition()) requestRender();
    }

    private boolean updateScrollPosition() {
        int position = scrollPosition(backdrop.get());
        if (position == scrollY) return false;
        scrollY = position;
        for (GlassDrawable layer : surfaces) {
            if (layer.frame != null && !layer.nearFrameScroll()) layer.invalidateSelf();
        }
        return true;
    }

    private void register(GlassDrawable layer) {
        if (!layer.registered && !closed && !unavailable) {
            layer.registered = true;
            surfaces.add(layer);
            if (Build.VERSION.SDK_INT >= 33) {
                if (liveObserver == null || !liveObserver.isAlive()) {
                    liveObserver = activity.getWindow().getDecorView().getViewTreeObserver();
                    liveObserver.addOnPreDrawListener(liveScene);
                }
                layer.target.addOnAttachStateChangeListener(layer);
                layer.geometryObserver = layer.target.getViewTreeObserver();
                layer.geometryObserver.addOnPreDrawListener(layer);
            } else requestRender();
        }
    }

    private void renderNext() {
        if (closed || paused || unavailable) return;
        syncOwner();
        if (updateScrollPosition()) revision++;
        for (int i = surfaces.size()-1; i >= 0; i--) {
            GlassDrawable layer = surfaces.get(i);
            if (layer.current()) continue;
            layer.registered = false;
            layer.clear();
            surfaces.remove(i);
        }
        if (secure()) {
            invalidateScene();
            return;
        }
        if (pending != null) {
            if (SystemClock.uptimeMillis() - started > DEADLINE) disable();
            else schedule(INTERVAL);
            return;
        }
        if (surfaces.isEmpty()) return;
        if (renderer == null) createRenderer();
        if (!ready) {
            if (renderer != null && SystemClock.uptimeMillis() - rendererStarted > DEADLINE) disable();
            else schedule(INTERVAL);
            return;
        }

        View source = backdrop.get();
        boolean live = source != null && source.isShown();
        ArrayList<Sample> batch = chooseSurfaces(live);
        if (batch.isEmpty()) return;
        Rect area = new Rect();
        double pixels = 0;
        for (Sample sample : batch) {
            area.union(sample.area);
            pixels += (double) sample.area.width() * sample.area.height();
        }
        Bitmap input = capture(source, area);
        if (input == null) {
            schedule(225);
            return;
        }
        float scale = Math.min((float) input.getWidth() / area.width(), (float) Math.sqrt((MAX_PIXELS - 1024) / pixels));
        pending = batch;
        started = SystemClock.uptimeMillis();
        long request = ++generation;
        long sampledRevision = revision;
        int sampledScroll = scrollPosition(source);
        codec.execute(() -> {
            String frames;
            try {
                frames = encode(input, area, batch, scale);
            } catch (RuntimeException failure) {
                frames = null;
            } finally {
                input.recycle();
            }
            String arguments = frames;
            ui.post(() -> {
                if (!owns(request)) return;
                if (arguments == null) {
                    disable();
                    return;
                }
                renderer.evaluateJavascript("renderGlassFrames(" + arguments + ")", raw -> {
                    if (!owns(request)) return;
                    codec.execute(() -> {
                        ArrayList<Bitmap> images = decode(raw, batch);
                        ui.post(() -> finish(batch, request, images, sampledScroll, sampledRevision));
                    });
                });
            });
        });
        schedule(INTERVAL);
    }

    private ArrayList<Sample> chooseSurfaces(boolean live) {
        ArrayList<Sample> batch = new ArrayList<>();
        View decor = activity.getWindow().getDecorView();
        // Refresh the newest visible window and the moved/resized surfaces first.
        for (int i = surfaces.size() - 1; i >= 0 && batch.size() < MAX_SURFACES_PER_FRAME / 2; i--) {
            GlassDrawable layer = surfaces.get(i);
            if (!layer.target.isShown()) continue;
            Rect area = layer.screenArea();
            if (!area.isEmpty() && (!area.equals(layer.frameArea) || (live && layer.frameRevision != revision && layer.target.getRootView() != decor))) {
                batch.add(new Sample(layer, area));
            }
        }
        for (int offset = 0; offset < surfaces.size() && batch.size() < MAX_SURFACES_PER_FRAME; offset++) {
            int index = (next + offset) % surfaces.size();
            GlassDrawable layer = surfaces.get(index);
            if (!layer.target.isShown() || batch.stream().anyMatch(sample -> sample.layer == layer)) continue;
            Rect area = layer.screenArea();
            if (!area.isEmpty() && ((live && layer.frameRevision != revision) || !area.equals(layer.frameArea))) batch.add(new Sample(layer, area));
            if (batch.size() == MAX_SURFACES_PER_FRAME) {
                next = (index + 1) % surfaces.size();
                break;
            }
        }
        return batch;
    }

    private static final class Sample {
        final GlassDrawable layer;
        final Rect area;
        final float density;
        int width, height;

        Sample(GlassDrawable layer, Rect area) {
            this.layer = layer;
            this.area = area;
            density = layer.target.getResources().getDisplayMetrics().density;
        }
    }

    private static Rect location(View view) {
        int[] screen = new int[2];
        view.getLocationOnScreen(screen);
        return new Rect(screen[0], screen[1], screen[0]+view.getWidth(), screen[1]+view.getHeight());
    }

    private Bitmap capture(View view, Rect area) {
        if (area.isEmpty()) return null;
        float scale = Math.min(1f, (float) Math.sqrt((double) MAX_PIXELS / area.width() / area.height()));
        Bitmap image = Bitmap.createBitmap(Math.max(1, (int) (area.width()*scale)),
            Math.max(1, (int) (area.height()*scale)), Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas = new Canvas(image);
            canvas.drawColor(WorkspaceDialogs.BG);
            canvas.scale((float) image.getWidth()/area.width(), (float) image.getHeight()/area.height());
            canvas.translate(-area.left, -area.top);
            capturing = true;
            if (view != null && view.isShown()) {
                Rect source = location(view);
                canvas.clipRect(source);
                canvas.translate(source.left - view.getScrollX(), source.top - view.getScrollY());
                view.draw(canvas);
            } else if (frozen != null) {
                canvas.drawBitmap(frozen, null, frozenArea, new Paint(Paint.FILTER_BITMAP_FLAG));
            }
            return image;
        } catch (RuntimeException unavailableFrame) {
            image.recycle();
            return null;
        } finally {
            capturing = false;
        }
    }

    private static String encode(Bitmap input, Rect area, ArrayList<Sample> batch, float scale) {
        JSONArray frames = new JSONArray();
        int budget = MAX_PIXELS;
        for (Sample sample : batch) {
            sample.width = Math.max(1, (int) (sample.area.width() * scale));
            sample.height = Math.max(1, (int) (sample.area.height() * scale));
            budget -= sample.width * sample.height;
            if (budget < 0) return null;
            float sx = (float) input.getWidth() / area.width();
            float sy = (float) input.getHeight() / area.height();
            RectF crop = new RectF((sample.area.left - area.left) * sx, (sample.area.top - area.top) * sy,
                (sample.area.right - area.left) * sx, (sample.area.bottom - area.top) * sy);
            int[] colors = new int[sample.width * sample.height];
            Bitmap image = Bitmap.createBitmap(sample.width, sample.height, Bitmap.Config.ARGB_8888);
            try {
                Canvas canvas = new Canvas(image);
                canvas.scale(sample.width / crop.width(), sample.height / crop.height());
                canvas.translate(-crop.left, -crop.top);
                canvas.drawBitmap(input, 0, 0, new Paint(Paint.FILTER_BITMAP_FLAG));
                image.getPixels(colors, 0, sample.width, 0, 0, sample.width, sample.height);
            } finally {
                image.recycle();
            }
            byte[] argb = new byte[colors.length * 4];
            for (int i = 0; i < colors.length; i++) {
                int color = colors[i], offset = i * 4;
                argb[offset] = (byte) (color >>> 24);
                argb[offset + 1] = (byte) (color >>> 16);
                argb[offset + 2] = (byte) (color >>> 8);
                argb[offset + 3] = (byte) color;
            }
            float density = sample.density * sample.width / sample.area.width();
            JSONArray args = new JSONArray();
            args.put(Base64.encodeToString(argb, Base64.NO_WRAP | Base64.URL_SAFE));
            args.put(sample.width).put(sample.height);
            try {
                args.put(sample.layer.radiusDp * density).put(density);
            } catch (org.json.JSONException invalidGeometry) {
                return null;
            }
            frames.put(args.put(sample.layer.kind.shader));
        }
        return frames.toString();
    }

    private void createRenderer() {
        if (!(activity.getWindow().getDecorView() instanceof FrameLayout)) {
            disable();
            return;
        }
        try {
            WebView web = new WebView(activity);
            renderer = web;
            rendererStarted = SystemClock.uptimeMillis();
            web.setBackgroundColor(Color.TRANSPARENT);
            web.setAlpha(.01f);
            web.setFocusable(false);
            web.setClickable(false);
            web.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            web.getSettings().setJavaScriptEnabled(true);
            web.getSettings().setBlockNetworkLoads(true);
            web.getSettings().setAllowFileAccess(false);
            web.getSettings().setAllowContentAccess(false);
            web.getSettings().setDomStorageEnabled(false);
            web.getSettings().setCacheMode(android.webkit.WebSettings.LOAD_NO_CACHE);
            web.setWebViewClient(new WebViewClient() {
                @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) { return true; }
                @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                    String scheme = request.getUrl().getScheme();
                    if ("data".equals(scheme) || "about".equals(scheme)) return null;
                    return new WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", java.util.Collections.emptyMap(),
                        new ByteArrayInputStream(new byte[0]));
                }
                @Override public void onPageFinished(WebView view, String url) {
                    if (view != renderer || closed) return;
                    view.evaluateJavascript("prepareGlass()", result -> {
                        if (view != renderer || closed) return;
                        if ("\"ready\"".equals(result)) {
                            ready = true;
                            schedule(0);
                        } else disable();
                    });
                }
                @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                    if (view == renderer) disable();
                    return true;
                }
            });
            FrameLayout host = (FrameLayout) activity.getWindow().getDecorView();
            if (observer == null || !observer.isAlive()) {
                observer = host.getViewTreeObserver();
                observer.addOnScrollChangedListener(scroll);
                observer.addOnPreDrawListener(liveScene);
            }
            host.addView(web, 0, new FrameLayout.LayoutParams(1, 1, Gravity.TOP|Gravity.START));
            try (InputStream input = activity.getAssets().open("workspace-glass.html")) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                for (int count; (count=input.read(buffer)) != -1;) bytes.write(buffer,0,count);
                web.loadDataWithBaseURL(null, new String(bytes.toByteArray(), StandardCharsets.UTF_8), "text/html", "UTF-8", null);
            }
        } catch (IOException | RuntimeException failure) {
            disable();
        }
    }

    private void removeRenderer() {
        WebView web = renderer;
        renderer = null;
        ready = false;
        if (web == null) return;
        if (web.getParent() instanceof ViewGroup) ((ViewGroup) web.getParent()).removeView(web);
        web.destroy();
    }

    private void disable() {
        unavailable = true;
        ui.removeCallbacks(tick);
        invalidateScene();
        removeRenderer();
    }

    private boolean owns(long request) {
        if (closed || paused || unavailable || renderer == null || pending == null || request != generation) return false;
        if (owner == activity.getCurrentSession() && !secure()
            && (sidebarPage || captureSource == backdrop.get())) return true;
        invalidateScene();
        schedule(0);
        return false;
    }

    private static ArrayList<Bitmap> decode(String raw, ArrayList<Sample> batch) {
        ArrayList<Bitmap> frames = new ArrayList<>();
        try {
            if (raw == null || raw.length() > MAX_PAYLOAD) return frames;
            JSONArray values = new JSONArray(raw);
            if (values.length() != batch.size()) return frames;
            for (int i = 0; i < batch.size(); i++) {
                Sample sample = batch.get(i);
                byte[] rgba = Base64.decode(values.getString(i), Base64.NO_WRAP | Base64.URL_SAFE);
                if (rgba.length != sample.width * sample.height * 4) break;
                int[] colors = new int[rgba.length / 4];
                for (int j = 0; j < colors.length; j++) {
                    int offset = j * 4;
                    colors[j] = (rgba[offset + 3] & 255) << 24 | (rgba[offset] & 255) << 16
                        | (rgba[offset + 1] & 255) << 8 | rgba[offset + 2] & 255;
                }
                frames.add(Bitmap.createBitmap(colors, sample.width, sample.height, Bitmap.Config.ARGB_8888));
            }
        } catch (Exception invalidResult) {
            // Return the valid prefix for disposal if any frame was malformed.
        }
        return frames;
    }

    private void finish(ArrayList<Sample> batch, long request, ArrayList<Bitmap> images, int sampledScroll, long sampledRevision) {
        boolean valid = owns(request);
        if (!valid || images.size() != batch.size()) {
            for (Bitmap image : images) image.recycle();
            if (valid) disable();
            return;
        }
        pending = null;
        for (int i = 0; i < batch.size(); i++) {
            Sample sample = batch.get(i);
            GlassDrawable layer = sample.layer;
            Bitmap image = images.get(i);
            if (!layer.current() || !layer.target.isShown()) {
                image.recycle();
                continue;
            }
            layer.frameArea = sample.area;
            layer.frame = image;
            layer.frameSource = captureSource;
            layer.frameOwner = owner;
            layer.frameScrollY = sampledScroll;
            layer.frameRevision = sampledRevision;
            layer.invalidateSelf();
        }
        // Drain any layers outside this batch. The next tick stops when all match.
        schedule(0);
    }

    private static final class GlassDrawable extends Drawable implements Drawable.Callback, View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener {
        private final WorkspaceGlass engine;
        private final View target;
        private final Drawable fallback;
        private final Kind kind;
        private final float radiusDp;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Paint base = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rim = new RectF();
        private final Path neutralShape = new Path();
        private final float density;
        private Shader edge;
        private float radius;
        private Rect observedArea;
        private Bitmap frame;
        private Rect frameArea;
        private View frameSource;
        private Object frameOwner;
        private int frameScrollY;
        private long frameRevision;
        private boolean registered;
        private WorkspaceLiveGlass live;
        private boolean shaderFailed;
        private ViewTreeObserver geometryObserver;
        private final int[] screenPosition = new int[2];
        private final Rect liveArea = new Rect();

        private boolean updateArea() {
            target.getLocationOnScreen(screenPosition);
            Rect bounds = getBounds();
            int left = screenPosition[0] + bounds.left;
            int top = screenPosition[1] + bounds.top;
            int right = left + bounds.width(), bottom = top + bounds.height();
            boolean changed = liveArea.left != left || liveArea.top != top
                || liveArea.right != right || liveArea.bottom != bottom;
            liveArea.set(left, top, right, bottom);
            return changed;
        }

        Rect screenArea() {
            updateArea();
            return new Rect(liveArea);
        }

        @Override public boolean onPreDraw() {
            if (!current()) unregisterLive();
            else if (updateArea()) invalidateSelf();
            return true;
        }

        @Override public void onViewAttachedToWindow(View v) {}
        @Override public void onViewDetachedFromWindow(View v) { unregisterLive(); }

        void unregisterLive() {
            if (geometryObserver != null && geometryObserver.isAlive())
                geometryObserver.removeOnPreDrawListener(this);
            geometryObserver = null;
            target.removeOnAttachStateChangeListener(this);
            engine.surfaces.remove(this);
            if (engine.surfaces.isEmpty()) {
                if (engine.liveObserver != null && engine.liveObserver.isAlive())
                    engine.liveObserver.removeOnPreDrawListener(engine.liveScene);
                engine.liveObserver = null;
                engine.liveBackdrop = null;
                engine.liveRefreshPending = false;
            }
            registered = false;
            live = null;
        }

        GlassDrawable(WorkspaceGlass engine, View target, Drawable fallback, Kind kind, float radiusDp) {
            this.engine = engine;
            this.target = target;
            this.fallback = fallback;
            this.kind = kind;
            this.radiusDp = radiusDp;
            density = target.getResources().getDisplayMetrics().density;
            if (fallback != null) fallback.setCallback(this);
        }

        boolean current() {
            if (!target.isAttachedToWindow()) return false;
            Drawable.Callback callback = getCallback();
            while (callback instanceof Drawable) callback = ((Drawable) callback).getCallback();
            return callback == target;
        }

        void clear() {
            if (Build.VERSION.SDK_INT >= 33) {
                live = null;
                invalidateSelf();
            }
            if (frame == null) return;
            frame = null;
            frameArea = null;
            frameSource = null;
            frameOwner = null;
            invalidateSelf();
        }

        boolean nearFrameScroll() {
            if (engine.sidebarPage) return true;
            int limit = frameSource instanceof TerminalView ? 1 : Math.round(12 * density);
            return Math.abs((long) scrollPosition(frameSource) - frameScrollY) <= limit;
        }

        @Override public void draw(Canvas canvas) {
            if (engine.capturing) return;
            if (Build.VERSION.SDK_INT >= 33) {
                if (engine.closed || engine.paused || engine.secure()) {
                    if (fallback != null) fallback.draw(canvas);
                    return;
                }
                if (canvas.isHardwareAccelerated() && !shaderFailed) {
                    engine.syncOwner();
                    if (current()) engine.register(this);
                    updateArea();
                    engine.capturing = true;
                    try {
                        if (live == null) live = new WorkspaceLiveGlass();
                        if (engine.liveBackdrop == null) engine.liveBackdrop = new WorkspaceLiveGlass.Scene();
                        engine.liveRefreshPending = false;
                        View source = engine.backdrop.get();
                        if (live.draw(canvas, getBounds(), liveArea, source == target ? null : source,
                            engine.frozen, engine.frozenArea, kind, radiusDp, density, paint.getAlpha(), engine.liveBackdrop)) return;
                    } catch (RuntimeException unsupportedShader) {
                        shaderFailed = true;
                    } finally {
                        engine.capturing = false;
                    }
                }
                drawBase(canvas);
                return;
            }
            if (canvas.isHardwareAccelerated() && current() && target.isShown()) {
                engine.register(this);
                Rect area = screenArea();
                if (!area.equals(observedArea)) {
                    observedArea = area;
                    engine.requestRender();
                }
            }
            if (engine.unavailable || engine.paused || engine.secure()) {
                if (fallback != null) fallback.draw(canvas);
            } else if (frame != null && frameOwner == engine.activity.getCurrentSession()
                && (engine.sidebarPage || frameSource == engine.backdrop.get()) && nearFrameScroll()
                && screenArea().equals(frameArea)) {
                // Never stretch a frame captured for another position or size.
                canvas.drawBitmap(frame, null, getBounds(), paint);
            } else {
                drawBase(canvas);
            }
        }

        private void drawBase(Canvas canvas) {
            if (rim.isEmpty()) return;
            base.setStyle(Paint.Style.FILL);
            base.setColor(0xe523272b);
            base.setAlpha(229 * paint.getAlpha() / 255);
            canvas.drawRoundRect(rim, radius, radius, base);
            if (kind == Kind.FLUTED) {
                canvas.save();
                canvas.clipPath(neutralShape);
                base.setColor(0x108d9aab);
                base.setAlpha(16 * paint.getAlpha() / 255);
                base.setStrokeWidth(Math.max(1, density));
                for (float x = getBounds().left; x < rim.right; x += 18 * density) {
                    canvas.drawLine(x, rim.top, x, rim.bottom, base);
                }
                canvas.restore();
            }
            base.setStyle(Paint.Style.STROKE);
            base.setStrokeWidth(Math.max(1, density));
            base.setShader(edge);
            base.setAlpha(paint.getAlpha());
            canvas.drawRoundRect(rim, radius, radius, base);
            base.setShader(null);
        }

        @Override protected void onBoundsChange(Rect bounds) {
            float inset = Math.min(3 * density, Math.min(bounds.width(), bounds.height()) * .14f);
            rim.set(bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset);
            radius = Math.min(radiusDp * density, Math.min(rim.width(), rim.height()) * .5f);
            neutralShape.rewind();
            if (!rim.isEmpty()) {
                neutralShape.addRoundRect(rim, radius, radius, Path.Direction.CW);
                edge = new LinearGradient(rim.left, rim.top, rim.right, rim.bottom,
                    new int[]{0x668d9aab, 0x18262b30, 0x557c8a9b}, null, Shader.TileMode.CLAMP);
            }
            if (fallback != null) fallback.setBounds(bounds);
        }

        @Override public boolean isStateful() { return fallback != null && fallback.isStateful(); }
        @Override protected boolean onStateChange(int[] state) { return fallback != null && fallback.setState(state); }
        @Override public boolean getPadding(Rect out) { return fallback != null && fallback.getPadding(out); }
        @Override public void getOutline(Outline outline) { if (fallback != null) fallback.getOutline(outline); }
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); if (fallback != null) fallback.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); if (fallback != null) fallback.setColorFilter(filter); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        @Override public void invalidateDrawable(Drawable who) { invalidateSelf(); }
        @Override public void scheduleDrawable(Drawable who, Runnable action, long when) { scheduleSelf(action, when); }
        @Override public void unscheduleDrawable(Drawable who, Runnable action) { unscheduleSelf(action); }
    }
}
