package dev.nx.businfo.api;

import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Android 4.4 默认不启用 TLS 1.2，这里强制只开 TLSv1.2；现代系统同样可用。
 */
public final class Tls12 {

    private static SSLSocketFactory factory;

    private Tls12() {
    }

    public static synchronized SSLSocketFactory get() {
        if (factory == null) {
            try {
                SSLContext ctx = SSLContext.getInstance("TLS");
                ctx.init(null, null, null);
                factory = new ForceTls12(ctx.getSocketFactory());
            } catch (Exception e) {
                factory = null;
            }
        }
        return factory;
    }

    private static final class ForceTls12 extends SSLSocketFactory {
        private final SSLSocketFactory base;

        ForceTls12(SSLSocketFactory base) {
            this.base = base;
        }

        private Socket tune(Socket s) {
            if (s instanceof SSLSocket) {
                try {
                    ((SSLSocket) s).setEnabledProtocols(new String[]{"TLSv1.2"});
                } catch (Exception ignore) {
                }
            }
            return s;
        }

        @Override
        public String[] getDefaultCipherSuites() {
            return base.getDefaultCipherSuites();
        }

        @Override
        public String[] getSupportedCipherSuites() {
            return base.getSupportedCipherSuites();
        }

        @Override
        public Socket createSocket() throws IOException {
            return tune(base.createSocket());
        }

        @Override
        public Socket createSocket(Socket s, String host, int port, boolean autoClose) throws IOException {
            return tune(base.createSocket(s, host, port, autoClose));
        }

        @Override
        public Socket createSocket(String host, int port) throws IOException {
            return tune(base.createSocket(host, port));
        }

        @Override
        public Socket createSocket(String host, int port, InetAddress localHost, int localPort) throws IOException {
            return tune(base.createSocket(host, port, localHost, localPort));
        }

        @Override
        public Socket createSocket(InetAddress host, int port) throws IOException {
            return tune(base.createSocket(host, port));
        }

        @Override
        public Socket createSocket(InetAddress address, int port, InetAddress localAddress, int localPort) throws IOException {
            return tune(base.createSocket(address, port, localAddress, localPort));
        }
    }
}
