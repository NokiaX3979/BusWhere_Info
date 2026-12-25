package dev.nx.businfo.core;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

/** 定位权限判断：4.4 安装时授予；6.0+ 由代码在运行时申请。 */
public final class Perm {

    public static final int REQ_LOCATION = 1001;

    private Perm() {
    }

    public static boolean hasLocation(Context c) {
        if (Build.VERSION.SDK_INT < 23) {
            return true;
        }
        return c.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || c.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean needRuntimeRequest() {
        return Build.VERSION.SDK_INT >= 23;
    }
}
