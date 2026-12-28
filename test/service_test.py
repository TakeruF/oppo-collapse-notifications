"""Offline behavioral checks for FoldService. These fakes do not emulate a ROM."""
import pathlib as pl, subprocess, tempfile
tests = {
'android/util/DisplayMetrics':'public int widthPixels=1080,heightPixels=2400;',
'android/content/res/Resources':'public android.util.DisplayMetrics getDisplayMetrics(){return new android.util.DisplayMetrics();}',
'android/graphics/Rect':"""
    public int left,top,right,bottom;
    public int width(){return right-left;}
    public boolean contains(int x,int y){return left<=x&&x<right&&top<=y&&y<bottom;}
""",
'android/graphics/Region':"""
    public boolean full;
    public boolean contains(int x,int y){return full || y<255;}
""",
'android/content/Intent':"""
    public static final int FLAG_RECEIVER_REGISTERED_ONLY=1;
    private String action;
    private Object reply;
    public Intent(String action){this.action=action;}
    public String getAction(){return action;}
    public Intent setPackage(String p){if(!p.equals("local.shadefold"))throw new AssertionError();return this;}
    public Intent addFlags(int flags){if(flags!=1)throw new AssertionError();return this;}
    public Intent putExtra(String k,Object extra){reply=extra;return this;}
    public <T> T getParcelableExtra(String k,Class<T> type){return type.cast(reply);}
""",
'android/content/IntentFilter':'public String action; public IntentFilter(String a){action=a;}',
'android/content/BroadcastReceiver':'public void onReceive(Context c,Intent i){}',
'android/content/Context':"""
    public static final int RECEIVER_NOT_EXPORTED=4;
    public static BroadcastReceiver active;
    private static String action;
    public android.content.res.Resources getResources(){return new android.content.res.Resources();}
    public String getPackageName(){return "local.shadefold";}
    public void registerReceiver(BroadcastReceiver r,IntentFilter f,int flags){
        if(flags!=RECEIVER_NOT_EXPORTED||active!=null)throw new AssertionError();
        active=r;action=f.action;
    }
    public void unregisterReceiver(BroadcastReceiver r){
        if(r!=active)throw new AssertionError();
        active=null;
    }
    public void sendBroadcast(Intent i){if(active!=null && i.getAction().equals(action))active.onReceive(this,i);}
""",
'android/os/Bundle':"""
    int[] a;
    public void putIntArray(String key,int[] v){a=v;}
    public int[] getIntArray(String key){return a;}
""",
'android/os/ResultReceiver':"""
    public int[] data;
    public void send(int code,Bundle b){if(code!=1)throw new AssertionError(); data=b.getIntArray("stats");}
""",
'android/app/KeyguardManager': 'public boolean isKeyguardLocked(){return android.accessibilityservice.AccessibilityService.locked;}',
'android/os/PowerManager':'public boolean isInteractive(){return android.accessibilityservice.AccessibilityService.interactive;}',
'android/os/Build':'public static class VERSION { public static int SDK_INT=37; }',
'android/os/SystemClock':'public static long uptimeMillis(){return Handler.now;}',
'android/os/Looper':'public static Looper getMainLooper(){return null;}',
'android/os/Handler':"""
    public static long now;
    private static final java.util.Map<Runnable,Long> tasks = new java.util.HashMap<>();
    public Handler(Looper l){}
    public static void advance(long by){
        long until=now+by;
        while(!tasks.isEmpty()){
            Runnable r = java.util.Collections.min(tasks.entrySet(),java.util.Map.Entry.comparingByValue()).getKey();
            if(tasks.get(r)>until) break;
            now=tasks.remove(r);
            r.run();
        }
        now=until;
    }
    public boolean hasCallbacks(Runnable r){return tasks.containsKey(r);}
    public void postDelayed(Runnable r,long t){tasks.put(r,now+t);}
    public void removeCallbacks(Runnable r){tasks.remove(r);}
    public void removeCallbacksAndMessages(Object x){tasks.clear();}
""",
'android/accessibilityservice/AccessibilityService':"""
    public static boolean locked,interactive=true;
    public static android.view.accessibility.AccessibilityWindowInfo w;
    public java.util.List<android.view.accessibility.AccessibilityWindowInfo> getWindows(){return java.util.List.of(w);}
    public <T> T getSystemService(Class<T> c){try{return c.getConstructor().newInstance();}catch(Exception x){throw new RuntimeException(x);}}
    public void onAccessibilityEvent(android.view.accessibility.AccessibilityEvent ev){}
    public boolean onUnbind(android.content.Intent i){return false;}
    public void onDestroy(){}
    protected void dump(java.io.FileDescriptor fd,java.io.PrintWriter pw,String[] args){}
    protected void onServiceConnected(){}
    public void onInterrupt(){}
""",
'android/view/accessibility/AccessibilityEvent':"""
    public static final int TYPE_WINDOWS_CHANGED=1,WINDOWS_CHANGE_REMOVED=2,TYPE_VIEW_CLICKED=3,TYPE_VIEW_LONG_CLICKED=4,TYPE_WINDOW_CONTENT_CHANGED=5,TYPE_WINDOW_STATE_CHANGED=6,TYPE_VIEW_SCROLLED=7,WINDOWS_CHANGE_FOCUSED=4,WINDOWS_CHANGE_ADDED=1,WINDOWS_CHANGE_BOUNDS=8,WINDOWS_CHANGE_ACTIVE=32;
    public int type=0,change=0;
    public String pkg="com.android.systemui";
    public int getEventType(){return type;}
    public int getWindowChanges(){return change;}
    public int getWindowId(){return 12;}
    public String getPackageName(){return pkg;}
""",
'android/view/accessibility/AccessibilityWindowInfo':"""
    public int getId(){return 12;}
    public static final int TYPE_SYSTEM=3;
    public boolean focused=true,full,strip;
    public void getBoundsInScreen(android.graphics.Rect r){
        r.left=0;r.top=0;r.right=1080;r.bottom=strip?85:2400;
    }
    public long transition;
    public long getTransitionTimeMillis(){return transition;}
    public void getRegionInScreen(android.graphics.Region r){r.full=full;}
    public int type=TYPE_SYSTEM;
    public boolean isFocused(){return focused;}
    public int getType(){return type;}
    public int getDisplayId(){return 0;}
    public AccessibilityNodeInfo root=new AccessibilityNodeInfo();
    public AccessibilityNodeInfo getRoot(int f){return root;}
""",
'android/view/accessibility/AccessibilityNodeInfo':"""
    public int getWindowId(){return 12;}
    public static final int ACTION_COLLAPSE=524288, EXPANDED_STATE_FULL=3, EXPANDED_STATE_COLLAPSED=1;
    public boolean ignored, denied, ambiguous, conflict;
    public int getExpandedState() {return conflict ? 2 : (expanded ? 3 : 1);}
    public static class AccessibilityAction {public static final AccessibilityAction ACTION_COLLAPSE=new AccessibilityAction(), ACTION_EXPAND=new AccessibilityAction();}
    public boolean expanded=true,visible=true,enabled=true,stale,canStage;
    public int top=400,bottom=900,left=32,right=1048,localWidth=1016;
    public void getBoundsInParent(android.graphics.Rect b){b.top=0;b.left=0;b.right=localWidth;b.bottom=500;}
    public void getBoundsInScreen(android.graphics.Rect b){b.top=top;b.left=left;b.right=right;b.bottom=bottom;}
    public int calls;
    public String pkg="com.android.systemui",id=pkg+":id/expandableNotificationRow",type="FrameLayout";
    public AccessibilityNodeInfo parent;
    public java.util.List<AccessibilityNodeInfo> children=new java.util.ArrayList<>();
    public java.util.List<AccessibilityNodeInfo> findAccessibilityNodeInfosByViewId(String key){
        return children.stream().filter(a->key.equals(a.id)).toList();
    }
    public AccessibilityNodeInfo getParent(int f){return parent;}
    public String getPackageName(){return pkg;}
    public String getViewIdResourceName(){return id;}
    public String getClassName(){return type;}
    public boolean isVisibleToUser(){return visible;}
    public boolean isEnabled(){return enabled;}
    public boolean refresh(){if(stale)expanded=false;return true;}
    public java.util.List<AccessibilityAction> getActionList(){
        if(ambiguous)return java.util.List.of(AccessibilityAction.ACTION_COLLAPSE,AccessibilityAction.ACTION_EXPAND);
        return java.util.List.of(expanded?AccessibilityAction.ACTION_COLLAPSE:AccessibilityAction.ACTION_EXPAND);
    }
    public boolean performAction(int act){
        if(act!=ACTION_COLLAPSE||!expanded||(!visible&&!canStage)||!enabled)throw new AssertionError("invalid operation");
        calls++; if(denied)return false; if(!ignored)expanded=false; return true;
    }
""",
'local/shadefold/Sim':"""
    static FoldService svc=new FoldService();
    static android.view.accessibility.AccessibilityEvent ev=new android.view.accessibility.AccessibilityEvent();
    static void open(){svc.onAccessibilityEvent(ev);android.os.Handler.advance(600);}
    static int checks;
    static void ok(boolean x){checks++; if(!x)throw new AssertionError("test #"+checks);}
    static void next(){ ev.type=1; ev.change=2;svc.onAccessibilityEvent(ev);ev.type=0;ev.change=0; }
    static int[] read(){
        var client=new android.content.Context();
        var result=new android.os.ResultReceiver();
        ServiceProbe.ask(client,result);
        return result.data;
    }
    static void cue(long offset) {
        svc.dump(null,new java.io.PrintWriter(new java.io.StringWriter()),new String[]{
            "sf-panel-start",Long.toString(System.currentTimeMillis()+offset)});
    }
    static String status(){
        var writer=new java.io.StringWriter();
        svc.dump(null,new java.io.PrintWriter(writer),null);
        return writer.toString();
    }
    public static void main(String[] args) {
        var w=new android.view.accessibility.AccessibilityWindowInfo();
        FoldService.w=w;
        var a=new android.view.accessibility.AccessibilityNodeInfo();
        var b=new android.view.accessibility.AccessibilityNodeInfo(); b.expanded=false;
        var c=new android.view.accessibility.AccessibilityNodeInfo(); c.enabled=false;
        var d=new android.view.accessibility.AccessibilityNodeInfo(); d.stale=true;
        var e=new android.view.accessibility.AccessibilityNodeInfo(); e.visible=false;
        var f=new android.view.accessibility.AccessibilityNodeInfo(); f.pkg="other";
        w.root.children.addAll(java.util.List.of(a,b,c,d,e,f));
        ok(read()==null);
        svc.onServiceConnected();
        ok(read()[0]==-1);
        svc.onServiceConnected();
        ok(read()[3]==0);
        FoldService.locked=true; open(); ok(a.calls==0); FoldService.locked=false;
        FoldService.interactive=false; open(); ok(a.calls==0); FoldService.interactive=true;
        w.focused=false; open(); ok(a.calls==0); w.focused=true;
        ev.pkg="other"; open(); ok(a.calls==0); ev.pkg="com.android.systemui";
        w.type=1; open(); ok(a.calls==0); w.type=3;
        open(); ok(a.calls==1 && b.calls+c.calls+d.calls+e.calls+f.calls==0);
        ok(read()[2]==1);
        ok(status().contains("attempts=1 accepted=1 verified=1"));
        a.expanded=true; open(); ok(a.calls==1 && a.expanded);
        w.focused=false; android.os.Handler.advance(250); w.focused=true; open();
        ok(a.calls==1 && a.expanded);
        next(); open(); ok(a.calls==2);
        next(); a.expanded=true; a.stale=true; open(); ok(a.calls==2);
        next(); a.expanded=true; a.stale=false; a.conflict=true; open(); ok(a.calls==2);
        next(); a.conflict=false; a.ambiguous=true; open(); ok(a.calls==2);
        next(); a.ambiguous=false; a.ignored=true; open(); ok(a.calls==3 && status().contains("attempts=3 accepted=3") && read()[2]==0);
        open(); ok(a.calls==3);
        next(); a.ignored=false; a.denied=true; open(); ok(a.calls==4 && status().contains("attempts=4 accepted=3") && read()[2]==0);
        next(); a.denied=false; a.expanded=true; b.expanded=true; open(); ok(a.calls==5 && b.calls==0);
        next(); a.expanded=true; ev.type=3; svc.onAccessibilityEvent(ev); ev.type=0; open(); ok(a.calls==5 && b.calls==0);
        next(); ev.type=4; svc.onAccessibilityEvent(ev); ev.type=0; open(); ok(a.calls==5);
        next(); b.expanded=false; a.expanded=false; open(); a.expanded=true; open(); ok(a.calls==5);
        next(); w.root.children.clear(); open(); w.root.children.add(a); open(); ok(a.calls==5);
        next(); w.root.pkg="elsewhere"; open(); ok(a.calls==5);
        next(); w.root.pkg="com.android.systemui"; a.id="android:id/expand_button"; open(); ok(a.calls==5);
        next(); a.id=FoldPolicy.ROW; svc.onAccessibilityEvent(ev); android.os.Handler.advance(20);
        ok(a.calls==6); a.expanded=true;
        android.os.Handler.advance(600); ok(a.calls==6 && a.expanded && read()[2]==0);
        next(); svc.onAccessibilityEvent(ev); svc.onInterrupt(); android.os.Handler.advance(600); ok(a.calls==6);
        next(); svc.onUnbind(null); a.expanded=true; open(); ok(a.calls==6);
        ok(read()==null); svc.onDestroy(); ok(read()==null);
        svc=new FoldService(); svc.onServiceConnected(); ok(read()[0]==-1);
        open(); ok(a.calls==7 && read()[2]==1 && read()[3]==1);
        for(int i=0;i<5;i++) ok(read()[3]==1);
        svc.onDestroy(); ok(read()==null);
        open(); ok(a.calls==7);
        android.os.Handler.advance(500);
        for (int mode=1;mode<=3;mode++){
            svc=new FoldService();svc.onServiceConnected();
            w=new android.view.accessibility.AccessibilityWindowInfo();
            FoldService.w=w;
            w.full=true; w.focused=(mode&1)==0;w.transition=android.os.Handler.now;
            a=new android.view.accessibility.AccessibilityNodeInfo();
            a.visible=(mode&2)==0;a.canStage=true;
            w.root.children.add(a);
            ev.type=1;ev.change=1;
            svc.onAccessibilityEvent(ev);android.os.Handler.advance(1);
            ok(a.calls==1 && status().contains("mode="+mode+" "));
            ok(read()[3]==0);
            android.os.Handler.advance(20);
            w.focused=true; a.visible=true;ev.change=4;svc.onAccessibilityEvent(ev);
            android.os.Handler.advance(150);
            ok(a.calls==1 && read()[3]==1 && status().contains("preVerified=1"));
            a.expanded=true;ev.type=5;open();ok(a.calls==1 && a.expanded);
            svc.onDestroy();
        }
        // No early collapse for a banner, an old window, another package,
        // a stale row, a clipped row, a visible sibling, lock, or a tap.
        for(int i=0;i<16;i++){
            svc=new FoldService();svc.onServiceConnected();
            w=new android.view.accessibility.AccessibilityWindowInfo();FoldService.w=w;
            w.full=true;w.focused=false;w.transition=android.os.Handler.now;
            a=new android.view.accessibility.AccessibilityNodeInfo();a.visible=false;
            b=new android.view.accessibility.AccessibilityNodeInfo();b.expanded=false;
            w.root.children.add(a);
            ev.type=1;ev.change=1;
            switch(i){
                case 0 -> w.full=false;
                case 1 -> w.transition-=181;
                case 2 -> w.transition=0;
                case 3 -> w.root.pkg="other";
                case 4 -> a.pkg="other";
                case 5 -> a.stale=true;
                case 6 -> a.top=-5;
                case 7 -> a.bottom=3200;
                case 8 -> a.right=300;
                case 9 -> w.root.children.add(b);
                case 10 -> FoldService.locked=true;
                case 11 -> {ev.type=3;svc.onAccessibilityEvent(ev);ev.type=1;}
                case 12 -> a.ambiguous=true;
                case 13 -> {w.full=false;a.visible=true;}
                case 14 -> {a.visible=true;w.root.children.add(0,b);}
                case 15 -> {a.visible=true;w.transition-=500;}
            }
            open();ok(a.calls==0 && b.calls==0);
            FoldService.locked=false;
            svc.onDestroy();
        }
        svc=new FoldService();svc.onServiceConnected();
        w=new android.view.accessibility.AccessibilityWindowInfo(); FoldService.w=w;
        w.focused=false;w.full=true;w.transition=android.os.Handler.now;
        a=new android.view.accessibility.AccessibilityNodeInfo();
        a.stale=true;w.root.children.add(a);ev.type=1;ev.change=1;
        svc.onAccessibilityEvent(ev);android.os.Handler.advance(1);
        ok(a.calls==0);a.stale=false;a.expanded=true;w.focused=true;ev.change=4;open();
        ok(a.calls==1 && read()[3]==1);
        svc.onDestroy();
        // Delayed page switches in one SystemUI window, both directions,
        // including a control tile click, a lost event and an extended stay.
        for(int mode=0;mode<10;mode++){
            svc=new FoldService(); svc.onServiceConnected();
            w=new android.view.accessibility.AccessibilityWindowInfo(); FoldService.w=w;
            w.full=true; w.transition=android.os.Handler.now;
            var marker=new android.view.accessibility.AccessibilityNodeInfo();
            marker.id=FoldPolicy.UI+":id/"+(mode%2==0?"qs_container_area_layout":"personal_tiles_container");
            w.root.children.add(marker);
            ev.type=6; ev.change=0; open();
            ok(status().contains("armed=1"));
            if(mode==1 || mode==3){ev.type=3;open();ok(status().contains("armed=1"));}
            android.os.Handler.advance(mode==4?25000:1000);
            ok(marker.calls==0);
            a=new android.view.accessibility.AccessibilityNodeInfo();
            a.visible=false; a.canStage=true;
            int x=mode%2==0?1080:-1080; a.left+=x; a.right+=x;
            w.root.children.add(a);
            if(mode==5) a.visible=true;
            if(mode==6) FoldService.locked=true;
            if(mode==7) {a.visible=true;ev.type=3;svc.onAccessibilityEvent(ev);}
            if(mode==8) {a.stale=true;marker.visible=false;}
            if(mode==9) {a.left=2450;a.right=3420;}
            ev.type=mode==2?7:5;
            if(mode!=3) svc.onAccessibilityEvent(ev);
            android.os.Handler.advance(mode==3?300:40);
            if(mode>=6) {
                ok(a.calls==0);FoldService.locked=false;svc.onDestroy();continue;
            }
            ok(a.calls==1 && status().contains("viaControl=1"));
            ok(status().contains("controlEarly="+(mode==5?0:1)));
            a.left-=x;a.right-=x; a.visible=true; marker.visible=false;
            android.os.Handler.advance(600);
            ok(read()[3]==1 && status().contains("controlVerified=1"));
            a.expanded=true;ev.type=5;open();ok(a.calls==1 && a.expanded);
            svc.onDestroy();
        }
        // No controls evidence -> never act on an off-screen row. If the
        // shade later becomes visible after the old gate, it is still ignored.
        svc=new FoldService();svc.onServiceConnected();
        w=new android.view.accessibility.AccessibilityWindowInfo(); FoldService.w=w;
        w.full=true; w.transition=android.os.Handler.now;
        a=new android.view.accessibility.AccessibilityNodeInfo();
        a.visible=false;a.left+=1080;a.right+=1080;w.root.children.add(a);
        ev.type=5;open();ok(a.calls==0 && status().contains("armed=0"));
        a.visible=true;open();ok(a.calls==0);
        svc.onDestroy();
        // Direct fresh snapshot, followed by visible verification.
        svc=new FoldService();svc.onServiceConnected();
        w=new android.view.accessibility.AccessibilityWindowInfo(); FoldService.w=w;
        w.full=true; w.transition=android.os.Handler.now;
        a=new android.view.accessibility.AccessibilityNodeInfo();
        a.visible=false;a.canStage=true;w.root.children.add(a);
        ev.type=6;svc.onAccessibilityEvent(ev);android.os.Handler.advance(20);
        ok(a.calls==1 && status().contains("fast=1"));
        a.visible=true;android.os.Handler.advance(200);
        ok(read()[3]==1 && status().contains("preVerified=1"));
        svc.onDestroy();
        // Bounds clipped to either edge by the pager, with the row arriving
        // between the first page event and the next SystemUI animation frame.
        for(int k=0;k<10;k++){
            svc=new FoldService();svc.onServiceConnected();
            w=new android.view.accessibility.AccessibilityWindowInfo(); FoldService.w=w;
            w.full=true;w.transition=android.os.Handler.now;
            var qs=new android.view.accessibility.AccessibilityNodeInfo();
            qs.id=FoldPolicy.UI+":id/qs_container_area_layout";
            w.root.children.add(qs);ev.type=6;open();ok(status().contains("armed=1"));
            ev.type=5;svc.onAccessibilityEvent(ev);android.os.Handler.advance(4);
            a=new android.view.accessibility.AccessibilityNodeInfo();
            a.visible=false;a.canStage=true;
            a.left=k%2==0?0:1112;a.right=k%2==0?-32:1080;
            if(k==2)a.right=0;
            if(k==3)a.left=1000;
            if(k==4)a.localWidth=120;
            if(k==5)a.top=-1;
            if(k==6)a.bottom=2600;
            if(k==7)a.ambiguous=true;
            if(k==8)a.left=100;
            if(k==9)a.stale=true;
            w.root.children.add(a);
            android.os.Handler.advance(30);
            ok(a.calls==(k<4?1:0));
            if(k<4){
                ok(status().contains("clippedRequests=1"));
                a.visible=true;a.left=32;a.right=1048;android.os.Handler.advance(150);
                ok(read()[3]==1 && status().contains("controlVerified=1"));
            }
            svc.onDestroy();
        }
        // Only the panel with a valid row is actionable, never the top strip.
        for(int kind=1;kind<=2;kind++) {
            svc=new FoldService();svc.onServiceConnected();
            w=new android.view.accessibility.AccessibilityWindowInfo(); FoldService.w=w;
            w.focused=false; w.strip=true;ev.change=0;ev.type=7;
            android.os.Handler.advance(500);
            cue(-500);cue(500);
            FoldService.locked=true;cue(0);FoldService.locked=false;
            ok(status().contains("stale=2") && status().contains("signals=0"));
            if(kind==1)svc.onAccessibilityEvent(ev);
            cue(0);cue(0);
            android.os.Handler.advance(37);
            ok(status().contains("attempts=0") && status().contains("dup=1"));
            a=new android.view.accessibility.AccessibilityNodeInfo();
            a.visible=false;a.canStage=true;w.root.children.add(a);
            w.full=true;w.strip=false;w.focused=true;w.transition=android.os.Handler.now;
            android.os.Handler.advance(15);
            ok(a.calls==1 && status().contains("cue="+kind+" ") && status().contains("leadCount=1"));
            a.visible=true;android.os.Handler.advance(300);
            ok(status().contains("cueHidden=1") && status().contains("cueVerified=1"));
            a.expanded=true;cue(0);android.os.Handler.advance(200);
            ok(a.calls==1 && status().contains("late=1"));
            svc.onDestroy();
        }
        svc=new FoldService();svc.onServiceConnected();
        w=new android.view.accessibility.AccessibilityWindowInfo(); FoldService.w=w;
        w.focused=false; w.strip=false;ev.type=7;svc.onAccessibilityEvent(ev);
        ev.type=3;svc.onAccessibilityEvent(ev);cue(0);android.os.Handler.advance(250);
        ok(status().contains("late=1") && status().contains("barHints=0") && status().contains("attempts=0"));
        svc.onDestroy();
        System.out.println("PASS service simulation ("+checks+" checks)");
    }
"""
}
with tempfile.TemporaryDirectory() as tmp:
    root=pl.Path(tmp)
    files=[]
    for name, body in tests.items():
        f=root/(name+'.java')
        f.parent.mkdir(parents=True,exist_ok=True)
        f.write_text('package '+name.rsplit('/',1)[0].replace('/','.')+'; public class '+f.stem+(' extends android.content.Context' if f.stem=='AccessibilityService' else '')+' {\n'+body+'\n}')
        files.append(str(f))
    src=pl.Path(__file__).resolve().parents[1]/'app/src/main/java/local/shadefold'
    subprocess.run(['javac','--release','17','-d',str(root),*files,str(src/'FoldPolicy.java'),str(src/'FoldService.java'),str(src/'ServiceProbe.java')],check=True)
    subprocess.run(['java','-cp',str(root),'local.shadefold.Sim'],check=True)
