package com.termux.app.workspace;

import android.app.AlertDialog;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;

import com.termux.R;
import com.termux.app.TermuxActivity;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.lang.reflect.Method;
import java.util.ArrayList;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
public class WorkspaceGlassTest {
    private TermuxActivity activity;
    private WorkspaceGlass glass;

    @Before public void setup() {
        activity = Robolectric.buildActivity(TermuxActivity.class).get();
        activity.setTheme(R.style.Theme_Termux_Black);
        glass = new WorkspaceGlass(activity, () -> null);
    }

    @After public void close() {
        glass.close();
    }

    @Test public void multilineResizeKeepsCurrentFrameUntilHistoryChanges() {
        View input = new View(activity);
        input.setBackground(new ColorDrawable(0xff232426));
        WorkspaceGlass.surface(input, WorkspaceGlass.Kind.LIQUID, 28);
        Drawable surface = input.getBackground();
        surface.setBounds(0, 0, 240, 56);
        Bitmap frame = Bitmap.createBitmap(120, 28, Bitmap.Config.ARGB_8888);
        ReflectionHelpers.setField(surface, "frame", frame);
        ReflectionHelpers.setField(surface, "frameArea", new Rect(0, 0, 240, 56));
        ArrayList<Drawable> surfaces = ReflectionHelpers.getField(glass, "surfaces");
        surfaces.add(surface);

        surface.setBounds(0, 0, 240, 92);
        WorkspaceGlass.surface(input, WorkspaceGlass.Kind.LIQUID, 28);
        assertSame(surface, input.getBackground());
        assertSame(frame, ReflectionHelpers.getField(surface, "frame"));

        WorkspaceGlass.invalidateHistory(activity);
        assertNull(ReflectionHelpers.getField(surface, "frame"));
    }

    @Test public void scrollingHidesFramesFromAFormerViewport() throws Exception {
        View source = new View(activity);
        View panel = new View(activity);
        WorkspaceGlass.surface(panel, WorkspaceGlass.Kind.FLUTED, 22);
        Drawable surface = panel.getBackground();
        ReflectionHelpers.setField(surface, "frameSource", source);
        ReflectionHelpers.setField(surface, "frameScrollY", 0);
        Method nearFrame = surface.getClass().getDeclaredMethod("nearFrameScroll");
        nearFrame.setAccessible(true);
        assertEquals(true, nearFrame.invoke(surface));
        source.scrollTo(0, 1000);
        assertEquals(false, nearFrame.invoke(surface));
        ReflectionHelpers.setField(surface, "frameScrollY", 1000);
        assertEquals(true, nearFrame.invoke(surface));
    }

    @Test public void unchangedLegacyLayersDropOutOfTheRenderQueue() throws Exception {
        View panel = new View(activity) {
            @Override public boolean isShown() { return true; }
        };
        panel.layout(0, 0, 120, 32);
        WorkspaceGlass.surface(panel, WorkspaceGlass.Kind.LIQUID, 16);
        Drawable surface = panel.getBackground();
        // View.draw sets the background bounds before registering it for capture.
        surface.setBounds(4, 2, 116, 30);
        ArrayList<Drawable> surfaces = ReflectionHelpers.getField(glass, "surfaces");
        surfaces.add(surface);
        Method choose = WorkspaceGlass.class.getDeclaredMethod("chooseSurfaces", boolean.class);
        choose.setAccessible(true);
        assertEquals(1, ((ArrayList<?>) choose.invoke(glass, true)).size());
        int[] location = new int[2];
        panel.getLocationOnScreen(location);
        ReflectionHelpers.setField(surface, "frameArea", new Rect(location[0]+4, location[1]+2, location[0]+116, location[1]+30));
        assertTrue(((ArrayList<?>) choose.invoke(glass, true)).isEmpty());
        ReflectionHelpers.setField(glass, "revision", 1L);
        assertEquals(1, ((ArrayList<?>) choose.invoke(glass, true)).size());
        ReflectionHelpers.setField(surface, "frameRevision", 1L);
        assertTrue(((ArrayList<?>) choose.invoke(glass, true)).isEmpty());
        surface.setBounds(4, 2, 116, 44);
        assertEquals(1, ((ArrayList<?>) choose.invoke(glass, true)).size());
    }

    @Test public void libraryOnShowLayoutKeepsTheGlassWindowBackground() {
        AlertDialog dialog = WorkspaceDialogs.builder(activity).glass(WorkspaceGlass.Kind.LIQUID)
            .setTitle("Notes").create();
        WorkspaceDialogs.centerLibrary(dialog);
        dialog.setOnShowListener(ignored -> WorkspaceDialogs.centerLibrary(dialog));
        dialog.show();
        try {
            View decor = dialog.getWindow().getDecorView();
            // Some Robolectric window configurations do not dispatch decor attachment.
            WorkspaceGlass.window(dialog.getWindow(), WorkspaceGlass.Kind.LIQUID, 20);
            Drawable surface = decor.getBackground();
            assertTrue(WorkspaceGlass.hasSurface(decor));
            WorkspaceDialogs.centerLibrary(dialog);
            assertSame(surface, decor.getBackground());
        } finally {
            dialog.dismiss();
        }
    }
}
