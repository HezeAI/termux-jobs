package com.termux.app.workspace;

import android.app.Activity;
import android.view.View;
import android.widget.ScrollView;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
public class AgentReasoningDetailsScrollTest {
    @Test public void wrapsShortTextAndCapsLongText() {
        Activity activity=Robolectric.buildActivity(Activity.class).setup().get();
        ScrollView scroll=AgentChatUi.reasoningDetailsScroll(activity);
        TextView body=new TextView(activity);
        body.setTextIsSelectable(true);
        scroll.addView(body);
        int width=View.MeasureSpec.makeMeasureSpec(400,View.MeasureSpec.EXACTLY);
        int unbounded=View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED);
        body.setText("Short reasoning.");
        scroll.measure(width,unbounded);
        int shortHeight=scroll.getMeasuredHeight();
        body.setText(new String(new char[300]).replace("\0","Long reasoning line.\n"));
        scroll.measure(width,unbounded);
        int cap=Math.max(Math.round(100*activity.getResources().getDisplayMetrics().density),Math.round(activity.getResources().getDisplayMetrics().heightPixels*.55f));
        assertTrue("short text wraps",shortHeight<cap);
        assertEquals("long text is capped",cap,scroll.getMeasuredHeight());
        assertTrue("long content can scroll",body.getMeasuredHeight()>scroll.getMeasuredHeight());
        assertTrue("text remains selectable",body.isTextSelectable());
        int smaller=View.MeasureSpec.makeMeasureSpec(cap/2,View.MeasureSpec.AT_MOST);
        scroll.measure(width,smaller);
        assertTrue("parent's smaller limit is respected",scroll.getMeasuredHeight()<=cap/2);
    }
}
