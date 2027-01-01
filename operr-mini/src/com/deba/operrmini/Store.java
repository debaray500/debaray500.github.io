package com.deba.operrmini;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

/** SQLite store: bookmarks, history, downloads, speed-dial shortcuts, whitelist, offline pages. */
public class Store extends SQLiteOpenHelper {
    public Store(Context c) { super(c, "operrmini.db", null, 2); }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE bookmarks(id INTEGER PRIMARY KEY,title TEXT,url TEXT,folder TEXT,ts INTEGER)");
        db.execSQL("CREATE TABLE history(id INTEGER PRIMARY KEY,title TEXT,url TEXT,ts INTEGER)");
        db.execSQL("CREATE TABLE downloads(id INTEGER PRIMARY KEY,name TEXT,url TEXT,path TEXT,size INTEGER,done INTEGER,status TEXT,ts INTEGER)");
        db.execSQL("CREATE TABLE shortcuts(id INTEGER PRIMARY KEY,title TEXT,url TEXT,pos INTEGER)");
        db.execSQL("CREATE TABLE whitelist(host TEXT PRIMARY KEY)");
        db.execSQL("CREATE TABLE offline(id INTEGER PRIMARY KEY,title TEXT,url TEXT,path TEXT,ts INTEGER)");
        String[][] seed = {
            {"Google","https://www.google.com"},{"YouTube","https://m.youtube.com"},
            {"Facebook","https://m.facebook.com"},{"Instagram","https://www.instagram.com"},
            {"WhatsApp","https://web.whatsapp.com"},{"Gmail","https://mail.google.com"},
            {"Wikipedia","https://en.wikipedia.org"},{"X","https://x.com"},
            {"ChatGPT","https://chatgpt.com"},{"GitHub","https://github.com"},
            {"TikTok","https://www.tiktok.com"},{"BBC News","https://www.bbc.com/news"}};
        for (int i = 0; i < seed.length; i++) {
            ContentValues v = new ContentValues();
            v.put("title", seed[i][0]); v.put("url", seed[i][1]); v.put("pos", i);
            db.insert("shortcuts", null, v);
        }
    }
    @Override public void onUpgrade(SQLiteDatabase db, int o, int n) {
        if (o < 2) {
            String[][] extra = {
                {"Google","https://www.google.com"},{"WhatsApp","https://web.whatsapp.com"},
                {"ChatGPT","https://chatgpt.com"},{"GitHub","https://github.com"},
                {"TikTok","https://www.tiktok.com"},{"BBC News","https://www.bbc.com/news"}};
            Cursor c = db.rawQuery("SELECT COALESCE(MAX(pos),-1) FROM shortcuts", null);
            int pos = c.moveToFirst() ? c.getInt(0) + 1 : 0; c.close();
            for (String[] e : extra) {
                Cursor q = db.rawQuery("SELECT id FROM shortcuts WHERE title=?", new String[]{e[0]});
                boolean exists = q.moveToFirst(); q.close();
                if (!exists) {
                    ContentValues v = new ContentValues();
                    v.put("title", e[0]); v.put("url", e[1]); v.put("pos", pos++);
                    db.insert("shortcuts", null, v);
                }
            }
        }
    }

    public static class Row {
        public long id; public String a, b, c; public long n1, n2, ts;
        Row(long id, String a, String b, String c, long n1, long n2, long ts) {
            this.id = id; this.a = a; this.b = b; this.c = c; this.n1 = n1; this.n2 = n2; this.ts = ts;
        }
    }
    private List<Row> query(String sql, String[] args) {
        List<Row> out = new ArrayList<>();
        Cursor cur = getReadableDatabase().rawQuery(sql, args);
        while (cur.moveToNext()) {
            Row r = new Row(cur.getLong(0),
                cur.getColumnCount() > 1 ? cur.getString(1) : "",
                cur.getColumnCount() > 2 ? cur.getString(2) : "",
                cur.getColumnCount() > 3 ? cur.getString(3) : "",
                cur.getColumnCount() > 4 ? cur.getLong(4) : 0,
                cur.getColumnCount() > 5 ? cur.getLong(5) : 0,
                cur.getColumnCount() > 6 ? cur.getLong(6) : 0);
            out.add(r);
        }
        cur.close(); return out;
    }
    // bookmarks: a=title b=url c=folder ts
    public List<Row> bookmarks(String q) {
        if (q == null || q.isEmpty()) return query("SELECT id,title,url,folder,0,0,ts FROM bookmarks ORDER BY ts DESC", null);
        return query("SELECT id,title,url,folder,0,0,ts FROM bookmarks WHERE title LIKE ? OR url LIKE ? ORDER BY ts DESC",
            new String[]{"%" + q + "%", "%" + q + "%"});
    }
    public long addBookmark(String title, String url, String folder) {
        ContentValues v = new ContentValues();
        v.put("title", title); v.put("url", url); v.put("folder", folder == null ? "" : folder);
        v.put("ts", System.currentTimeMillis());
        return getWritableDatabase().insert("bookmarks", null, v);
    }
    public void updateBookmark(long id, String title, String url, String folder) {
        ContentValues v = new ContentValues();
        v.put("title", title); v.put("url", url); v.put("folder", folder);
        getWritableDatabase().update("bookmarks", v, "id=?", new String[]{String.valueOf(id)});
    }
    public void deleteBookmark(long id) { getWritableDatabase().delete("bookmarks", "id=?", new String[]{String.valueOf(id)}); }
    public boolean isBookmarked(String url) {
        Cursor c = getReadableDatabase().rawQuery("SELECT id FROM bookmarks WHERE url=?", new String[]{url});
        boolean r = c.moveToFirst(); c.close(); return r;
    }
    // history
    public void addHistory(String title, String url) {
        if (url == null || url.startsWith("about:") || url.startsWith("data:")) return;
        ContentValues v = new ContentValues();
        v.put("title", title == null ? url : title); v.put("url", url); v.put("ts", System.currentTimeMillis());
        getWritableDatabase().insert("history", null, v);
        getWritableDatabase().execSQL("DELETE FROM history WHERE id NOT IN (SELECT id FROM history ORDER BY ts DESC LIMIT 2000)");
    }
    public List<Row> history(String q) {
        if (q == null || q.isEmpty()) return query("SELECT id,title,url,'',0,0,ts FROM history ORDER BY ts DESC LIMIT 500", null);
        return query("SELECT id,title,url,'',0,0,ts FROM history WHERE title LIKE ? OR url LIKE ? ORDER BY ts DESC LIMIT 500",
            new String[]{"%" + q + "%", "%" + q + "%"});
    }
    public void deleteHistory(long id) { getWritableDatabase().delete("history", "id=?", new String[]{String.valueOf(id)}); }
    public void clearHistorySince(long since) { getWritableDatabase().delete("history", "ts>=?", new String[]{String.valueOf(since)}); }
    // downloads: a=name b=url c=path n1=size n2=done, status in separate query below
    public long addDownload(String name, String url, String path) {
        ContentValues v = new ContentValues();
        v.put("name", name); v.put("url", url); v.put("path", path);
        v.put("size", 0); v.put("done", 0); v.put("status", "downloading"); v.put("ts", System.currentTimeMillis());
        return getWritableDatabase().insert("downloads", null, v);
    }
    public void updateDownload(long id, long size, long done, String status) {
        ContentValues v = new ContentValues();
        v.put("size", size); v.put("done", done); v.put("status", status);
        getWritableDatabase().update("downloads", v, "id=?", new String[]{String.valueOf(id)});
    }
    public List<Row> downloads() {
        List<Row> out = new ArrayList<>();
        Cursor cur = getReadableDatabase().rawQuery(
            "SELECT id,name,url,path,size,done,ts,status FROM downloads ORDER BY ts DESC", null);
        while (cur.moveToNext()) {
            Row r = new Row(cur.getLong(0), cur.getString(1), cur.getString(2), cur.getString(3),
                cur.getLong(4), cur.getLong(5), cur.getLong(6));
            r.c = cur.getString(3); out.add(r);
            // status stored in a's suffix channel via map below
            statusMap.put(r.id, cur.getString(7));
        }
        cur.close(); return out;
    }
    public final java.util.HashMap<Long, String> statusMap = new java.util.HashMap<>();
    public void deleteDownload(long id) { getWritableDatabase().delete("downloads", "id=?", new String[]{String.valueOf(id)}); }
    // shortcuts
    public List<Row> shortcuts() { return query("SELECT id,title,url,'',pos,0,0 FROM shortcuts ORDER BY pos", null); }
    public long addShortcut(String title, String url) {
        ContentValues v = new ContentValues();
        v.put("title", title); v.put("url", url); v.put("pos", shortcuts().size());
        return getWritableDatabase().insert("shortcuts", null, v);
    }
    public void updateShortcut(long id, String title, String url) {
        ContentValues v = new ContentValues(); v.put("title", title); v.put("url", url);
        getWritableDatabase().update("shortcuts", v, "id=?", new String[]{String.valueOf(id)});
    }
    public void deleteShortcut(long id) { getWritableDatabase().delete("shortcuts", "id=?", new String[]{String.valueOf(id)}); }
    public void moveShortcut(long id, int dir) {
        List<Row> list = shortcuts();
        for (int i = 0; i < list.size(); i++) if (list.get(i).id == id) {
            int j = i + dir; if (j < 0 || j >= list.size()) return;
            ContentValues a = new ContentValues(); a.put("pos", j);
            ContentValues b = new ContentValues(); b.put("pos", i);
            getWritableDatabase().update("shortcuts", a, "id=?", new String[]{String.valueOf(id)});
            getWritableDatabase().update("shortcuts", b, "id=?", new String[]{String.valueOf(list.get(j).id)});
            return;
        }
    }
    // whitelist
    public boolean whitelisted(String host) {
        Cursor c = getReadableDatabase().rawQuery("SELECT host FROM whitelist WHERE host=?", new String[]{host});
        boolean r = c.moveToFirst(); c.close(); return r;
    }
    public void setWhitelist(String host, boolean on) {
        if (on) { ContentValues v = new ContentValues(); v.put("host", host);
            getWritableDatabase().insertWithOnConflict("whitelist", null, v, SQLiteDatabase.CONFLICT_IGNORE); }
        else getWritableDatabase().delete("whitelist", "host=?", new String[]{host});
    }
    public List<String> whitelistAll() {
        List<String> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery("SELECT host FROM whitelist ORDER BY host", null);
        while (c.moveToNext()) out.add(c.getString(0));
        c.close(); return out;
    }
    // offline pages
    public void addOffline(String title, String url, String path) {
        ContentValues v = new ContentValues();
        v.put("title", title); v.put("url", url); v.put("path", path); v.put("ts", System.currentTimeMillis());
        getWritableDatabase().insert("offline", null, v);
    }
    public List<Row> offline() { return query("SELECT id,title,url,path,0,0,ts FROM offline ORDER BY ts DESC", null); }
    public void deleteOffline(long id) { getWritableDatabase().delete("offline", "id=?", new String[]{String.valueOf(id)}); }
}
