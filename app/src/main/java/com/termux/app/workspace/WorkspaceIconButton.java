package com.termux.app.workspace;

import android.content.Context;
import android.annotation.SuppressLint;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.widget.TextView;
import com.termux.R;

/** Icon-only buttons center the drawable independently of text baselines/padding. */
// Deliberately uses the platform widget: icon drawing/tinting is owned here and
// dimensions come from our explicit layout, without AppCompat text/drawable styling.
@SuppressLint("AppCompatCustomView")
final class WorkspaceIconButton extends TextView {
    private Drawable icon;
    private int iconSize;
    private boolean badge;
    private final android.graphics.Paint badgePaint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    static Drawable tile(Context context, int icon, int color, int background, int outerDp, int innerDp) {
        android.graphics.drawable.GradientDrawable plate = new android.graphics.drawable.GradientDrawable();
        plate.setColor(background);
        plate.setCornerRadius(WorkspaceDialogs.dp(context, 6));
        Drawable glyph = context.getDrawable(icon).mutate();
        glyph.setTint(color);
        android.graphics.drawable.LayerDrawable tile = new android.graphics.drawable.LayerDrawable(new Drawable[]{plate, glyph});
        int inset = WorkspaceDialogs.dp(context, (outerDp - innerDp) / 2);
        tile.setLayerInset(1, inset, inset, inset, inset);
        int size = WorkspaceDialogs.dp(context, outerDp);
        tile.setBounds(0, 0, size, size);
        return tile;
    }
    private static final android.util.SparseIntArray glyphColors = new android.util.SparseIntArray();
    static {
        registerColor(0xff79adff,
            R.drawable.sidebar_phosphor_chat, R.drawable.sidebar_phosphor_download_simple, R.drawable.sidebar_phosphor_arrows_clockwise,
            R.drawable.sidebar_phosphor_info, R.drawable.sidebar_phosphor_translate, R.drawable.sidebar_phosphor_plus_circle,
            R.drawable.sidebar_phosphor_chats, R.drawable.sidebar_phosphor_magnifying_glass, R.drawable.workspace_chat,
            R.drawable.workspace_diag_download, R.drawable.workspace_docs_reload, R.drawable.workspace_language,
            R.drawable.workspace_plus, R.drawable.workspace_search, R.drawable.workspace_server_info,
            R.drawable.workspace_server_refresh, R.drawable.workspace_server_upload, R.drawable.workspace_sessions,
            R.drawable.workspace_select_all, R.drawable.workspace_docs_external);
        registerColor(0xffdfb767,
            R.drawable.sidebar_phosphor_folder_open, R.drawable.sidebar_phosphor_note, R.drawable.sidebar_phosphor_archive,
            R.drawable.workspace_folder, R.drawable.workspace_note, R.drawable.workspace_server_file,
            R.drawable.workspace_move_here, R.drawable.workspace_save);
        registerColor(0xffb4a0ed,
            R.drawable.sidebar_phosphor_book_open_text, R.drawable.sidebar_phosphor_sparkle, R.drawable.sidebar_phosphor_book_open,
            R.drawable.sidebar_phosphor_text_aa, R.drawable.workspace_library, R.drawable.workspace_mcp,
            R.drawable.workspace_compact, R.drawable.workspace_image_frame);
        registerColor(0xff73cdd9,
            R.drawable.sidebar_phosphor_gauge, R.drawable.sidebar_phosphor_globe, R.drawable.sidebar_phosphor_clock_counter_clockwise,
            R.drawable.sidebar_phosphor_code, R.drawable.workspace_commands, R.drawable.workspace_globe,
            R.drawable.workspace_server_cpu, R.drawable.workspace_server_disk, R.drawable.workspace_server_ram,
            R.drawable.workspace_sort);
        registerColor(0xff83d5ad,
            R.drawable.sidebar_phosphor_shield_check, R.drawable.sidebar_phosphor_terminal_window, R.drawable.sidebar_phosphor_broom,
            R.drawable.workspace_terminal, R.drawable.workspace_shield, R.drawable.workspace_environment_ready,
            R.drawable.workspace_interactive_input, R.drawable.workspace_play);
        registerColor(0xffe6b678,
            R.drawable.sidebar_phosphor_squares_four, R.drawable.sidebar_phosphor_package, R.drawable.sidebar_phosphor_bookmark_simple,
            R.drawable.workspace_packages, R.drawable.workspace_star, R.drawable.workspace_edit,
            R.drawable.workspace_apk);
        registerColor(0xff8ebcff,
            R.drawable.sidebar_phosphor_desktop, R.drawable.sidebar_phosphor_app_window, R.drawable.sidebar_phosphor_robot,
            R.drawable.workspace_desktop, R.drawable.workspace_ai_agent, R.drawable.workspace_copy,
            R.drawable.workspace_home);
        registerColor(0xffe39791,
            R.drawable.sidebar_phosphor_stop_circle, R.drawable.sidebar_phosphor_x_circle, R.drawable.sidebar_phosphor_bug,
            R.drawable.workspace_close, R.drawable.workspace_cancel_startup, R.drawable.workspace_delete,
            R.drawable.workspace_attachment_remove);
    }
    private static void registerColor(int color, int... resources) {
        for (int resource : resources) glyphColors.put(resource, color);
    }
    static Drawable menuTile(Context context, int icon, int outerDp, int innerDp) {
        if (icon == 0) return null;
        return tile(context, icon, glyphColors.get(icon, 0xffb8c2c0), 0xff292e30, outerDp, innerDp);
    }
    static Drawable menuGlyph(Context context, int resource, int sizeDp) {
        Drawable glyph = context.getDrawable(resource).mutate();
        glyph.setTint(glyphColors.get(resource, 0xffb8c2c0));
        int size = WorkspaceDialogs.dp(context, sizeDp);
        glyph.setBounds(0, 0, size, size);
        return glyph;
    }
    private int styledResource, styledDp;
    private boolean hasInnerTile;

    void setTile(int resource, int sizeDp) { setMenuIcon(resource, sizeDp, true); }
    void setGlyph(int resource, int sizeDp) { setMenuIcon(resource, sizeDp, false); }

    private void setMenuIcon(int resource, int sizeDp, boolean tile) {
        if (resource == styledResource && sizeDp == styledDp && tile == hasInnerTile) return;
        styledResource = resource;
        styledDp = sizeDp;
        hasInnerTile = tile;
        icon = tile ? menuTile(getContext(), resource, sizeDp, Math.max(1, sizeDp * 2 / 3))
            : menuGlyph(getContext(), resource, sizeDp);
        iconSize = WorkspaceDialogs.dp(getContext(), sizeDp);
        setText("");
        setPadding(0,0,0,0);
        invalidate();
    }
    void setBadge(boolean value){badge=value;invalidate();}
    WorkspaceIconButton(Context context) {super(context);}
    void setIcon(Drawable value,int size){styledResource=0;icon=value;iconSize=size;icon.setTint(getCurrentTextColor());setText("");setPadding(0,0,0,0);invalidate();}
    @Override public void setTextColor(int color){super.setTextColor(color);if(icon!=null&&styledResource==0){icon.setTint(color);invalidate();}}
    @Override protected void onDraw(Canvas canvas){
        if(icon==null){super.onDraw(canvas);return;}
        int size=Math.min(iconSize,Math.min(getWidth(),getHeight()));int x=(getWidth()-size)/2,y=(getHeight()-size)/2;
        icon.setBounds(x,y,x+size,y+size);icon.draw(canvas);
        if(badge){badgePaint.setColor(WorkspaceDialogs.ACCENT);float d=getResources().getDisplayMetrics().density;canvas.drawCircle(getWidth()-10*d,10*d,3*d,badgePaint);}
    }
}
