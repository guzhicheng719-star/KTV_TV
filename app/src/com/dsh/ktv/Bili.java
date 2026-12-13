package com.dsh.ktv;

import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** 极简 B 站接口：wbi 签名搜索 + 取播放地址（无需登录，720P 以下直链 mp4） */
public class Bili {

    static final String UA = "Mozilla/5.0 (Linux; Android 10; AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36";
    static final int[] TAB = {46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35, 27, 43,
            5, 49, 33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13, 37, 48, 7, 16, 24, 55, 40, 61,
            26, 17, 0, 1, 60, 51, 30, 4, 22, 25, 54, 21, 56, 59, 6, 63, 57, 62, 11, 36, 20, 34,
            44, 52};

    public static String cookie = "";

    static String imgKey = null;
    static String subKey = null;

    public static class Item {
        public String bvid;
        public String title;
        public String author;
        public int seconds;

        public String toString() {
            return title + "  ·  " + author + "  ·  " + fmt(seconds);
        }
    }

    static String fmt(int s) {
        return (s / 60) + ":" + String.format("%02d", s % 60);
    }

    static String http(String u) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setConnectTimeout(12000);
        c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Referer", "https://www.bilibili.com/");
        c.setRequestProperty("Origin", "https://www.bilibili.com");
        c.setRequestProperty("Accept", "application/json, text/plain, */*");
        if (cookie != null && cookie.length() > 0) {
            c.setRequestProperty("Cookie", cookie);
        }
        InputStream in = c.getInputStream();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        c.disconnect();
        return new String(bo.toByteArray(), "UTF-8");
    }

    static String md5(String s) throws Exception {
        MessageDigest md = MessageDigest.getInstance("MD5");
        byte[] d = md.digest(s.getBytes("UTF-8"));
        StringBuilder sb = new StringBuilder();
        for (byte b : d) sb.append(String.format("%02x", b & 0xff));
        return sb.toString();
    }

    static String enc(String s) {
        try {
            return java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20");
        } catch (Exception e) {
            return s;
        }
    }

    static synchronized void loadKeys() throws Exception {
        if (imgKey != null && subKey != null) return;
        JSONObject d = new JSONObject(http("https://api.bilibili.com/x/web-interface/nav"));
        JSONObject w = d.getJSONObject("data").getJSONObject("wbi_img");
        imgKey = name(w.getString("img_url"));
        subKey = name(w.getString("sub_url"));
    }

    static String name(String url) {
        String f = url.substring(url.lastIndexOf('/') + 1);
        return f.substring(0, f.indexOf('.'));
    }

    static String sign(Map<String, String> params) throws Exception {
        loadKeys();
        String raw = imgKey + subKey;
        StringBuilder mk = new StringBuilder();
        for (int i = 0; i < 32; i++) mk.append(raw.charAt(TAB[i]));
        TreeMap<String, String> sorted = new TreeMap<String, String>(params);
        sorted.put("wts", String.valueOf(System.currentTimeMillis() / 1000));
        StringBuilder q = new StringBuilder();
        for (Map.Entry<String, String> e : sorted.entrySet()) {
            String v = e.getValue();
            if (v == null) v = "";
            if (q.length() > 0) q.append('&');
            q.append(e.getKey()).append('=').append(enc(v));
        }
        String rid = md5(q.toString() + mk.toString());
        return q + "&w_rid=" + rid;
    }

    public static List<Item> search(String kw) throws Exception {
        Map<String, String> p = new HashMap<String, String>();
        p.put("search_type", "video");
        p.put("keyword", kw);
        p.put("page", "1");
        String body = http("https://api.bilibili.com/x/web-interface/wbi/search/type?" + sign(p));
        JSONObject d = new JSONObject(body);
        List<Item> out = new ArrayList<Item>();
        if (d.optInt("code", -1) != 0) {
            throw new Exception("搜索失败：" + d.optString("message"));
        }
        JSONArray arr = d.getJSONObject("data").optJSONArray("result");
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            Item it = new Item();
            it.bvid = o.optString("bvid");
            it.title = strip(o.optString("title"));
            it.author = o.optString("author");
            it.seconds = dur(o.optString("duration"));
            if (it.bvid.startsWith("BV")) out.add(it);
        }
        return out;
    }

    static int dur(String s) {
        try {
            String[] p = s.split(":");
            if (p.length == 2) return Integer.parseInt(p[0]) * 60 + Integer.parseInt(p[1]);
            if (p.length == 3) {
                return Integer.parseInt(p[0]) * 3600 + Integer.parseInt(p[1]) * 60
                        + Integer.parseInt(p[2]);
            }
            return Integer.parseInt(s);
        } catch (Exception e) {
            return 0;
        }
    }

    static String strip(String s) {
        String r = s.replaceAll("<[^>]+>", "");
        r = r.replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
                .replace("&quot;", "\"");
        return r;
    }

    public static class Play {
        public String url;
        public int quality;   // 16=360P 32=480P 64=720P 80=1080P
        public String qname;

        public String label() {
            if (quality >= 80) return "1080P";
            if (quality >= 74) return "1080P";
            if (quality >= 64) return "720P";
            if (quality >= 32) return "480P";
            return "360P";
        }
    }

    /** 取视频直链（mp4，含音轨）；带 Cookie 时尝试 1080P */
    public static Play playUrl(String bvid) throws Exception {
        String pl = http("https://api.bilibili.com/x/player/pagelist?bvid=" + bvid);
        JSONObject pj = new JSONObject(pl);
        String cid = pj.getJSONArray("data").getJSONObject(0).getString("cid");
        boolean login = cookie != null && cookie.length() > 0;
        Map<String, String> p = new HashMap<String, String>();
        p.put("bvid", bvid);
        p.put("cid", cid);
        p.put("qn", login ? "80" : "64");
        p.put("fnval", "0");
        p.put("fnver", "0");
        p.put("fourk", "0");
        p.put("platform", "html5");
        p.put("high_quality", "1");
        String body = http("https://api.bilibili.com/x/player/wbi/playurl?" + sign(p));
        JSONObject d = new JSONObject(body);
        if (d.optInt("code", -1) != 0) {
            throw new Exception("取地址失败：" + d.optString("message"));
        }
        JSONArray dl = d.getJSONObject("data").optJSONArray("durl");
        if (dl == null || dl.length() == 0) throw new Exception("该视频没有可用的直链");
        Play out = new Play();
        out.url = dl.getJSONObject(0).getString("url");
        out.quality = d.getJSONObject("data").optInt("quality", 64);
        out.qname = d.getJSONObject("data").optString("format", "mp4");
        return out;
    }

    public static Map<String, String> headers() {
        Map<String, String> h = new HashMap<String, String>();
        h.put("User-Agent", UA);
        h.put("Referer", "https://www.bilibili.com/");
        return h;
    }
}
