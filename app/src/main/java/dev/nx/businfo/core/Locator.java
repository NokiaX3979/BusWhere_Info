package dev.nx.businfo.core;

import android.content.Context;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

/**
 * 取一次经纬度：先看 5 分钟内的 lastKnownLocation，没有就 requestSingleUpdate（网络优先，其次 GPS）。
 * 默认 12 秒超时，可传 timeoutMs 覆盖（如线路详情自动选站用 15 秒）。回调都在主线程。
 */
public final class Locator {

    public interface Callback {
        void onLocation(double lat, double lng);

        void onFail(String message);
    }

    private Locator() {
    }

    public static void locate(final Context ctx, final Callback cb) {
        locate(ctx, 12000L, cb);
    }

    public static void locate(final Context ctx, final long timeoutMs, final Callback cb) {
        final Handler main = new Handler(Looper.getMainLooper());
        final LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) {
            cb.onFail("定位服务不可用");
            return;
        }
        Location best = null;
        try {
            for (String p : new String[]{LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.PASSIVE_PROVIDER}) {
                if (lm.isProviderEnabled(p)) {
                    Location l = lm.getLastKnownLocation(p);
                    if (l != null && (best == null || l.getTime() > best.getTime())) {
                        best = l;
                    }
                }
            }
        } catch (Exception ignore) {
        }
        if (best != null && System.currentTimeMillis() - best.getTime() < 5 * 60 * 1000L) {
            cb.onLocation(best.getLatitude(), best.getLongitude());
            return;
        }

        final boolean[] done = {false};
        final LocationListener listener = new LocationListener() {
            @Override
            public void onLocationChanged(Location location) {
                if (done[0]) {
                    return;
                }
                done[0] = true;
                try {
                    lm.removeUpdates(this);
                } catch (Exception ignore) {
                }
                cb.onLocation(location.getLatitude(), location.getLongitude());
            }

            @Override
            public void onStatusChanged(String provider, int status, Bundle extras) {
            }

            @Override
            public void onProviderEnabled(String provider) {
            }

            @Override
            public void onProviderDisabled(String provider) {
            }
        };

        boolean requested = false;
        try {
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                lm.requestSingleUpdate(LocationManager.NETWORK_PROVIDER, listener, Looper.getMainLooper());
                requested = true;
            } else if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                lm.requestSingleUpdate(LocationManager.GPS_PROVIDER, listener, Looper.getMainLooper());
                requested = true;
            }
        } catch (Exception ignore) {
        }
        if (!requested) {
            if (best != null) {
                cb.onLocation(best.getLatitude(), best.getLongitude());
            } else {
                cb.onFail("定位不可用");
            }
            return;
        }
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (done[0]) {
                    return;
                }
                done[0] = true;
                try {
                    lm.removeUpdates(listener);
                } catch (Exception ignore) {
                }
                cb.onFail("定位超时");
            }
        }, timeoutMs);
    }
}
