package local.shadefold;
public final class PolicyTest {
    private static int count;
    private static void ok(boolean b) { if (!b) throw new AssertionError("check "+count); count++; }
    public static void main(String[] args) {
        FoldPolicy p=new FoldPolicy();
        ok(!p.start(-1,0));
        ok(!p.ready(0,1,true));
        ok(p.start(1,5));
        ok(!p.ready(20,0,false));
        ok(!p.ready(45,2,false));
        ok(p.ready(55,2,true));
        ok(!p.start(1,75));
        ok(!p.ready(80,1,true));
        ok(!p.start(1,450));
        p.reset();
        ok(p.start(1,710));
        ok(p.ready(840,2,false));
        ok(!p.ready(843,2,true));
        p.reset();
        ok(p.start(7,1010));
        p.userTouched(7);
        ok(!p.ready(1200,3,true));
        ok(p.start(8,1300));
        p.userTouched(12);
        ok(p.ready(1400,2,true));
        p.reset();
        ok(p.start(8,1520));
        ok(!p.ready(2000,1,true));
        ok(!p.start(8,2400));
        ok(FoldPolicy.isRow(FoldPolicy.UI,FoldPolicy.ROW));
        ok(!FoldPolicy.isRow("other",FoldPolicy.ROW));
        ok(!FoldPolicy.isRow(FoldPolicy.UI,"android:id/expand_button"));
        ok(!FoldPolicy.isRow(FoldPolicy.UI,"com.android.systemui:id/notification_row"));
        ok(!FoldPolicy.isRow(null,FoldPolicy.ROW));
        ok(!FoldPolicy.isRow(FoldPolicy.UI,null));
        p.reset();
        ok(!p.enterControls(-1));
        ok(p.start(2,0));ok(!p.enterControls(3));ok(p.enterControls(2));
        ok(!p.ready(15,1,true));ok(p.start(2,12000));
        ok(p.waitingForShade());p.enterShade(12001);
        ok(p.fromControls() && p.age(12008)==7);ok(!p.enterControls(2));
        ok(p.ready(12050,1,true));ok(!p.start(2,12060));
        p.reset();ok(p.start(3,15000));ok(p.enterControls(3));
        p.userTouched(3);ok(!p.waitingForShade());ok(!p.start(3,15500));
        p.reset();ok(!p.fromControls() && !p.waitingForShade());
        System.out.println("PASS "+count+" policy checks");
    }
}
