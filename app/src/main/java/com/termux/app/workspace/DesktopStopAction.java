package com.termux.app.workspace;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;
/** Presentation only; stop acknowledgement and process ownership remain with WorkspaceDesktop. */
final class DesktopStopAction {
    private final TextView row;
    private final Drawable idleIcon;
    private boolean pending;
    private Drawable spinner;
    DesktopStopAction(TextView row){this.row=row;idleIcon=row.getCompoundDrawables()[0];row.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){public void onViewAttachedToWindow(View v){animate(pending);}public void onViewDetachedFromWindow(View v){animate(false);}});}
    void update(boolean waiting,boolean present,boolean allowed,int owners){
        row.setVisibility(waiting||present?View.VISIBLE:View.GONE);row.setEnabled(!waiting&&allowed);row.setAlpha(1);
        row.setTextColor(waiting?WorkspaceDialogs.MUTED:WorkspaceDialogs.TEXT);
        row.setText(waiting?t("Остановка рабочего стола…","Stopping desktop…"):t("Остановить рабочий стол","Stop desktop")+(owners>1?"\n"+t("Общий рабочий стол · сессий: ","Shared desktop · sessions: ")+owners+"\n"+t("Остановка недоступна: есть другие владельцы","Cannot stop while other sessions use it"):""));
        if (waiting != pending) {
            animate(false);
            if (waiting && spinner == null) {
                spinner = new ProgressBar(row.getContext(), null, android.R.attr.progressBarStyleSmall)
                    .getIndeterminateDrawable().mutate();
                spinner.setTint(WorkspaceDialogs.MUTED);
                int size = WorkspaceDialogs.dp(row.getContext(), 24);
                spinner.setBounds(0, 0, size, size);
            }
            row.setCompoundDrawables(waiting ? spinner : idleIcon, null, null, null);
        }
        pending=waiting;animate(waiting&&row.isAttachedToWindow());
    }
    private void animate(boolean value){if(spinner instanceof Animatable){if(value&&android.animation.ValueAnimator.areAnimatorsEnabled()){if(!((Animatable)spinner).isRunning())((Animatable)spinner).start();}else((Animatable)spinner).stop();}}
    private String t(String ru,String en){return AgentInstructionsUi.tr(row.getContext(),ru,en);}
}
