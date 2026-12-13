package com.dsh.ktv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.StateListDrawable;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

public class MainActivity extends Activity {

    static final String DIR = "/sdcard/KTV";

    Activity act = this;
    Handler ui = new Handler(Looper.getMainLooper());

    List<Song> all = new ArrayList<Song>();
    List<Song> shown = new ArrayList<Song>();
    List<Song> curList = new ArrayList<Song>();
    List<Bili.Item> results = new ArrayList<Bili.Item>();
    EditText filterBox;
    String query = "";
    String curCat = "全部";

    FrameLayout root;
    LinearLayout pageList, pageSearch;
    FrameLayout pagePlayer;
    FrameLayout pageQr;
    ImageView qrView;
    TextView qrUrlText;

    ListView listView, resView;
    TextView listTitle, playerTitle, playerTip, footer;
    TextView btnMode, btnNext;
    LinearLayout topBar;
    SurfaceView surface;
    EditText searchBox;

    SongAdapter adapter;
    ResAdapter resAdapter;

    MediaPlayer mp;
    boolean prepared = false;
    int curPos = -1;
    long duration = 0;
    int resumeAt = 0;

    String mode = "伴奏";
    String quality = "";
    String lastUrl = null;
    String lanUrl = "";

    LanServer server;
    AudioManager am;

    static class Song {
        String name, singer, cat;

        Song(String n, String s, String c) {
            name = n;
            singer = s;
            cat = c;
        }

        String label() {
            return name + (singer.length() > 0 ? " - " + singer : "");
        }
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        ensureStorage();
        new File(DIR).mkdirs();
        am = (AudioManager) getSystemService(AUDIO_SERVICE);

        enableOldTls();
        Bili.cookie = prefs().getString("cookie", "");
        loadSongs();
        buildUi();
        showList();
        startLan();
    }

    /** 6.0+ 才需要运行时申请存储权限；用反射避免低版本 ART 校验失败 */
    void ensureStorage() {
        if (android.os.Build.VERSION.SDK_INT < 23) return;
        try {
            java.lang.reflect.Method check = android.content.Context.class
                    .getMethod("checkSelfPermission", String.class);
            int r = (Integer) check.invoke(this, android.Manifest.permission.WRITE_EXTERNAL_STORAGE);
            if (r != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                java.lang.reflect.Method req = android.app.Activity.class
                        .getMethod("requestPermissions", String[].class, int.class);
                req.invoke(this, new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
            }
        } catch (Throwable t) {
        }
    }

    /** Android 4.x 默认不启用 TLS1.2，这里手动放开 */
    void enableOldTls() {
        if (android.os.Build.VERSION.SDK_INT >= 21) return;
        try {
            final javax.net.ssl.SSLContext ctx = javax.net.ssl.SSLContext.getInstance("TLS");
            ctx.init(null, null, null);
            final javax.net.ssl.SSLSocketFactory d = ctx.getSocketFactory();
            javax.net.ssl.HttpsURLConnection.setDefaultSSLSocketFactory(
                    new javax.net.ssl.SSLSocketFactory() {
                        public String[] getDefaultCipherSuites() {
                            return d.getDefaultCipherSuites();
                        }

                        public String[] getSupportedCipherSuites() {
                            return d.getSupportedCipherSuites();
                        }

                        public java.net.Socket createSocket(java.net.Socket s, String host, int port,
                                                            boolean autoClose) throws java.io.IOException {
                            java.net.Socket so = d.createSocket(s, host, port, autoClose);
                            enable(so);
                            return so;
                        }

                        public java.net.Socket createSocket(String host, int port)
                                throws java.io.IOException {
                            java.net.Socket so = d.createSocket(host, port);
                            enable(so);
                            return so;
                        }

                        public java.net.Socket createSocket(String host, int port,
                                                            java.net.InetAddress localHost,
                                                            int localPort) throws java.io.IOException {
                            java.net.Socket so = d.createSocket(host, port, localHost, localPort);
                            enable(so);
                            return so;
                        }

                        public java.net.Socket createSocket(java.net.InetAddress host, int port)
                                throws java.io.IOException {
                            java.net.Socket so = d.createSocket(host, port);
                            enable(so);
                            return so;
                        }

                        public java.net.Socket createSocket(java.net.InetAddress address, int port,
                                                            java.net.InetAddress localAddress,
                                                            int localPort) throws java.io.IOException {
                            java.net.Socket so = d.createSocket(address, port, localAddress, localPort);
                            enable(so);
                            return so;
                        }
                    });
        } catch (Throwable t) {
        }
    }

    void enable(java.net.Socket s) {
        try {
            ((javax.net.ssl.SSLSocket) s).setEnabledProtocols(
                    new String[]{"TLSv1.2", "TLSv1.1", "TLSv1"});
        } catch (Throwable t) {
        }
    }

    SharedPreferences prefs() {
        return getSharedPreferences("ktv", MODE_PRIVATE);
    }

    void loadSongs() {
        try {
            InputStream in = getAssets().open("songs.json");
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            JSONObject o = new JSONObject(new String(bo.toByteArray(), "UTF-8"));
            JSONArray arr = o.getJSONArray("songs");
            for (int i = 0; i < arr.length(); i++) {
                JSONObject s = arr.getJSONObject(i);
                all.add(new Song(s.optString("n"), s.optString("s"), s.optString("c")));
            }
        } catch (Exception e) {
            toast("歌单读取失败：" + e.getMessage());
        }
    }

    List<String> cats() {
        List<String> c = new ArrayList<String>();
        c.add("全部");
        for (Song s : all) if (!c.contains(s.cat)) c.add(s.cat);
        return c;
    }

    // ---------------- 样式工具 ----------------

    @SuppressWarnings("deprecation")
    void bg(View v, android.graphics.drawable.Drawable d) {
        if (android.os.Build.VERSION.SDK_INT >= 16) v.setBackground(d);
        else v.setBackgroundDrawable(d);
    }

    int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    GradientDrawable round(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }

    GradientDrawable roundStroke(int color, int radius, int stroke) {
        GradientDrawable g = round(color, radius);
        g.setStroke(dp(1), stroke);
        return g;
    }

    /** 焦点态的背景 */
    StateListDrawable focusable(int normal, int focused, int radius) {
        StateListDrawable d = new StateListDrawable();
        d.addState(new int[]{android.R.attr.state_focused}, round(focused, radius));
        d.addState(new int[]{android.R.attr.state_pressed}, round(focused, radius));
        d.addState(new int[]{}, round(normal, radius));
        return d;
    }

    void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    // ---------------- 界面 ----------------

    void buildUi() {
        root = new FrameLayout(this);
        GradientDrawable pageBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF0b0918, 0xFF171029});
        bg(root, pageBg);
        setContentView(root);

        pageList = new LinearLayout(this);
        pageList.setOrientation(LinearLayout.VERTICAL);
        pageList.setPadding(dp(34), dp(22), dp(34), dp(12));

        // 顶部
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout brand = new LinearLayout(this);
        brand.setOrientation(LinearLayout.VERTICAL);
        TextView logo = new TextView(this);
        logo.setText("K歌TV");
        logo.setTextColor(Color.WHITE);
        logo.setTextSize(24);
        if (android.os.Build.VERSION.SDK_INT >= 21) logo.setLetterSpacing(0.08f);
        brand.addView(logo);
        TextView sub = new TextView(this);
        sub.setText("老歌卡拉OK · 在线伴奏");
        sub.setTextColor(Color.parseColor("#7d76a6"));
        sub.setTextSize(12);
        brand.addView(sub);
        brand.setPadding(0, 0, dp(26), 0);
        head.addView(brand);

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout catBar = new LinearLayout(this);
        catBar.setOrientation(LinearLayout.HORIZONTAL);
        for (final String c : cats()) {
            TextView bt = new TextView(this);
            bt.setText(c);
            bt.setTextSize(15);
            bt.setTextColor(Color.WHITE);
            bt.setGravity(Gravity.CENTER);
            bt.setPadding(dp(18), 0, dp(18), 0);
            bg(bt, focusable(0x2AFFFFFF, 0xFF6C4CE0, 11));
            bt.setFocusable(true);
            bt.setClickable(true);
            bt.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    filter(c);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
            lp.rightMargin = dp(8);
            catBar.addView(bt, lp);
        }
        hs.addView(catBar);
        head.addView(hs, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView sb = pill("搜索");
        sb.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showSearch();
            }
        });
        head.addView(sb, new LinearLayout.LayoutParams(dp(96), dp(40)));
        TextView cfg = pill("设置");
        cfg.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showSettings();
            }
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(96), dp(40));
        clp.leftMargin = dp(8);
        head.addView(cfg, clp);

        TextView qb = pill("二维码");
        qb.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showQr();
            }
        });
        LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(dp(96), dp(40));
        qlp.leftMargin = dp(8);
        head.addView(qb, qlp);
        pageList.addView(head);

        filterBox = new EditText(this);
        filterBox.setHint("搜本库：歌名 / 歌手");
        filterBox.setSingleLine(true);
        filterBox.setTextSize(15);
        filterBox.setTextColor(Color.WHITE);
        filterBox.setHintTextColor(Color.parseColor("#6f6a90"));
        bg(filterBox, roundStroke(0x22FFFFFF, 10, 0x22FFFFFF));
        filterBox.setPadding(dp(14), 0, dp(14), 0);
        filterBox.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void onTextChanged(CharSequence s, int a, int b, int c) {
                query = s.toString().trim();
                applyFilter();
            }

            public void afterTextChanged(android.text.Editable s) {
            }
        });
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(dp(320), dp(42));
        flp.topMargin = dp(12);
        pageList.addView(filterBox, flp);

        listTitle = new TextView(this);
        listTitle.setTextColor(Color.parseColor("#9d96c4"));
        listTitle.setTextSize(13);
        listTitle.setPadding(dp(4), dp(14), 0, dp(8));
        pageList.addView(listTitle);

        listView = new ListView(this);
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setSelector(new android.graphics.drawable.ColorDrawable(0));
        listView.setCacheColorHint(0);
        listView.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            public void onItemClick(android.widget.AdapterView<?> p, View v, int i, long id) {
                playSong(shown.get(i), shown, i, 0);
            }
        });
        listView.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            public void onItemSelected(android.widget.AdapterView<?> p, View v, int i, long id) {
                if (adapter != null) adapter.setSel(i);
            }

            public void onNothingSelected(android.widget.AdapterView<?> p) {
            }
        });
        listView.setOnItemLongClickListener(new android.widget.AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(android.widget.AdapterView<?> p, View v, int i, long id) {
                download(shown.get(i));
                return true;
            }
        });
        pageList.addView(listView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        footer = new TextView(this);
        footer.setTextColor(Color.parseColor("#6f6a90"));
        footer.setTextSize(12);
        footer.setPadding(dp(4), dp(8), 0, 0);
        pageList.addView(footer);

        // 搜索页
        pageSearch = new LinearLayout(this);
        pageSearch.setOrientation(LinearLayout.VERTICAL);
        pageSearch.setPadding(dp(34), dp(22), dp(34), dp(12));
        pageSearch.setVisibility(View.GONE);

        LinearLayout srow = new LinearLayout(this);
        srow.setOrientation(LinearLayout.HORIZONTAL);
        searchBox = new EditText(this);
        searchBox.setHint("输入歌名 / 歌手，回车搜索");
        searchBox.setSingleLine(true);
        searchBox.setTextColor(Color.WHITE);
        searchBox.setHintTextColor(Color.parseColor("#7d78a0"));
        searchBox.setTextSize(17);
        bg(searchBox, roundStroke(0x22FFFFFF, 11, 0x33FFFFFF));
        searchBox.setPadding(dp(16), 0, dp(16), 0);
        TextView go = pill("搜索");
        go.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                doSearch(searchBox.getText().toString().trim());
            }
        });
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(dp(100), dp(48));
        glp.leftMargin = dp(10);
        srow.addView(searchBox, new LinearLayout.LayoutParams(0, dp(48), 1));
        srow.addView(go, glp);
        pageSearch.addView(srow);

        TextView shint = new TextView(this);
        shint.setText("返回键回歌单");
        shint.setTextColor(Color.parseColor("#6f6a90"));
        shint.setTextSize(12);
        shint.setPadding(dp(4), dp(10), 0, dp(6));
        pageSearch.addView(shint);

        resView = new ListView(this);
        resView.setDivider(null);
        resView.setSelector(new android.graphics.drawable.ColorDrawable(0));
        resView.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            public void onItemClick(android.widget.AdapterView<?> p, View v, int i, long id) {
                playResult(results.get(i));
            }
        });
        pageSearch.addView(resView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        // 播放页
        pagePlayer = new FrameLayout(this);
        pagePlayer.setVisibility(View.GONE);
        pagePlayer.setBackgroundColor(Color.BLACK);
        pagePlayer.setFocusable(true);
        pagePlayer.setFocusableInTouchMode(true);

        surface = new SurfaceView(this);
        pagePlayer.addView(surface, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        playerTip = new TextView(this);
        playerTip.setTextColor(Color.parseColor("#d9d3ff"));
        playerTip.setTextSize(20);
        playerTip.setGravity(Gravity.CENTER);
        pagePlayer.addView(playerTip, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER));

        // 左上角：短暂显示歌名
        playerTitle = new TextView(this);
        playerTitle.setTextColor(Color.WHITE);
        playerTitle.setTextSize(19);
        playerTitle.setPadding(dp(16), dp(8), dp(16), dp(8));
        bg(playerTitle, round(0x66000000, 12));
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = dp(28);
        tlp.topMargin = dp(22);
        pagePlayer.addView(playerTitle, tlp);

        // 右上角：小按钮
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        btnMode = pill("伴奏");
        btnMode.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                switchMode("伴奏".equals(mode) ? "原唱" : "伴奏");
            }
        });
        btnNext = pill("下一首");
        btnNext.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                nextSong();
            }
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(88), dp(36));
        blp.rightMargin = dp(8);
        topBar.addView(btnMode, blp);
        topBar.addView(btnNext, new LinearLayout.LayoutParams(dp(88), dp(36)));
        FrameLayout.LayoutParams bar = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bar.gravity = Gravity.TOP | Gravity.RIGHT;
        bar.topMargin = dp(20);
        bar.rightMargin = dp(24);
        pagePlayer.addView(topBar, bar);

        // 二维码页
        pageQr = new FrameLayout(this);
        pageQr.setBackgroundColor(0xEE0b0918);
        pageQr.setVisibility(View.GONE);
        pageQr.setFocusable(true);
        pageQr.setClickable(true);
        pageQr.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                pageQr.setVisibility(View.GONE);
                listView.requestFocus();
            }
        });

        LinearLayout qbox = new LinearLayout(this);
        qbox.setOrientation(LinearLayout.VERTICAL);
        qbox.setGravity(Gravity.CENTER);
        qbox.setPadding(0, dp(30), 0, dp(10));

        TextView qt = new TextView(this);
        qt.setText("手机扫码点歌");
        qt.setTextColor(Color.WHITE);
        qt.setTextSize(22);
        qt.setGravity(Gravity.CENTER);
        qt.setPadding(0, 0, 0, dp(14));
        qbox.addView(qt);

        qrView = new ImageView(this);
        qbox.addView(qrView, new LinearLayout.LayoutParams(dp(420), dp(420)));

        qrUrlText = new TextView(this);
        qrUrlText.setTextColor(Color.parseColor("#b9b2e0"));
        qrUrlText.setTextSize(15);
        qrUrlText.setGravity(Gravity.CENTER);
        qrUrlText.setPadding(0, dp(16), 0, 0);
        qbox.addView(qrUrlText);

        FrameLayout.LayoutParams qcl = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qcl.gravity = Gravity.CENTER;
        pageQr.addView(qbox, qcl);

        root.addView(pageQr, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        root.addView(pageList, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(pageSearch, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(pagePlayer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        surface.getHolder().addCallback(new SurfaceHolder.Callback() {
            public void surfaceCreated(SurfaceHolder h) {
                if (mp != null) mp.setDisplay(h);
            }

            public void surfaceChanged(SurfaceHolder h, int f, int w, int ht) {
            }

            public void surfaceDestroyed(SurfaceHolder h) {
            }
        });
    }

    TextView pill(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(14);
        t.setTextColor(Color.WHITE);
        t.setGravity(Gravity.CENTER);
        bg(t, focusable(0x2AFFFFFF, 0xFF6C4CE0, 11));
        t.setFocusable(true);
        t.setClickable(true);
        return t;
    }

    void filter(String cat) {
        curCat = cat;
        applyFilter();
    }

    void applyFilter() {
        shown.clear();
        for (Song s : all) {
            if (!"全部".equals(curCat) && !curCat.equals(s.cat)) continue;
            if (query.length() > 0 && !s.name.contains(query) && !s.singer.contains(query)) continue;
            shown.add(s);
        }
        listTitle.setText(curCat + "   ·   " + shown.size() + " 首"
                + (query.length() > 0 ? "（搜：" + query + "）" : ""));
        adapter = new SongAdapter(shown);
        listView.setAdapter(adapter);
        listView.setSelection(0);
    }

    void showList() {
        pageList.setVisibility(View.VISIBLE);
        pageSearch.setVisibility(View.GONE);
        pagePlayer.setVisibility(View.GONE);
        filter("全部");
        listView.requestFocus();
        listView.setSelection(0);
        updateFooter();
    }

    void showSearch() {
        pageList.setVisibility(View.GONE);
        pageSearch.setVisibility(View.VISIBLE);
        pagePlayer.setVisibility(View.GONE);
        searchBox.requestFocus();
    }

    void showQr() {
        if (lanUrl == null || lanUrl.length() == 0) {
            toast("手机遥控服务没启动，检查 WiFi");
            return;
        }
        try {
            boolean[][] m = QRGen.encode(lanUrl, 0);
            int quiet = 4;
            int n = m.length;
            int maxPx = Math.min(getResources().getDisplayMetrics().widthPixels,
                    getResources().getDisplayMetrics().heightPixels);
            int side = (int) (maxPx * 0.56);
            int scale = Math.max(3, side / (n + quiet * 2));
            int size = (n + quiet * 2) * scale;
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            for (int y = 0; y < size; y++)
                for (int x = 0; x < size; x++) bmp.setPixel(x, y, 0xFFFFFFFF);
            for (int y = 0; y < n; y++) {
                for (int x = 0; x < n; x++) {
                    if (!m[y][x]) continue;
                    int px0 = (x + quiet) * scale, py0 = (y + quiet) * scale;
                    for (int dy = 0; dy < scale; dy++)
                        for (int dx = 0; dx < scale; dx++)
                            bmp.setPixel(px0 + dx, py0 + dy, 0xFF111111);
                }
            }
            qrView.getLayoutParams().width = size;
            qrView.getLayoutParams().height = size;
            qrView.requestLayout();
            qrView.setImageBitmap(bmp);
            qrUrlText.setText(lanUrl + "\n手机连同一个 WiFi 扫码点歌 · 按返回关闭");
        } catch (Exception e) {
            qrUrlText.setText("二维码生成失败：" + e.getMessage());
        }
        pageList.setVisibility(View.GONE);
        pageSearch.setVisibility(View.GONE);
        pagePlayer.setVisibility(View.GONE);
        pageQr.setVisibility(View.VISIBLE);
        pageQr.requestFocus();
    }

    void updateFooter() {
        String s = "方向键选歌 · OK 播放 · 长按 OK 缓存 · 菜单键 搜索";
        if (lanUrl.length() > 0) s = "手机遥控：" + lanUrl + "   ·   " + s;
        footer.setText(s);
    }

    class SongAdapter extends BaseAdapter {
        List<Song> data;
        int sel = 0;

        SongAdapter(List<Song> d) {
            data = d;
        }

        void setSel(int i) {
            if (sel == i) return;
            sel = i;
            notifyDataSetChanged();
        }

        public int getCount() {
            return data.size();
        }

        public Object getItem(int i) {
            return data.get(i);
        }

        public long getItemId(int i) {
            return i;
        }

        public View getView(int i, View v, ViewGroup p) {
            LinearLayout ll;
            if (v == null) {
                ll = new LinearLayout(act);
                ll.setOrientation(LinearLayout.HORIZONTAL);
                ll.setGravity(Gravity.CENTER_VERTICAL);
                ll.setPadding(dp(20), dp(13), dp(20), dp(13));
                TextView a = new TextView(act);
                a.setTextSize(20);
                a.setTextColor(Color.WHITE);
                a.setTag("a");
                ll.addView(a, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                TextView bb = new TextView(act);
                bb.setTextSize(14);
                bb.setTextColor(Color.parseColor("#9b95bf"));
                bb.setTag("b");
                ll.addView(bb, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            } else {
                ll = (LinearLayout) v;
            }
            Song s = data.get(i);
            ((TextView) ll.findViewWithTag("a")).setText(s.name);
            ((TextView) ll.findViewWithTag("b")).setText(s.singer);
            boolean on = i == sel;
            GradientDrawable rowBg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    on ? new int[]{0xFF6C4CE0, 0x005531C8}
                            : new int[]{0x00000000, 0x00000000});
            rowBg.setCornerRadius(dp(12));
            bg(ll, new InsetDrawable(rowBg, 0, dp(2), 0, dp(2)));
            return ll;
        }
    }

    class ResAdapter extends BaseAdapter {
        int sel = 0;

        public int getCount() {
            return results.size();
        }

        public Object getItem(int i) {
            return results.get(i);
        }

        public long getItemId(int i) {
            return i;
        }

        public View getView(int i, View v, ViewGroup p) {
            LinearLayout ll;
            if (v == null) {
                ll = new LinearLayout(act);
                ll.setOrientation(LinearLayout.VERTICAL);
                ll.setPadding(dp(18), dp(12), dp(18), dp(12));
                TextView t = new TextView(act);
                t.setTextColor(Color.WHITE);
                t.setTextSize(16);
                t.setSingleLine(true);
                t.setEllipsize(android.text.TextUtils.TruncateAt.END);
                t.setTag("t");
                ll.addView(t);
                TextView m = new TextView(act);
                m.setTextColor(Color.parseColor("#8f87bb"));
                m.setTextSize(12);
                m.setTag("m");
                ll.addView(m);
            } else {
                ll = (LinearLayout) v;
            }
            Bili.Item it = results.get(i);
            ((TextView) ll.findViewWithTag("t")).setText(it.title);
            ((TextView) ll.findViewWithTag("m")).setText(it.author + "  ·  " + Bili.fmt(it.seconds));
            return ll;
        }
    }

    // ---------------- 设置 ----------------

    void showSettings() {
        final EditText et = new EditText(this);
        et.setText(Bili.cookie);
        et.setTextSize(14);
        et.setHint("可选：粘贴 B 站 Cookie（含 SESSDATA）解锁 1080P");
        et.setInputType(InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        et.setMinLines(3);
        new AlertDialog.Builder(this)
                .setTitle("画质设置")
                .setMessage("不填也能用，最高 720P。\n填上登录后的 Cookie 可解锁 1080P（部分视频有）。")
                .setView(et)
                .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        Bili.cookie = et.getText().toString().trim();
                        prefs().edit().putString("cookie", Bili.cookie).commit();
                        toast(Bili.cookie.length() > 0 ? "已保存，优先 1080P" : "已清空");
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    // ---------------- 搜索 ----------------

    void doSearch(final String kw) {
        if (kw.length() == 0) return;
        toast("搜索中…");
        new Thread(new Runnable() {
            public void run() {
                try {
                    final List<Bili.Item> r = Bili.search(kw + " " + mode);
                    ui.post(new Runnable() {
                        public void run() {
                            results = r;
                            resAdapter = new ResAdapter();
                            resView.setAdapter(resAdapter);
                            resView.setSelection(0);
                            if (r.isEmpty()) toast("没搜到，换个关键词");
                        }
                    });
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        public void run() {
                            toast("搜索出错：" + e.getMessage());
                        }
                    });
                }
            }
        }).start();
    }

    // ---------------- 播放 ----------------

    void playSong(final Song s, List<Song> list, int pos, int from) {
        curList = list;
        curPos = pos;
        resumeAt = from;
        openPlayer(s.label(), "正在查找" + mode + "…");
        new Thread(new Runnable() {
            public void run() {
                try {
                    File local = localFile(s);
                    if (local.exists() && local.length() > 1024 * 1024) {
                        start(local.getAbsolutePath(), null, s.label(), "本地", from);
                        return;
                    }
                    String who = s.singer.length() > 0 ? " " + s.singer : "";
                    List<Bili.Item> r = Bili.search(s.name + who + " " + mode);
                    if ("伴奏".equals(mode)) {
                        if (r.isEmpty()) r = Bili.search(s.name + who + " 纯伴奏");
                        if (r.isEmpty()) r = Bili.search(s.name + " 卡拉OK");
                    } else {
                        if (r.isEmpty()) r = Bili.search(s.name + who + " 原版MV");
                        if (r.isEmpty()) r = Bili.search(s.name + " 原唱");
                    }
                    if (r.isEmpty()) r = Bili.search(s.name);
                    if (r.isEmpty()) throw new Exception("没找到这首歌的" + mode);
                    ui.post(new Runnable() {
                        public void run() {
                            playerTip.setText("正在解析播放地址…");
                        }
                    });
                    List<Bili.Item> sorted = new ArrayList<Bili.Item>(r);
                    Collections.sort(sorted, new java.util.Comparator<Bili.Item>() {
                        public int compare(Bili.Item a, Bili.Item b) {
                            return score(b) - score(a);
                        }
                    });
                    Bili.Play p = null;
                    Bili.Item best = null;
                    int tries = 0;
                    for (Bili.Item it : sorted) {
                        if (score(it) < -5) continue;
                        if (tries++ >= 5) break;
                        try {
                            Bili.Play q = Bili.playUrl(it.bvid);
                            if (lastUrl != null && lastUrl.equals(q.url)) continue;
                            if (p == null || q.quality > p.quality) {
                                p = q;
                                best = it;
                            }
                        } catch (Exception ignore) {
                        }
                        if (p != null && p.quality >= 80) break;
                    }
                    if (p == null) throw new Exception("没找到可播放的源");
                    lastUrl = p.url;
                    start(p.url, Bili.headers(), s.label(), p.label(), from);
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        public void run() {
                            playerTip.setText("播放失败：" + e.getMessage() + "\n按返回退出");
                            toast(e.getMessage());
                        }
                    });
                }
            }
        }).start();
    }

    void playResult(final Bili.Item it) {
        openPlayer(it.title, "正在解析播放地址…");
        new Thread(new Runnable() {
            public void run() {
                try {
                    Bili.Play p = Bili.playUrl(it.bvid);
                    start(p.url, Bili.headers(), it.title, p.label(), 0);
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        public void run() {
                            playerTip.setText("播放失败：" + e.getMessage());
                        }
                    });
                }
            }
        }).start();
    }

    static final String[] BAD = {"教学", "教程", "吉他", "尤克里里", "简谱", "和弦", "指弹",
            "弹奏", "示范", "讲解", "解析", "钢琴", "电子琴", "古筝", "二胡", "萨克斯", "笛子",
            "口琴", "广场舞", "DJ", "dj", "谱子", "曲谱", "前奏", "动态谱", "视唱", "练唱"};

    int score(Bili.Item it) {
        String t = it.title;
        int s = 0;
        boolean acc = t.contains("伴奏") || t.contains("卡拉OK") || t.contains("KTV")
                || t.contains("ktv") || t.contains("伴唱") || t.contains("无人声");
        boolean orig = t.contains("原唱") || t.contains("原版") || t.contains("官方")
                || t.contains("MTV") || t.contains("mv") || t.contains("MV")
                || t.contains("现场") || t.contains("演唱会");
        if ("伴奏".equals(mode)) {
            if (acc) s += 10;
            if (t.contains("纯伴奏") || t.contains("无人声")) s += 4;
            if (orig) s -= 9;
        } else {
            if (orig) s += 10;
            if (acc) s -= 12;
            if (t.contains("原唱")) s += 4;
        }
        if (t.contains("1080") || t.contains("4K") || t.contains("高清")) s += 2;
        for (String b : BAD) if (t.contains(b)) s -= 10;
        if (it.seconds < 100 || it.seconds > 480) s -= 8;
        if (Math.abs(it.seconds - 240) < 70) s += 2;
        return s;
    }

    Bili.Item pick(List<Bili.Item> r) {
        Bili.Item best = null;
        int bs = -9999;
        for (Bili.Item it : r) {
            int s = score(it);
            if (s > bs) {
                bs = s;
                best = it;
            }
        }
        return best == null ? r.get(0) : best;
    }

    File localFile(Song s) {
        return new File(DIR, (s.name + "-" + s.singer).replaceAll("[\\\\/:*?\"<>|]", "_") + ".mp4");
    }

    void start(final String url, final Map<String, String> headers, final String title,
               final String q, final int from) {
        ui.post(new Runnable() {
            public void run() {
                showHud(title + "   ·   " + q + "   ·   " + mode);
                playerTip.setText("");
                prepared = false;
                try {
                    if (mp != null) mp.release();
                    mp = new MediaPlayer();
                    if (url.startsWith("http")) {
                        mp.setDataSource(act, Uri.parse(url), headers);
                    } else {
                        mp.setDataSource(url);
                    }
                    mp.setDisplay(surface.getHolder());
                    mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                        public void onPrepared(MediaPlayer p) {
                            prepared = true;
                            duration = p.getDuration();
                            if (from > 0) p.seekTo(from);
                            p.start();
                            playerTip.setText("");
                            tick();
                        }
                    });
                    mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                        public void onCompletion(MediaPlayer p) {
                            nextSong();
                        }
                    });
                    mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                        public boolean onError(MediaPlayer p, int w, int e) {
                            playerTip.setText("播放出错（" + w + "/" + e + "）\n按返回换一首");
                            return true;
                        }
                    });
                    mp.prepareAsync();
                } catch (Exception e) {
                    playerTip.setText("播放失败：" + e.getMessage());
                }
            }
        });
    }

    /** 左上角短暂显示歌名，4 秒后自动淡出 */
    void showHud(String text) {
        playerTitle.setText(text);
        playerTitle.setVisibility(View.VISIBLE);
        playerTitle.setAlpha(1f);
        ui.removeCallbacks(hideHud);
        ui.postDelayed(hideHud, 4000);
    }

    Runnable hideHud = new Runnable() {
        public void run() {
            if (android.os.Build.VERSION.SDK_INT >= 16) {
                playerTitle.animate().alpha(0f).setDuration(500).withEndAction(new Runnable() {
                    public void run() {
                        playerTitle.setVisibility(View.GONE);
                    }
                }).start();
            } else {
                playerTitle.setVisibility(View.GONE);
            }
        }
    };

    void tick() {
        if (mp == null || !prepared) return;
        ui.postDelayed(new Runnable() {
            public void run() {
                tick();
            }
        }, 800);
    }

    void openPlayer(String title, String tip) {
        pageList.setVisibility(View.GONE);
        pageSearch.setVisibility(View.GONE);
        pagePlayer.setVisibility(View.VISIBLE);
        showHud(title);
        playerTip.setText(tip);
        pagePlayer.requestFocus();
    }

    int position() {
        try {
            return mp != null && prepared ? mp.getCurrentPosition() : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    void nextSong() {
        if (curList.isEmpty()) return;
        int i = (curPos + 1) % curList.size();
        playSong(curList.get(i), curList, i, 0);
    }

    void prevSong() {
        if (curList.isEmpty()) return;
        int i = (curPos - 1 + curList.size()) % curList.size();
        playSong(curList.get(i), curList, i, 0);
    }

    void switchMode(String m) {
        if (m == null || m.length() == 0) m = "伴奏".equals(mode) ? "原唱" : "伴奏";
        if (m.equals(mode)) return;
        mode = m;
        btnMode.setText(mode);
        if (pagePlayer.getVisibility() == View.VISIBLE && curPos >= 0 && curPos < curList.size()) {
            int pos = position();
            playSong(curList.get(curPos), curList, curPos, pos);
            toast("切换到" + mode);
        } else {
            toast("已切换到" + mode);
        }
    }

    // ---------------- 缓存 ----------------

    void download(final Song s) {
        final File out = localFile(s);
        toast("开始缓存：" + s.name);
        new Thread(new Runnable() {
            public void run() {
                try {
                    List<Bili.Item> r = Bili.search(s.name + " " + mode);
                    if (r.isEmpty()) throw new Exception("没搜到");
                    Bili.Play p = Bili.playUrl(pick(r).bvid);
                    HttpURLConnection c = (HttpURLConnection) new URL(p.url).openConnection();
                    for (Map.Entry<String, String> e : Bili.headers().entrySet()) {
                        c.setRequestProperty(e.getKey(), e.getValue());
                    }
                    InputStream in = c.getInputStream();
                    FileOutputStream fo = new FileOutputStream(out);
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) > 0) fo.write(buf, 0, n);
                    fo.close();
                    in.close();
                    final long sz = out.length() / 1024 / 1024;
                    ui.post(new Runnable() {
                        public void run() {
                            toast("已缓存到 /sdcard/KTV（" + sz + "MB）");
                        }
                    });
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        public void run() {
                            toast("缓存失败：" + e.getMessage());
                        }
                    });
                }
            }
        }).start();
    }

    // ---------------- 局域网 ----------------

    void startLan() {
        try {
            InputStream in = getAssets().open("remote.html");
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            String html = new String(bo.toByteArray(), "UTF-8");

            server = new LanServer(new LanServer.Host() {
                public String stateJson() {
                    return stateJsonNow();
                }

                public String songsJson(String q, int page, int pageSize) {
                    return songsJsonNow(q, page, pageSize);
                }

                public void playIndex(final int i) {
                    ui.post(new Runnable() {
                        public void run() {
                            if (i >= 0 && i < all.size()) playSong(all.get(i), all, i, 0);
                        }
                    });
                }

                public void togglePause() {
                    ui.post(new Runnable() {
                        public void run() {
                            if (mp != null && prepared) {
                                if (mp.isPlaying()) mp.pause();
                                else mp.start();
                            }
                        }
                    });
                }

                public void nextSong() {
                    ui.post(new Runnable() {
                        public void run() {
                            MainActivity.this.nextSong();
                        }
                    });
                }

                public void prevSong() {
                    ui.post(new Runnable() {
                        public void run() {
                            MainActivity.this.prevSong();
                        }
                    });
                }

                public void setVolume(final int percent) {
                    ui.post(new Runnable() {
                        public void run() {
                            try {
                                int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                                am.setStreamVolume(AudioManager.STREAM_MUSIC,
                                        Math.max(0, Math.min(max, max * percent / 100)), 0);
                            } catch (Exception e) {
                            }
                        }
                    });
                }

                public void setMode(final String m) {
                    ui.post(new Runnable() {
                        public void run() {
                            switchMode(m);
                        }
                    });
                }
            }, html);
            int p = server.start();
            if (p > 0) {
                lanUrl = "http://" + localIp() + ":" + p;
                updateFooter();
            }
        } catch (Exception e) {
            lanUrl = "";
        }
    }

    String stateJsonNow() {
        try {
            JSONObject o = new JSONObject();
            o.put("playing", mp != null && prepared && mp.isPlaying());
            o.put("title", curPos >= 0 && curPos < curList.size() ? curList.get(curPos).label() : "");
            o.put("mode", mode);
            o.put("quality", quality);
            try {
                o.put("volume", am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100
                        / Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)));
            } catch (Exception e) {
                o.put("volume", 0);
            }
            o.put("lan", lanUrl);
            return o.toString();
        } catch (Exception e) {
            return "{}";
        }
    }

    String songsJsonNow(String q, int page, int pageSize) {
        try {
            String k = q == null ? "" : q.trim();
            List<Integer> hits = new ArrayList<Integer>();
            for (int i = 0; i < all.size(); i++) {
                Song s = all.get(i);
                if (k.length() > 0 && !s.name.contains(k) && !s.singer.contains(k)) continue;
                hits.add(i);
            }
            JSONArray arr = new JSONArray();
            int from = (page - 1) * pageSize;
            for (int i = from; i < hits.size() && arr.length() < pageSize; i++) {
                int idx = hits.get(i);
                Song s = all.get(idx);
                JSONObject o = new JSONObject();
                o.put("i", idx);
                o.put("n", s.name);
                o.put("s", s.singer);
                o.put("c", s.cat);
                arr.put(o);
            }
            JSONObject out = new JSONObject();
            out.put("songs", arr);
            out.put("total", hits.size());
            out.put("page", page);
            return out.toString();
        } catch (Exception e) {
            return "{\"songs\":[]}";
        }
    }

    String localIp() {
        try {
            List<NetworkInterface> ifs = Collections.list(NetworkInterface.getNetworkInterfaces());
            for (NetworkInterface ni : ifs) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a instanceof Inet4Address) {
                        String ip = a.getHostAddress();
                        if (ip.startsWith("192.") || ip.startsWith("10.") || ip.startsWith("172.")) {
                            return ip;
                        }
                    }
                }
            }
        } catch (Exception e) {
        }
        return "127.0.0.1";
    }

    // ---------------- 按键 ----------------

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        if (pagePlayer.getVisibility() == View.VISIBLE) {
            boolean onBar = btnMode.isFocused() || btnNext.isFocused();
            if (onBar) {
                if (code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_BACK) {
                    pagePlayer.requestFocus();
                    return true;
                }
                if (code == KeyEvent.KEYCODE_MENU) {
                    switchMode("伴奏".equals(mode) ? "原唱" : "伴奏");
                    return true;
                }
                return super.onKeyDown(code, e);
            }
            if (code == KeyEvent.KEYCODE_DPAD_UP) {
                btnMode.requestFocus();
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER
                    || code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
                if (mp != null && prepared) {
                    if (mp.isPlaying()) mp.pause();
                    else mp.start();
                }
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_LEFT && mp != null && prepared) {
                mp.seekTo(Math.max(0, mp.getCurrentPosition() - 10000));
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_RIGHT && mp != null && prepared) {
                mp.seekTo(Math.min((int) duration, mp.getCurrentPosition() + 10000));
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_DOWN) {
                nextSong();
                return true;
            }
        }
        if (code == KeyEvent.KEYCODE_MENU) {
            if (pagePlayer.getVisibility() == View.VISIBLE) {
                switchMode("伴奏".equals(mode) ? "原唱" : "伴奏");
            } else if (pageList.getVisibility() == View.VISIBLE) {
                showSearch();
            } else {
                showList();
            }
            return true;
        }
        return super.onKeyDown(code, e);
    }

    @Override
    public void onBackPressed() {
        if (pageQr.getVisibility() == View.VISIBLE) {
            pageQr.setVisibility(View.GONE);
            pageList.setVisibility(View.VISIBLE);
            listView.requestFocus();
            return;
        }
        if (pagePlayer.getVisibility() == View.VISIBLE) {
            pagePlayer.setVisibility(View.GONE);
            if (mp != null) {
                try {
                    mp.stop();
                } catch (Exception ex) {
                }
                mp.release();
                mp = null;
            }
            prepared = false;
            pageList.setVisibility(View.VISIBLE);
            listView.requestFocus();
            return;
        }
        if (pageSearch.getVisibility() == View.VISIBLE) {
            showList();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (server != null) server.stop();
        if (mp != null) {
            try {
                mp.release();
            } catch (Exception e) {
            }
            mp = null;
        }
        super.onDestroy();
    }
}
