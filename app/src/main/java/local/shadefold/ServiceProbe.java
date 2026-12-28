package local.shadefold;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.ResultReceiver;
import java.util.function.Supplier;

/** A status request never creates or restarts the accessibility service. */
final class ServiceProbe extends BroadcastReceiver {
    private static final String QUERY = "local.shadefold.QUERY_STATUS";
    private final Supplier<int[]> snapshot;
    private boolean registered;

    ServiceProbe(Supplier<int[]> snapshot) { this.snapshot = snapshot; }

    void attach(Context context) {
        if (registered) return;
        context.registerReceiver(this, new IntentFilter(QUERY), Context.RECEIVER_NOT_EXPORTED);
        registered = true;
    }
    void detach(Context context) {
        if (!registered) return;
        context.unregisterReceiver(this);
        registered = false;
    }
    static void ask(Context context, ResultReceiver callback) {
        context.sendBroadcast(new Intent(QUERY).setPackage(context.getPackageName())
                .addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY)
                .putExtra("reply", callback));
    }
    @Override public void onReceive(Context context, Intent intent) {
        if (!registered || !QUERY.equals(intent.getAction())) return;
        ResultReceiver reply = intent.getParcelableExtra("reply", ResultReceiver.class);
        if (reply == null) return;
        int[] data = snapshot.get();
        if (data == null) return;
        Bundle b = new Bundle();
        b.putIntArray("stats", data);
        reply.send(1,b);
    }
}
