package dev.nx.businfo.api;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.zip.GZIPInputStream;

import javax.net.ssl.HttpsURLConnection;

public final class Http {

    public static final String UA = "Mozilla/5.0 (Linux; Android 4.4.4; Nexus 5 Build/KTU84P) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/33.0.0.0 Mobile Safari/537.36";
    public static final String REFERER = "https://web.chelaile.net.cn/ch5/";

    private Http() {
    }

    public static String get(String url) throws IOException {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            if (conn instanceof HttpsURLConnection) {
                javax.net.ssl.SSLSocketFactory f = Tls12.get();
                if (f != null) {
                    ((HttpsURLConnection) conn).setSSLSocketFactory(f);
                }
            }
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(8000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", UA);
            conn.setRequestProperty("Accept", "*/*");
            conn.setRequestProperty("Referer", REFERER);
            int code = conn.getResponseCode();
            InputStream in = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            if (in == null) {
                throw new IOException("网络请求失败（HTTP " + code + "）");
            }
            String enc = conn.getContentEncoding();
            if (enc != null && enc.toLowerCase().contains("gzip")) {
                in = new GZIPInputStream(in);
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) {
                bos.write(buf, 0, n);
            }
            in.close();
            String body = new String(bos.toByteArray(), "UTF-8");
            if (code < 200 || code >= 300) {
                throw new IOException("网络请求失败（HTTP " + code + "）");
            }
            return body;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }
}
