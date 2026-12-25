package dev.nx.businfo.core;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import dev.nx.businfo.api.ApiException;

public final class Ui {

    public static final ExecutorService IO = Executors.newFixedThreadPool(3);
    public static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Ui() {
    }

    public static void toast(Context c, String msg) {
        if (c == null || msg == null) {
            return;
        }
        Toast.makeText(c.getApplicationContext(), msg, Toast.LENGTH_SHORT).show();
    }

    /** 把异常转成一句中文提示。 */
    public static String errorText(Throwable t) {
        if (t instanceof ApiException) {
            String m = t.getMessage();
            return (m == null || m.isEmpty()) ? "加载失败，请重试" : m;
        }
        if (t instanceof SocketTimeoutException) {
            return "网络超时，请重试";
        }
        if (t instanceof UnknownHostException) {
            return "网络不可用，请检查网络";
        }
        if (t instanceof IOException) {
            return "网络不可用，请检查网络";
        }
        return "加载失败，请重试";
    }

    public static void runOnUi(Runnable r) {
        MAIN.post(r);
    }

    /** 读取当前主题里自定义的颜色属性（attrs.xml 里的 app* 属性）。 */
    public static int themeColor(Context c, int attr) {
        android.util.TypedValue tv = new android.util.TypedValue();
        if (c.getTheme().resolveAttribute(attr, tv, true)) {
            return tv.data;
        }
        return 0xFF000000;
    }
}
