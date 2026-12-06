package com.termux.app.workspace;

import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.widget.LinearLayout;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import org.junit.Test;
import static org.junit.Assert.*;

/** Inspect the controls produced by the actual three library filter paths. */
public class LibraryAddButtonTest extends AgentSettingsPresentationTest {
 @Test public void allLibraryAddButtonsUseOneBackgroundAndBareContrastingGlyph() throws Exception {
  Field section=WorkspaceController.class.getDeclaredField("librarySection");section.setAccessible(true);
  Field icon=WorkspaceIconButton.class.getDeclaredField("icon");icon.setAccessible(true);
  Method notes=WorkspaceController.class.getDeclaredMethod("libraryFilters",LinearLayout.class,boolean.class);notes.setAccessible(true);
  Method others=WorkspaceController.class.getDeclaredMethod("aliasLibraryFilters",LinearLayout.class);others.setAccessible(true);
  for(int n=0;n<3;n++){
   section.setInt(controller,n);LinearLayout body=new LinearLayout(activity);
   if(n==2)notes.invoke(controller,body,true);else others.invoke(controller,body);
   LinearLayout row=(LinearLayout)body.getChildAt(0);WorkspaceIconButton add=(WorkspaceIconButton)row.getChildAt(row.getChildCount()-1);
   assertNotNull(add.getBackground());Drawable glyph=(Drawable)icon.get(add);assertNotNull(glyph);assertFalse(glyph instanceof LayerDrawable);
   assertEquals(WorkspaceDialogs.BG,add.getCurrentTextColor());assertNotNull(add.getContentDescription());assertTrue(add.isClickable());
   assertEquals(WorkspaceDialogs.dp(activity,48),add.getLayoutParams().width);assertEquals(WorkspaceDialogs.dp(activity,48),add.getLayoutParams().height);
  }
 }
}
