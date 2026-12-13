package com.dsh.ktv;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;

/** 局域网手机点歌：内嵌一个极小的 HTTP 服务 */
public class LanServer {

    public interface Host {
        String stateJson();

        String songsJson(String q, int page, int pageSize);

        void playIndex(int i);

        void togglePause();

        void nextSong();

        void prevSong();

        void setMode(String m);

        void setVolume(int percent);
    }

    ServerSocket ss;
    Thread thread;
    volatile boolean running;
    final Host host;
    final String page;
    public int port = 0;

    public LanServer(Host h, String html) {
        host = h;
        page = html;
    }

    public int start() {
        for (int p = 8765; p < 8795 && !running; p++) {
            try {
                ServerSocket s = new ServerSocket();
                s.setReuseAddress(true);
                s.bind(new InetSocketAddress(p), 5);
                ss = s;
                port = p;
                running = true;
            } catch (Exception e) {
                port = 0;
            }
        }
        if (!running) return 0;
        thread = new Thread(new Runnable() {
            public void run() {
                while (running) {
                    Socket c = null;
                    try {
                        c = ss.accept();
                        handle(c);
                    } catch (Exception e) {
                        if (!running) break;
                    } finally {
                        try {
                            if (c != null) c.close();
                        } catch (Exception e) {
                        }
                    }
                }
            }
        });
        thread.setDaemon(true);
        thread.start();
        return port;
    }

    public void stop() {
        running = false;
        try {
            if (ss != null) ss.close();
        } catch (Exception e) {
        }
    }

    void handle(Socket c) throws Exception {
        InputStream in = new BufferedInputStream(c.getInputStream());
        StringBuilder head = new StringBuilder();
        int b;
        while ((b = in.read()) != -1) {
            head.append((char) b);
            if (head.length() > 4 && head.substring(head.length() - 4).equals("\r\n\r\n")) break;
            if (head.length() > 8192) break;
        }
        String first = head.toString().split("\r\n")[0];
        String[] parts = first.split(" ");
        String path = parts.length > 1 ? parts[1] : "/";
        String query = "";
        int qi = path.indexOf('?');
        if (qi >= 0) {
            query = path.substring(qi + 1);
            path = path.substring(0, qi);
        }
        String q = param(query, "q");
        String m = param(query, "m");
        String iStr = param(query, "i");

        int pg = 1, psize = 200;
        try {
            String ps = param(query, "p");
            String psz = param(query, "ps");
            if (ps.length() > 0) pg = Math.max(1, Integer.parseInt(ps));
            if (psz.length() > 0) psize = Math.min(500, Math.max(20, Integer.parseInt(psz)));
        } catch (Exception e) {
        }

        String body;
        String type = "application/json; charset=utf-8";
        if (path.equals("/") || path.equals("/index.html")) {
            body = page;
            type = "text/html; charset=utf-8";
        } else if (path.equals("/api/songs")) {
            body = host.songsJson(q, pg, psize);
        } else if (path.equals("/api/state")) {
            body = host.stateJson();
        } else if (path.equals("/api/play")) {
            try {
                host.playIndex(Integer.parseInt(iStr));
            } catch (Exception e) {
            }
            body = "{\"ok\":true}";
        } else if (path.equals("/api/pause")) {
            host.togglePause();
            body = "{\"ok\":true}";
        } else if (path.equals("/api/next")) {
            host.nextSong();
            body = "{\"ok\":true}";
        } else if (path.equals("/api/prev")) {
            host.prevSong();
            body = "{\"ok\":true}";
        } else if (path.equals("/api/vol")) {
            int v = -1;
            try {
                String vs = param(query, "v");
                if (vs.length() > 0) v = Integer.parseInt(vs);
            } catch (Exception e) {
            }
            if (v >= 0) host.setVolume(v);
            body = "{\"ok\":true}";
        } else if (path.equals("/api/mode")) {
            host.setMode(m);
            body = "{\"ok\":true}";
        } else {
            body = "{\"ok\":false}";
        }

        byte[] data = body.getBytes("UTF-8");
        OutputStream out = c.getOutputStream();
        String hdr = "HTTP/1.1 200 OK\r\nContent-Type: " + type
                + "\r\nContent-Length: " + data.length
                + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n";
        out.write(hdr.getBytes("UTF-8"));
        out.write(data);
        out.flush();
    }

    static String param(String q, String k) {
        if (q == null) return "";
        for (String kv : q.split("&")) {
            int e = kv.indexOf('=');
            if (e > 0 && kv.substring(0, e).equals(k)) {
                try {
                    return URLDecoder.decode(kv.substring(e + 1), "UTF-8");
                } catch (Exception ex) {
                    return kv.substring(e + 1);
                }
            }
        }
        return "";
    }
}
