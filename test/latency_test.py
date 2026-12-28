"""Time actual scheduling code with a deterministic Android event loop, no Binder latency.
Pass another version's source directory as an optional argument for comparison."""
from pathlib import Path
import tempfile,subprocess,sys
tests={}
h=Path(__file__).with_name("service_test.py").read_text()
exec(h.split('with tempfile.TemporaryDirectory()')[0],globals())
tests["android/view/accessibility/AccessibilityEvent"]=tests["android/view/accessibility/AccessibilityEvent"].replace("TYPE_WINDOW_CONTENT_CHANGED=5;", "TYPE_WINDOW_CONTENT_CHANGED=5,TYPE_WINDOW_STATE_CHANGED=6,WINDOWS_CHANGE_FOCUSED=4;")
tests["android/view/accessibility/AccessibilityNodeInfo"]=tests["android/view/accessibility/AccessibilityNodeInfo"].replace("public int calls;", "public int calls; public long acted=-1;").replace("calls++;","acted=android.os.Handler.now;calls++;")
tests["local/shadefold/Sim"]="""
    static boolean old;
    static long trace(int appear,boolean event,boolean notFocused,boolean touched){
        FoldService service=new FoldService();
        var w=new android.view.accessibility.AccessibilityWindowInfo();
        FoldService.w=w;
        w.focused=!notFocused;
        var a=new android.view.accessibility.AccessibilityNodeInfo();
        var ev=new android.view.accessibility.AccessibilityEvent();
        ev.type=6;
        service.onServiceConnected();
        long start=android.os.Handler.now;
        if(appear==0){w.root.children.add(a);w.focused=true;}
        service.onAccessibilityEvent(ev);
        if(appear>0){
            android.os.Handler.advance(appear);
            w.root.children.add(a);w.focused=true;
            if(touched){ev.type=3;service.onAccessibilityEvent(ev);}
            if(event){
                ev.type=notFocused?6:5;
                for(int n=0;n<10;n++)service.onAccessibilityEvent(ev);
            }
        }
        android.os.Handler.advance(400);
        var delay=a.acted<0?-1:a.acted-start-appear;
        if (touched && a.calls!=0) throw new AssertionError("manual tap");
        if (a.calls>1) throw new AssertionError("multiple collapse");
        if (a.calls>0){
            a.expanded=true;ev.type=5;service.onAccessibilityEvent(ev);android.os.Handler.advance(400);
            if(a.calls!=1 || !a.expanded)throw new AssertionError("manual expansion lost");
        }
        service.onDestroy();
        return delay;
    }
    public static void main(String[] args) {
        old=args.length>0;
        for(int mode=0;mode<4;mode++){
            int missed=0;long worst=0,sum=0;
            boolean event=(mode&1)!=0,wait=(mode&2)!=0;
            for(int t=0;t<=100;t++){
                long delta=trace(t,event,wait,false);
                if(delta<0){missed++; continue;}
                sum+=delta; worst=Math.max(worst,delta);
            }
            System.out.printf("event=%b focusLate=%b missed=%d/101 mean=%.2f max=%d%n",event,wait,missed,sum*1.0/(101-missed),worst);
            if(!old && (missed>0 || (event && worst>6))) throw new AssertionError("delayed or dropped");
        }
        for(int t=1;t<100;t++)trace(t,true,false,true);
        System.out.printf("ready at first event -> %d ms; becomes ready at 20ms + signal -> %d ms wait%n",trace(0,true,false,false),trace(20,true,false,false));
    }
"""
with tempfile.TemporaryDirectory() as tmp:
    root=Path(tmp)
    files=[]
    for name, body in tests.items():
        f=root/(name+'.java')
        f.parent.mkdir(parents=True,exist_ok=True)
        f.write_text('package '+name.rsplit('/',1)[0].replace('/','.')+'; public class '+f.stem+(' extends android.content.Context' if f.stem=='AccessibilityService' else '')+' {\n'+body+'\n}')
        files.append(str(f))
    project=Path(sys.argv[1]) if len(sys.argv)>1 else Path(__file__).resolve().parents[1]
    src=project/('app/src/main/java/local/shadefold' if (project/'app/src/main/java').is_dir() else 'src/local/shadefold')
    subprocess.run(['javac','--release','17','-d',str(root),*files,str(src/'FoldPolicy.java'),str(src/'FoldService.java'),str(src/'ServiceProbe.java')],check=True)
    subprocess.run(['java','-cp',str(root),'local.shadefold.Sim']+(['old'] if len(sys.argv)>1 else []),check=True)
