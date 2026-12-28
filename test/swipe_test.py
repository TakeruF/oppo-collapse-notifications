"""Regression tests for passive wakeups. All times are synthetic, not measurements."""
from pathlib import Path
import tempfile, subprocess, sys
base=Path(__file__).with_name('latency_test.py').read_text()
exec(base.split('tests["local/shadefold/Sim"]')[0],globals())
tests["local/shadefold/Sim"]="""
    static void run(int hint, int windowMs, int eventDelay, boolean cancel) {
        var h=new FoldService();
        var w=new android.view.accessibility.AccessibilityWindowInfo();
        FoldService.w=w;
        w.focused=false;w.strip=true;
        var a=new android.view.accessibility.AccessibilityNodeInfo();
        a.visible=false;a.canStage=true;
        var ev=new android.view.accessibility.AccessibilityEvent();
        h.onServiceConnected();
        android.os.Handler.advance(500);
        long start=android.os.Handler.now;
        if(hint==1) {
            ev.type=1;ev.change=32;h.onAccessibilityEvent(ev);
        } else if (hint==2) {
            h.dump(null,new java.io.PrintWriter(new java.io.StringWriter()),
                  new String[]{"sf-panel-start",Long.toString(System.currentTimeMillis())});
        }
        android.os.Handler.advance(windowMs);
        if(cancel){
            android.os.Handler.advance(500);
            if (a.calls!=0)throw new AssertionError("cancel");
            w.root.children.add(a);w.strip=false;w.focused=true;w.full=true;
            w.transition=android.os.Handler.now;android.os.Handler.advance(500);
            if (a.calls!=0)throw new AssertionError("stale probe");
        } else {
            w.strip=false;w.focused=true;w.full=true;w.transition=android.os.Handler.now;
            w.root.children.add(a);
            android.os.Handler.advance(eventDelay);
            ev.type=6;h.onAccessibilityEvent(ev);
            android.os.Handler.advance(40);
            long delay=a.acted-start-windowMs;
            if(delay<0 || delay>eventDelay || a.calls!=1)
                throw new AssertionError("hint="+hint+" window="+windowMs+" event="+eventDelay+" delay="+delay);
            if(hint>0 && windowMs<=80 && delay>(windowMs<=64?8:10)) throw new AssertionError("probe waited "+delay+" hint="+hint+" window="+windowMs+" event="+eventDelay);
            a.visible=true;android.os.Handler.advance(500);
            a.expanded=true;ev.type=3;h.onAccessibilityEvent(ev);ev.type=5;h.onAccessibilityEvent(ev);
            android.os.Handler.advance(500);
            if(!a.expanded || a.calls!=1)throw new AssertionError("reclosed");
        }
        h.onDestroy();
    }
    public static void main(String[] args) {
        int n=0;
        for(int k=0;k<=2;k++)for(int w=1;w<=140;w++){
            run(k,w,0,true);n++;
            for(int delay:new int[]{0,4,8,16,32}){
                run(k,w,delay,false);n++;
            }
        }
        System.out.println("PASS passive hint timing and cancellation ("+n+" cases)");
    }
"""
exec('with tempfile.TemporaryDirectory()'+base.split('with tempfile.TemporaryDirectory()')[-1],globals())

