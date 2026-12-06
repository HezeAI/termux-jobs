package com.termux.app.workspace;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=28,application=android.app.Application.class)
public class WorkspaceIconButtonTest {
    static final class Recording extends Drawable {
        Rect drawn;int tint;
        @Override public void draw(Canvas canvas){drawn=new Rect(getBounds());}
        @Override public void setTint(int color){tint=color;}
        @Override public void setAlpha(int alpha){}
        @Override public void setColorFilter(ColorFilter filter){}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
    @Test public void iconsRemainCenteredAcrossNarrowAndSquareButtons() {
        for(int width:new int[]{44,48,60}) {
            WorkspaceIconButton button=new WorkspaceIconButton(RuntimeEnvironment.application);Recording icon=new Recording();button.setTextColor(Color.CYAN);button.setPadding(13,8,13,8);button.setIcon(icon,22);button.layout(0,0,width,48);
            button.onDraw(new Canvas(Bitmap.createBitmap(width,48,Bitmap.Config.ARGB_8888)));
            assertEquals(new Rect((width-22)/2,13,(width-22)/2+22,35),icon.drawn);assertEquals(0,button.getPaddingLeft());assertEquals("",button.getText().toString());assertEquals(Color.CYAN,icon.tint);
        }
    }
    @Test public void changingButtonColorAlsoTintsItsIcon() {
        WorkspaceIconButton button=new WorkspaceIconButton(RuntimeEnvironment.application);Recording icon=new Recording();button.setIcon(icon,22);button.setTextColor(Color.GREEN);assertEquals(Color.GREEN,icon.tint);
    }
    @Test public void framedIconsKeepOneButtonBackground() throws Exception {
        android.content.Context context = RuntimeEnvironment.application;
        WorkspaceIconButton button = new WorkspaceIconButton(context);
        Drawable background = WorkspaceDialogs.background(context, false);
        button.setBackground(background);
        int resource = com.termux.R.drawable.workspace_server_refresh;
        java.lang.reflect.Field field = WorkspaceIconButton.class.getDeclaredField("icon");
        field.setAccessible(true);
        button.setTile(resource, 22);
        assertTrue(field.get(button) instanceof android.graphics.drawable.LayerDrawable);
        button.setGlyph(resource, 22);
        Drawable glyph = (Drawable) field.get(button);
        assertFalse(glyph instanceof android.graphics.drawable.LayerDrawable);
        assertSame(background, button.getBackground());
        button.setGlyph(resource, 22);
        assertSame(glyph, field.get(button));
    }
    @Test public void activeFileFilterHasSelectionBackgroundAndAccessibleLabel() {
        android.content.Context context=RuntimeEnvironment.application;
        android.content.res.Resources prior=WorkspaceText.resources;String choice=WorkspaceLanguage.choice(context);
        try{for(String language:new String[]{"ru","en"}){
            WorkspaceLanguage.select(context,language);WorkspaceText.resources=WorkspaceLanguage.wrap(context).getResources();
            android.widget.TextView filter=new android.widget.TextView(context);filter.setText("APK");
            WorkspaceFileBrowser.styleFilter(context,filter,true);assertTrue(filter.isSelected());assertEquals(WorkspaceDialogs.ACCENT,filter.getCurrentTextColor());assertEquals(language.equals("ru")?"Фильтр файлов: APK, выбран":"File filter: APK, selected",filter.getContentDescription().toString());assertNotNull(filter.getBackground());
            WorkspaceFileBrowser.styleFilter(context,filter,false);assertFalse(filter.isSelected());assertEquals(WorkspaceDialogs.MUTED,filter.getCurrentTextColor());assertEquals(language.equals("ru")?"Фильтр файлов: APK":"File filter: APK",filter.getContentDescription().toString());
        }}finally{WorkspaceLanguage.select(context,choice);WorkspaceText.resources=prior;}

    }

}
