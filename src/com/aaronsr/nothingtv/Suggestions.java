package com.aaronsr.nothingtv;

import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.media.tv.TvContract;
import android.net.Uri;
import java.io.*;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;

final class Suggestions {
    static final String YOUTUBE = "com.google.android.youtube.tv";
    static final String TIZEN = "io.gh.reisxd.tizentube.cobalt";

    static Ui.Program viaTizen(Ui.Program original) {
        Uri uri = Uri.parse(original.link);
        if (!"www.youtube.com".equals(uri.getHost()) || !"/watch".equals(uri.getPath())) return null;
        String id = uri.getQueryParameter("v");
        if (id == null || !id.matches("[A-Za-z0-9_-]{11}")) return null;
        Ui.Program video = new Ui.Program();
        video.pkg = TIZEN;
        video.app = "TizenTube";
        video.link = "https://www.youtube.com/watch?v=" + id;
        video.title = original.title;
        video.detail = original.detail;
        video.image = original.image;
        video.progress = original.progress;
        video.remainingMillis = original.remainingMillis;
        video.resume = original.resume;
        return video;
    }

    private static String value(Cursor c, String key) {
        int i = c.getColumnIndex(key);
        return i < 0 || c.isNull(i) ? "" : c.getString(i);
    }

    private static long number(Cursor c, String key) {
        try { return Long.parseLong(value(c, key)); }
        catch (NumberFormatException ignored) { return 0; }
    }

    static List<Ui.Program> read(ContentResolver resolver, Map<String,String> apps) {
        Map<String,String> channels = new HashMap<>();
        Map<String,List<Ui.Program>> groups = new LinkedHashMap<>();
        Set<String> seen = new HashSet<>();
        for (Uri uri : new Uri[]{TvContract.Channels.CONTENT_URI,
                TvContract.WatchNextPrograms.CONTENT_URI, TvContract.PreviewPrograms.CONTENT_URI}) {
            boolean recent = uri.equals(TvContract.WatchNextPrograms.CONTENT_URI);
            try (Cursor c = resolver.query(uri, null, null, null,
                    recent ? "last_engagement_time_utc_millis DESC" : null)) {
                if (c == null) continue;
                while (c.moveToNext()) {
                    String pkg = value(c,"package_name");
                    if (!apps.containsKey(pkg)) continue;
                    if (uri.equals(TvContract.Channels.CONTENT_URI)) {
                        channels.put(value(c,"_id"), value(c,"display_name"));
                        continue;
                    }
                    String title = value(c,"title"), link = value(c,"intent_uri");
                    if (title.trim().isEmpty() || link.isEmpty() || "0".equals(value(c,"browsable"))) continue;
                    String channel = channels.getOrDefault(value(c,"channel_id"),"");
                    String category = channel.toLowerCase(Locale.ROOT);
                    boolean resume = recent ? "0".equals(value(c,"watch_next_type")) :
                            category.contains("seguir viendo") || category.contains("continue watching");
                    if (!seen.add(pkg+"\n"+link)) continue;
                    Ui.Program item = new Ui.Program();
                    item.pkg = pkg;
                    item.app = apps.get(pkg);
                    item.title = title;
                    item.link = link;
                    item.image = value(c,"thumbnail_uri");
                    if (item.image.isEmpty()) item.image = value(c,"poster_art_uri");
                    long duration = number(c,"duration_millis"), pos = number(c,"last_playback_position_millis");
                    if (duration > 0 && pos > 0) item.progress = Math.min(1, pos / (float) duration);
                    item.resume = (resume || item.progress > 0) && item.progress < 1;
                    if (item.resume && duration > pos && pos > 0) item.remainingMillis = duration - pos;
                    item.detail = resume ? "Seguir viendo" : channel.isEmpty() || channel.equalsIgnoreCase(item.app)
                            ? "Recomendado" : channel;
                    List<Ui.Program> list = groups.computeIfAbsent(pkg, k -> new ArrayList<>());
                    if (resume && !recent) list.add(0, item);
                    else list.add(item);
                }
            } catch (RuntimeException ignored) { /* Puede faltar el permiso o un proveedor. */ }
        }
        List<String> priority = Arrays.asList("com.stremio.one","org.jellyfin.androidtv",
                "com.amazon.amazonvideo.livingroom","com.google.android.youtube.tv","com.spotify.tv.android");
        List<String> keys = new ArrayList<>(groups.keySet());
        keys.sort(Comparator.comparingInt(k -> priority.contains(k) ? priority.indexOf(k) : priority.size()));
        for (List<Ui.Program> group : groups.values()) group.sort(Comparator.comparing(p -> !p.resume));
        List<Ui.Program> result = new ArrayList<>();
        for (int i=0; i<10; i++) for (String key : keys) {
            List<Ui.Program> group = groups.get(key);
            if (i < group.size()) result.add(group.get(i));
        }
        return result;
    }

    static Intent intent(Context context, Ui.Program item) {
        try {
            Intent i = Intent.parseUri(item.link, Intent.URI_INTENT_SCHEME);
            if (i.getSelector() != null || (i.getComponent() != null &&
                    !item.pkg.equals(i.getComponent().getPackageName()))) return null;
            i.setFlags(0).setPackage(item.pkg);
            i.setClipData(null);
            if (i.resolveActivity(context.getPackageManager()) != null) return i;
        } catch (Exception ignored) {}
        return null;
    }

    static Bitmap artwork(Context context, Ui.Program item) {
        HttpsURLConnection http = null;
        try {
            Uri uri = Uri.parse(item.image);
            InputStream stream;
            if ("https".equals(uri.getScheme())) {
                http = (HttpsURLConnection)new java.net.URL(item.image).openConnection();
                http.setConnectTimeout(3500);
                http.setReadTimeout(4500);
                stream = http.getInputStream();
            } else if ("content".equals(uri.getScheme())) {
                android.content.pm.ProviderInfo provider = context.getPackageManager().resolveContentProvider(uri.getAuthority(),0);
                if (provider == null || !item.pkg.equals(provider.packageName)) return null;
                stream = context.getContentResolver().openInputStream(uri);
            } else return null;
            try (InputStream in = stream; ByteArrayOutputStream data = new ByteArrayOutputStream()) {
                byte[] buf = new byte[8192];
                for (int n; (n=in.read(buf))!=-1;) {
                    if (data.size()+n > 4000000) return null;
                    data.write(buf,0,n);
                }
                byte[] bytes = data.toByteArray();
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
                opts.inJustDecodeBounds = false;
                opts.inSampleSize = 1;
                while (Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize > 512) opts.inSampleSize *= 2;
                return BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
            }
        } catch (Exception ignored) { return null; }
        finally { if (http != null) http.disconnect(); }
    }
}
