package com.aaronsr.nothingtv;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.ProgressDialog;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.PackageInfo;
import android.graphics.*;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.content.BroadcastReceiver;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.text.InputFilter;
import android.text.InputType;
import android.view.ContextThemeWrapper;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.KeyEvent;
import android.view.View;
import android.view.Gravity;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.ColorDrawable;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;


import java.net.URL;
import java.net.URLEncoder;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

public class MainActivity extends Activity {
    private final Ui.State state = new Ui.State();
    private final Handler handler = new Handler();
    private final Map<String, Bitmap> icons = new LinkedHashMap<String, Bitmap>(48, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Bitmap> item) { return size() > 40; }
    };
    private static final int ICON_DOTS = 30;
    private final Set<String> pending = new HashSet<String>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    /** Sube cuando se vacían los iconos, para descartar los que aún se estaban preparando. */
    private int generation;
    private final RectF box = new RectF();
    private Screen screen;
    private final List<String> inputIds = new ArrayList<String>();
    private long lastWeather;
    private boolean animating;
    private final Runnable loadingFrame = new Runnable() {
        @Override public void run() {
            if (!state.suggestionsSkeleton && !state.weatherLoading && !state.posterLoading && !state.iconLoading) {
                animating = false;
                return;
            }
            state.anim = SystemClock.uptimeMillis();
            screen.invalidate();
            handler.postDelayed(this, 80);
        }
    };
    private final Runnable showSkeleton = new Runnable() {
        @Override public void run() {
            if (!state.suggestionsLoading || !state.programs.isEmpty()) return;
            state.suggestionsSkeleton = true;
            animateLoading();
            screen.invalidate();
        }
    };
    private MediaController player;
    private Bitmap cover;
    private final Map<String,String> names = new HashMap<>();
    private static final String RELEASE_API = "https://api.github.com/repos/AaronSR-54/NothingTV/releases/latest";
    private static final String INSTALL_STATUS_ACTION = "com.aaronsr.nothingtv.INSTALL_STATUS";
    private static final List<String> DEFAULTS = Arrays.asList("com.google.android.youtube.tv",
            "com.netflix.ninja", "com.amazon.amazonvideo.livingroom", "com.disney.disneyplus",
            "com.spotify.tv.android", "com.wbd.stream");

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            refresh();
            // Justo al cambiar el minuto, para que la hora grande no se atrase.
            handler.postDelayed(this, 60050 - System.currentTimeMillis() % 60000);
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);

        getExternalFilesDir("icons");

        state.clockStyle = prefs().getInt("clockStyle", 0);
        if (state.clockStyle < 0 || state.clockStyle >= ClockFaces.NAMES.length) state.clockStyle = 0;
        state.dynamicBackground = prefs().getBoolean("dynamicBackground",
                !"neutral".equals(prefs().getString("backgroundStyle", "")));
        screen = new Screen(this);
        setContentView(screen);
        screen.requestFocus();
    }

    private String pendingProgramFocus;

    private void rememberLaunch(String kind, String key) {
        SharedPreferences.Editor edit = prefs().edit().putString("launchKind", kind).putString("launchKey", key);
        if (state.lastApp < state.apps.size()) edit.putString("lastFavorite", state.apps.get(state.lastApp));
        else edit.remove("lastFavorite");
        edit.apply();
    }

    private void restoreLaunchFocus() {
        int last = state.apps.indexOf(prefs().getString("lastFavorite", ""));
        if (last >= 0) state.lastApp = last;
        String key = prefs().getString("launchKey", "");
        switch (prefs().getString("launchKind", "")) {
            case "favorite":
                int favorite = state.apps.indexOf(key);
                if (favorite >= 0) state.col = state.lastApp = favorite;
                break;
            case "app":
                int app = state.catalog.indexOf(key);
                if (app >= 0) {
                    state.index = app;
                    openLibrary();
                }
                break;
            case "program":
                pendingProgramFocus = key;
                break;
        }
    }

    private SharedPreferences prefs() {
        return getSharedPreferences("config", 0);
    }

    private boolean firstResume = true, foreground;
    private int catalogGeneration;
    private boolean observing;
    private final Runnable resumeServices = () -> {
        if (!foreground) return;
        startObservers();
        refreshCatalog();
        reloadInputs();
    };

    @Override protected void onResume() {
        super.onResume();
        foreground = true;
        screen.resumeDrawing();
        if (firstResume) {
            firstResume = false;
            loadApps();
            restoreLaunchFocus();
            loadInputs();
            startObservers();
        } else {
            // El primer fotograma usa el contenido anterior. Las consultas se reanudan después.
            screen.postOnAnimationDelayed(resumeServices, 50);
        }
    }

    private void startObservers() {
        if (!foreground || observing) return;
        observing = true;
        try {
            getContentResolver().registerContentObserver(TvContract.PreviewPrograms.CONTENT_URI, true, programObserver);
            getContentResolver().registerContentObserver(TvContract.WatchNextPrograms.CONTENT_URI, true, programObserver);
        } catch (SecurityException ignored) {}
        TvInputManager tim = (TvInputManager) getSystemService(TV_INPUT_SERVICE);
        if (tim != null) tim.registerCallback(inputChanges, handler);
        handler.post(tick);
        watchMusic();
        IntentFilter filter = new IntentFilter(ConnectivityManager.CONNECTIVITY_ACTION);
        handler.post(accessoryTick);
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(signal, filter, RECEIVER_NOT_EXPORTED);
        else registerReceiver(signal, filter);
    }

    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (screen == null || level < TRIM_MEMORY_RUNNING_LOW) return;
        if (!foreground && screen.rows != null) screen.rows.clear();
        if (!foreground || level == TRIM_MEMORY_RUNNING_CRITICAL) {
            images.trimToSize(level >= TRIM_MEMORY_BACKGROUND ? 2048 : 4096);
            screen.logoCache.evictAll();
            screen.weatherIcons.evictAll();
        }
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        generation++;
        weatherGeneration++;
        suggestionGeneration++;
        handler.removeCallbacksAndMessages(null);
        worker.shutdownNow();
        posters.shutdownNow();
    }

    @Override protected void onPause() {
        super.onPause();
        foreground = false;
        catalogGeneration++;
        screen.removeCallbacks(resumeServices);
        screen.pauseDrawing();
        handler.removeCallbacks(reloadPrograms);
        drop();
        handler.removeCallbacks(tick);
        handler.removeCallbacks(showSkeleton);
        handler.removeCallbacks(loadingFrame);
        animating = false;
        if (!observing) return;
        observing = false;
        getContentResolver().unregisterContentObserver(programObserver);
        unwatchMusic();
        unregisterReceiver(signal);
        handler.removeCallbacks(accessoryTick);
        accessoryGeneration++;
        TvInputManager tim = (TvInputManager) getSystemService(TV_INPUT_SERVICE);
        if (tim != null) tim.unregisterCallback(inputChanges);
    }

    private Intent launchIntent(String pkg) {
        PackageManager pm = getPackageManager();
        Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
        return i != null ? i : pm.getLaunchIntentForPackage(pkg);
    }

    private String label(String pkg) {
        try {
            PackageManager pm = getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) {
            return pkg;
        }
    }

    private List<String> installed() {
        LinkedHashSet<String> out = new LinkedHashSet<String>();
        for (String category : new String[] {Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(category);
            for (ResolveInfo r : getPackageManager().queryIntentActivities(q, 0))
                if (!r.activityInfo.packageName.equals(getPackageName())) out.add(r.activityInfo.packageName);
        }
        return new ArrayList<String>(out);
    }

    private Map<String,String> scanApps() {
        Map<String,String> result = new LinkedHashMap<>();
        Set<String> hidden = prefs().getStringSet("hidden", Collections.emptySet());
        for (String pkg : installed()) if (!hidden.contains(pkg)) result.put(pkg, label(pkg));
        return result;
    }

    private void refreshCatalog() {
        int request = ++catalogGeneration;
        worker.execute(() -> {
            Map<String,String> scanned = scanApps();
            Order order = Order.load(Order.file(this));
            handler.post(() -> {
                if (request != catalogGeneration || !foreground) return;
                if (!state.moving) applyApps(scanned, order);
                refreshSuggestions();
            });
        });
    }

    private void loadApps() {
        catalogGeneration++;
        applyApps(scanApps(), Order.load(Order.file(this)));
        refreshSuggestions();
    }

    private void applyApps(Map<String,String> scanned, Order saved) {
        String focused = state.row == 1 && state.col < state.apps.size() ? state.apps.get(state.col) : null;
        String selected = state.index < state.catalog.size() ? state.catalog.get(state.index) : null;
        names.clear();
        names.putAll(scanned);
        state.catalog.clear();
        state.catalog.addAll(scanned.keySet());
        state.titles.clear();
        Collections.sort(state.catalog, (a,b) -> names.get(a).compareToIgnoreCase(names.get(b)));
        for (String pkg : state.catalog) state.titles.add(names.get(pkg));
        state.index = state.catalog.contains(selected) ? state.catalog.indexOf(selected)
                : Math.max(0, Math.min(state.index, state.catalog.size() - 1));

        List<String> wanted = Order.docked(saved, DEFAULTS) >= 0 ? saved.keys : DEFAULTS;
        state.apps.clear();
        state.labels.clear();
        LinkedHashSet<String> keys = new LinkedHashSet<>(wanted);
        if (wanted == DEFAULTS) keys.addAll(state.catalog);
        for (String key : keys) {
            if (names.containsKey(key)) {
                state.apps.add(key);
                state.labels.add(names.get(key));
                if (state.apps.size() == Ui.MAX_APPS) break;
            }
        }
        if (focused != null && state.apps.contains(focused)) state.col = state.apps.indexOf(focused);
        state.col = Math.max(0, Math.min(state.col, Ui.columns(state, state.row) - 1));
        if (state.row == 1) state.lastApp = state.col;
        else state.lastApp = Math.min(state.lastApp, state.apps.size());
        if (state.library && state.catalog.isEmpty() && state.libraryTab < 0) state.libraryTab = 1;
    }

    private final ExecutorService posters = Executors.newFixedThreadPool(3);
    // Hasta dos pantallas completas de dos filas. El límite en bytes evita multiplicar el coste en 4K.
    private final android.util.LruCache<String,PosterArt> images = new android.util.LruCache<String,PosterArt>(8 * 1024) {
        @Override protected int sizeOf(String key, PosterArt art) {
            return (art.image.getAllocationByteCount() + art.glow.getAllocationByteCount() + 1023) / 1024;
        }
    };
    private final Set<String> requested = new HashSet<>();
    private final Set<String> failedPosters = new HashSet<>();
    private int suggestionGeneration;
    private List<Ui.Program> availablePrograms = Collections.emptyList();

    private final Runnable reloadPrograms = this::refreshSuggestions;
    private final android.database.ContentObserver programObserver = new android.database.ContentObserver(handler) {
        @Override public void onChange(boolean selfChange) {
            handler.removeCallbacks(reloadPrograms);
            if (foreground) handler.postDelayed(reloadPrograms, 1000);
        }
    };

    /** Arranca la animación de carga a unos 12 fps, solo mientras hay algo esperando. */
    private void animateLoading() {
        if (!foreground || animating || !(state.suggestionsSkeleton || state.weatherLoading || state.posterLoading || state.iconLoading)) return;
        try {
            if (Settings.Global.getFloat(getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f) {
                state.anim = 0;
                return;
            }
        } catch (Exception ignored) {}
        animating = true;
        state.anim = SystemClock.uptimeMillis();
        handler.post(loadingFrame);
    }

    private void refreshSuggestions() {
        int version = ++suggestionGeneration;
        failedPosters.clear();
        boolean enabled = prefs().getBoolean("suggestions", true);
        handler.removeCallbacks(showSkeleton);
        state.suggestionsLoading = enabled;
        state.suggestionsSkeleton = false;
        if (foreground && enabled && state.programs.isEmpty() && state.resumed.isEmpty()) handler.postDelayed(showSkeleton, 250);
        screen.invalidate();
        Map<String,String> visible = new HashMap<>(names);
        // TizenTube usa el canal de YouTube aunque su lanzador esté oculto.
        if (visible.containsKey(Suggestions.TIZEN))
            visible.putIfAbsent(Suggestions.YOUTUBE, "YouTube");
        posters.execute(() -> {
            List<Ui.Program> cards = Suggestions.read(getContentResolver(), visible);
            handler.post(() -> {
                if (version != suggestionGeneration || isDestroyed()) return;
                availablePrograms = cards;
                filterSuggestions();
            });
        });
    }

    private void filterSuggestions() {
        Set<String> selected = prefs().getStringSet("suggestionApps", null);
        List<Ui.Program> cards = new ArrayList<>();
        if (prefs().getBoolean("suggestions",true)) {
            boolean tizen = selected != null && selected.contains(Suggestions.TIZEN)
                    && names.containsKey(Suggestions.TIZEN);
            for (Ui.Program p : availablePrograms) {
                if (tizen && Suggestions.YOUTUBE.equals(p.pkg)) {
                    Ui.Program video = Suggestions.viaTizen(p);
                    if (video != null) cards.add(video);
                } else if (names.containsKey(p.pkg) && (selected == null || selected.contains(p.pkg))) cards.add(p);
            }
        }
        Set<String> hidden = prefs().getStringSet("hiddenPrograms", Collections.emptySet());
        cards.removeIf(p -> hidden.contains(programKey(p)));
        showSuggestions(cards);
    }

    private void chooseSuggestions() {
        Set<String> sources = new HashSet<>();
        for (Ui.Program p : availablePrograms) sources.add(p.pkg);
        boolean hasVideos = availablePrograms.stream().anyMatch(p ->
                Suggestions.YOUTUBE.equals(p.pkg) && Suggestions.viaTizen(p) != null);
        sources.add(Suggestions.TIZEN);
        sources.add(Suggestions.YOUTUBE);
        List<String> packages = new ArrayList<>(state.catalog);
        packages.retainAll(sources);
        Set<String> saved = prefs().getStringSet("suggestionApps", null);
        String[] labels = new String[packages.size()+1];
        boolean[] checked = new boolean[labels.length];
        labels[0] = "Mostrar la fila en Inicio";
        checked[0] = prefs().getBoolean("suggestions",true);
        for (int i=0; i<packages.size(); i++) {
            String pkg = packages.get(i);
            boolean tizen = Suggestions.TIZEN.equals(pkg);
            labels[i+1] = tizen ? (hasVideos ? "TizenTube (YouTube)" : "TizenTube · Sin vídeos") : names.get(pkg);
            checked[i+1] = saved == null ? !tizen : saved.contains(pkg);
        }
        new AlertDialog.Builder(this, dialogTheme()).setTitle("Para ti")
                .setMultiChoiceItems(labels,checked,(dialog,i,value) -> {
                    checked[i] = value;
                    if (i == 0 || !value) return;
                    String pkg = packages.get(i-1);
                    if (!Suggestions.YOUTUBE.equals(pkg) && !Suggestions.TIZEN.equals(pkg)) return;
                    int other = packages.indexOf(Suggestions.YOUTUBE.equals(pkg)
                            ? Suggestions.TIZEN : Suggestions.YOUTUBE) + 1;
                    if (other > 0) {
                        checked[other] = false;
                        ((AlertDialog)dialog).getListView().setItemChecked(other,false);
                    }
                })
                .setNegativeButton("Cancelar",null)
                .setPositiveButton("Guardar",(dialog,which) -> {
                    Set<String> selected = saved == null ? new HashSet<>() : new HashSet<>(saved);
                    selected.removeAll(packages);
                    if (packages.contains(Suggestions.TIZEN) || packages.contains(Suggestions.YOUTUBE)) {
                        selected.remove(Suggestions.TIZEN);
                        selected.remove(Suggestions.YOUTUBE);
                    }
                    boolean all = true;
                    for (int i=0; i<packages.size(); i++) {
                        if (checked[i+1]) selected.add(packages.get(i));
                        else all = false;
                    }
                    SharedPreferences.Editor edit = prefs().edit().putBoolean("suggestions",checked[0]);
                    if (saved != null || !all || selected.contains(Suggestions.TIZEN)) edit.putStringSet("suggestionApps",selected);
                    edit.apply();
                    filterSuggestions();
                }).show();
    }

    private void showSuggestions(List<Ui.Program> cards) {
        handler.removeCallbacks(showSkeleton);
        state.suggestionsLoading = false;
        state.suggestionsSkeleton = false;
        String focused = pendingProgramFocus;
        if (Ui.State.mediaRow(state.row) && state.col < state.media(state.row).size())
            focused = programKey(state.media(state.row).get(state.col));
        List<Ui.Program> resumed = new ArrayList<>(), recommended = new ArrayList<>();
        for (Ui.Program card : cards) (card.resume ? resumed : recommended).add(card);
        replaceMediaRow(Ui.State.CONTINUE, resumed);
        replaceMediaRow(Ui.State.FOR_YOU, recommended);
        pendingProgramFocus = null;
        for (int row : new int[]{Ui.State.CONTINUE, Ui.State.FOR_YOU}) {
            int index = findProgram(state.media(row), focused);
            if (index >= 0) {
                state.row = row;
                state.col = index;
                state.setMediaIndex(row, index);
                break;
            }
        }
        if (Ui.State.mediaRow(state.row)) {
            if (state.media(state.row).isEmpty()) {
                int other = state.row == Ui.State.CONTINUE ? Ui.State.FOR_YOU : Ui.State.CONTINUE;
                if (state.media(other).isEmpty()) focusFavorites();
                else state.row = other;
            }
            if (Ui.State.mediaRow(state.row)) state.col = state.mediaIndex(state.row);
        }
        screen.invalidate();
    }

    private void replaceMediaRow(int row, List<Ui.Program> next) {
        List<Ui.Program> previous = state.media(row);
        int selected = state.mediaIndex(row);
        int index = previous.isEmpty() ? -1 : findProgram(next, programKey(previous.get(selected)));
        state.setMediaIndex(row, index >= 0 ? index : Math.max(0, Math.min(selected, next.size() - 1)));
        if (row == Ui.State.CONTINUE) state.resumed = next;
        else state.programs = next;
    }

    private static int findProgram(List<Ui.Program> programs, String key) {
        if (key == null) return -1;
        for (int i = 0; i < programs.size(); i++)
            if (programKey(programs.get(i)).equals(key)) return i;
        return -1;
    }

    private static String programKey(Ui.Program item) {
        return item.pkg + "\n" + item.link;
    }

    private void openProgram() {
        Ui.Program item = state.media(state.row).get(state.col);
        Intent i = Suggestions.intent(this,item);
        if (i == null) {
            notice("Abriendo " + item.app);
            i = launchIntent(item.pkg);
        }
        if (start(i)) rememberLaunch("program", programKey(item));
    }

    private void programMenu(Ui.Program item) {
        contextMenu(item.title, new String[]{"Ocultar este título"}, i -> {
                    Set<String> hidden = new HashSet<>(prefs().getStringSet("hiddenPrograms", Collections.emptySet()));
                    hidden.add(programKey(item));
                    prefs().edit().putStringSet("hiddenPrograms", hidden).apply();
                    filterSuggestions();
                });
    }

    private void moveFavorite(String pkg) {
        int position = state.apps.indexOf(pkg);
        if (position < 0) return;
        screen.showPage(0);
        state.row = 1;
        state.col = state.lastApp = position;
        state.moving = true;
        screen.invalidate();
    }

    private void favoriteMenu(String pkg) {
        contextMenu(names.get(pkg), new String[]{"Mover favorito", "Quitar de favoritos", "Información"}, i -> {
                    if (i == 2) {
                        start(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                android.net.Uri.parse("package:" + pkg)));
                        return;
                    }
                    if (i == 0) moveFavorite(pkg);
                    else {
                        List<String> next = new ArrayList<>(state.apps);
                        next.remove(pkg);
                        saveOrder(next);
                        loadApps();
                    }
                });
    }

    private void saveOrder(List<String> apps) {
        if (!Order.save(Order.file(this), new Order(Order.dockKey(DEFAULTS), apps, apps.size())))
            notice("No se pudo guardar el orden");
    }

    private void notice(String message) {
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show();
    }

    private void refresh() {
        Calendar c = Calendar.getInstance();
        int hour = c.get(Calendar.HOUR_OF_DAY);
        boolean use24 = android.text.format.DateFormat.is24HourFormat(this);
        state.time = use24 ? String.format(Locale.ROOT, "%02d:%02d", hour, c.get(Calendar.MINUTE)) : Ui.clock12(c);
        state.ampm = use24 ? "" : Ui.ampm(c);
        state.date = Ui.date(c);
        updateSolar(c);
        theme();
        timer();

        wifi();
        network();
        screen.invalidate();
        animateLoading();
    }

    private final TvInputManager.TvInputCallback inputChanges = new TvInputManager.TvInputCallback() {
        @Override
        public void onInputAdded(String str) {
            reloadInputs();
        }

        @Override
        public void onInputRemoved(String str) {
            reloadInputs();
        }
    };

    private void theme() {
        String string = prefs().getString("theme", "auto");
        int i = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        state.light = "claro".equals(string) || ("auto".equals(string) && i >= 6 && i < 18);
        state.themeMode = "claro".equals(string) ? "Claro" : "oscuro".equals(string) ? "Oscuro" : "Auto";
    }

    private PendingIntent sleepAlarm(int i) {
        return PendingIntent.getBroadcast(this, 0, new Intent(this, SleepAdmin.class).setAction("com.aaronsr.nothingtv.SLEEP"), i | PendingIntent.FLAG_ONE_SHOT | PendingIntent.FLAG_IMMUTABLE);
    }

    private DevicePolicyManager policy() {
        return (DevicePolicyManager) getSystemService("device_policy");
    }

    private void timer() {
        String str;
        DevicePolicyManager devicePolicyManagerPolicy = policy();
        
        if (devicePolicyManagerPolicy == null || !devicePolicyManagerPolicy.isAdminActive(new ComponentName(this, SleepAdmin.class))) {
            str = null;
        } else {
            str = sleepAlarm(PendingIntent.FLAG_NO_CREATE) == null ? "Apagar" : "Apaga " + prefs().getString("sleep_at", "");
        }
        state.timer = str;
    }

    private void nextTimer() {
        AlarmManager alarmManager = (AlarmManager) getSystemService("alarm");
        PendingIntent pendingIntentSleepAlarm = sleepAlarm(PendingIntent.FLAG_NO_CREATE);
        int i = pendingIntentSleepAlarm != null ? prefs().getInt("sleep_min", 0) == 30 ? 60 : 0 : 30;
        if (pendingIntentSleepAlarm != null) {
            alarmManager.cancel(pendingIntentSleepAlarm);
            pendingIntentSleepAlarm.cancel();
        }
        if (i > 0) {
            alarmManager.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + (i * 60000), sleepAlarm(0));
            Calendar calendar = Calendar.getInstance();
            calendar.add(Calendar.MINUTE, i);
            prefs().edit().putInt("sleep_min", i).putString("sleep_at", Ui.clock12(calendar) + " " + Ui.ampm(calendar)).apply();
        }
        timer();
    }

    private void drop() {
        if (state.moving) {
            catalogGeneration++;
            state.moving = false;
            saveOrder(state.apps);
            state.lastApp = state.col;
            this.screen.invalidate();
        }
    }

    private void loadInputs() {
        this.inputIds.clear();
        state.inputs.clear();
        state.inputNames.clear();
        TvInputManager tvInputManager = (TvInputManager) getSystemService("tv_input");
        if (tvInputManager != null) {
            ArrayList<TvInputInfo> arrayList = new ArrayList<>(tvInputManager.getTvInputList());
            Collections.sort(arrayList, new java.util.Comparator<TvInputInfo>() {
                @Override
                public int compare(TvInputInfo tvInputInfo, TvInputInfo tvInputInfo2) {
                    return tvInputInfo.getId().compareTo(tvInputInfo2.getId());
                }
            });
            for (TvInputInfo tvInputInfo : arrayList) {
                if (tvInputInfo.getType() == TvInputInfo.TYPE_HDMI && tvInputInfo.getParentId() == null && this.inputIds.size() != 4) {
                    CharSequence charSequenceLoadLabel = tvInputInfo.loadLabel(this);
                    this.inputIds.add(tvInputInfo.getId());
                    state.inputs.add(charSequenceLoadLabel == null ? "HDMI " + this.inputIds.size() : charSequenceLoadLabel.toString());
                    state.inputNames.add(prefs().getString("input_" + tvInputInfo.getId(), ""));
                }
            }
        }
        if (state.row == 2 && state.inputs.isEmpty()) focusFavorites();
        state.col = Math.max(0, Math.min(state.col, Ui.columns(state, state.row) - 1));
    }

    private void reloadInputs() {
        loadInputs();
        this.screen.invalidate();
    }

    private void renameInput(int i) {
        final String str = this.inputIds.get(i);
        final EditText editText = new EditText(new ContextThemeWrapper(this, dialogTheme()));
        editText.setSingleLine(true);
        editText.setImeOptions(EditorInfo.IME_ACTION_DONE);
        editText.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        editText.setFilters(new InputFilter[]{new InputFilter.LengthFilter(16)});
        editText.setHint("Ej: Nintendo");
        editText.setText(prefs().getString("input_" + str, ""));
        editText.setSelection(editText.length());
        final Runnable runnable = new Runnable() {
            @Override
            public void run() {
                prefs().edit().putString("input_" + str, editText.getText().toString().trim()).apply();
                reloadInputs();
            }
        };
        final AlertDialog alertDialogCreate = new AlertDialog.Builder(this, dialogTheme()).setTitle("Nombre para " + state.inputs.get(i)).setView(editText).setPositiveButton("Guardar", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialogInterface, int i2) {
                runnable.run();
            }
        }).setNegativeButton("Cancelar", (DialogInterface.OnClickListener) null).create();
        editText.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView textView, int i2, KeyEvent keyEvent) {
                if (i2 != EditorInfo.IME_ACTION_DONE) {
                    return false;
                }
                runnable.run();
                alertDialogCreate.dismiss();
                return true;
            }
        });
        alertDialogCreate.show();
    }

    private int dialogTheme() {
        return state.light ? android.R.style.Theme_Material_Light_Dialog_Alert : android.R.style.Theme_Material_Dialog_Alert;
    }

    private void openInput(String str) {
        Intent intent = new Intent("android.intent.action.VIEW", TvContract.buildChannelUriForPassthroughInput(str));
        List<Intent> arrayList = new ArrayList<>();
        ResolveInfo resolveInfoResolveActivity = getPackageManager().resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY);
        if (resolveInfoResolveActivity != null && "com.google.android.tv.inputplayer".equals(resolveInfoResolveActivity.activityInfo.packageName)) {
            arrayList.add(new Intent(intent).setClassName(resolveInfoResolveActivity.activityInfo.packageName, resolveInfoResolveActivity.activityInfo.name));
        }
        arrayList.add(new Intent(intent).setClassName("com.android.tv", "com.android.tv.MainActivity"));
        arrayList.add(new Intent(intent).setClassName("com.droidlogic.android.tv", "com.android.tv.TvActivity"));
        arrayList.add(intent);
        for (Intent candidate : arrayList) {
            try {
                startActivity(candidate.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            } catch (Exception e) {
            }
        }
    }

    private int accessoryGeneration;
    private final Runnable accessoryTick = new Runnable() {
        @Override public void run() {
            int request = ++accessoryGeneration;
            worker.execute(() -> {
                List<Ui.Accessory> items = Accessories.connected(MainActivity.this);
                handler.post(() -> {
                    if (request != accessoryGeneration) return;
                    state.accessories = items;
                    screen.invalidate();
                    handler.postDelayed(accessoryTick, 10000);
                });
            });
        }
    };

    private void accessories() {
        if (android.os.Build.VERSION.SDK_INT >= 31 &&
                checkSelfPermission("android.permission.BLUETOOTH_CONNECT") != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.BLUETOOTH_CONNECT"}, 42);
            return;
        }
        List<String> rows = new ArrayList<>();
        for (Ui.Accessory item : state.accessories)
            rows.add(item.name + (item.level().isEmpty() ? "" : "   ·   " + item.level()));
        new AlertDialog.Builder(this, dialogTheme()).setTitle("Bluetooth")
                .setMessage(rows.isEmpty() ? "Sin otros accesorios conectados" : android.text.TextUtils.join("\n", rows))
                .setNegativeButton("Cerrar", null)
                .setPositiveButton("Ajustes rápidos", (dialog, i) -> quickSettings()).show();
    }

    private void wifi() {
        NetworkInfo n = ((ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE)).getActiveNetworkInfo();
        state.network = n == null || !n.isConnected() ? "Sin red"
                : n.getType() == ConnectivityManager.TYPE_WIFI ? "Wi-Fi" : "Ethernet";
        if (!"Wi-Fi".equals(state.network)) return;
        try {
            WifiManager manager = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            WifiInfo info = manager == null ? null : manager.getConnectionInfo();
            String ssid = info == null ? null : info.getSSID();
            if (ssid == null || WifiManager.UNKNOWN_SSID.equals(ssid)) return;
            if (ssid.length() >= 2 && ssid.startsWith("\"") && ssid.endsWith("\""))
                ssid = ssid.substring(1, ssid.length() - 1);
            if (!ssid.isEmpty()) state.network = ssid;
        } catch (SecurityException ignored) { /* Conservar la etiqueta Wi-Fi. */ }
    }

    private final BroadcastReceiver signal = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            wifi();
            screen.invalidate();
        }
    };

    private final List<MediaController> observed = new ArrayList<>();
    private PlaybackState playback;
    private final Map<android.media.session.MediaSession.Token, Boolean> dismissedPlayers = new HashMap<>();
    private long duration;

    private void follow(List<MediaController> all) {
        for (MediaController c : observed) c.unregisterCallback(changes);
        observed.clear();
        if (all != null) observed.addAll(all);
        Set<android.media.session.MediaSession.Token> active = new HashSet<>();
        for (MediaController c : observed) {
            active.add(c.getSessionToken());
            c.registerCallback(changes, handler);
        }
        dismissedPlayers.keySet().retainAll(active);
        music();
    }

    private void music() {
        MediaController selected = null;
        PlaybackState now = null;
        for (MediaController c : observed) {
            PlaybackState p = c.getPlaybackState();
            android.media.session.MediaSession.Token token = c.getSessionToken();
            int status = p == null ? PlaybackState.STATE_NONE : p.getState();
            boolean playing = status == PlaybackState.STATE_PLAYING || status == PlaybackState.STATE_BUFFERING;
            boolean paused = status == PlaybackState.STATE_PAUSED;
            Boolean waitingForPause = dismissedPlayers.get(token);
            if (waitingForPause != null) {
                if (paused) dismissedPlayers.put(token, false);
                if (paused || (playing && waitingForPause)) continue;
                dismissedPlayers.remove(token);
            }
            if (playing && (now == null || now.getState() == PlaybackState.STATE_PAUSED)) {
                selected = c;
                now = p;
            } else if (paused && c.getMetadata() != null &&
                    (now == null || (now.getState() == PlaybackState.STATE_PAUSED &&
                            p.getLastPositionUpdateTime() > now.getLastPositionUpdateTime()))) {
                selected = c;
                now = p;
            }
        }
        int previous = state.action(state.col);
        player = selected;
        playback = now;
        state.track = null;
        state.controls = 0;
        cover = null;
        duration = 0;
        if (player != null) {
            MediaMetadata data = player.getMetadata();
            state.source = label(player.getPackageName());
            android.media.MediaDescription description = data == null ? null : data.getDescription();
            CharSequence title = description == null ? null : description.getTitle();
            CharSequence artist = description == null ? null : description.getSubtitle();
            state.track = android.text.TextUtils.isEmpty(title) ? state.source : title.toString();
            state.artist = artist == null ? "" : artist.toString();
            if (state.track.equals(state.source)) state.source = "";
            if (description != null && description.getIconBitmap() != null)
                cover = thumbnail(description.getIconBitmap());
            if (data != null) duration = data.getLong(MediaMetadata.METADATA_KEY_DURATION);
            state.playing = now.getState() != PlaybackState.STATE_PAUSED;
            long actions = now.getActions();
            if ((actions & PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0) state.controls |= 1;
            long toggle = state.playing ? PlaybackState.ACTION_PAUSE : PlaybackState.ACTION_PLAY;
            if ((actions & (toggle | PlaybackState.ACTION_PLAY_PAUSE)) != 0) state.controls |= 2;
            if ((actions & PlaybackState.ACTION_SKIP_TO_NEXT) != 0) state.controls |= 4;
            state.controls |= Ui.State.STOP_CONTROL;
        }
        if (state.row == 3) {
            if (state.controls == 0) {
                focusFavorites();
            } else {
                state.col = 0;
                if ((state.controls & previous) != 0)
                    state.col = Integer.bitCount(state.controls & (previous - 1));
            }
        }
        handler.removeCallbacks(progressTick);
        progressTick.run();
    }

    private final Runnable progressTick = new Runnable() {
        @Override public void run() {
            state.progress = -1;
            if (duration > 0 && playback != null && playback.getPosition() >= 0) {
                double position = playback.getPosition();
                long updated = playback.getLastPositionUpdateTime();
                if (playback.getState() == PlaybackState.STATE_PLAYING && updated > 0) {
                    position += Math.max(0L, SystemClock.elapsedRealtime() - updated) * playback.getPlaybackSpeed();
                    handler.postDelayed(this, 1000);
                }
                state.progress = (float) Math.max(0, Math.min(1, position / duration));
            }
            screen.invalidate();
        }
    };

    /** La carátula en gris, redondeada y al tamaño con que se ve, para no guardar la original. */
    private Bitmap thumbnail(Bitmap art) {
        DisplayMetrics m = getResources().getDisplayMetrics();
        int side = Math.max(1, Math.round(96 * Math.min(m.widthPixels / (float) Ui.WIDTH,
                m.heightPixels / (float) Ui.HEIGHT)));
        Bitmap out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        ColorMatrix grey = new ColorMatrix();
        grey.setSaturation(0);
        paint.setColorFilter(new ColorMatrixColorFilter(grey));
        // Con la carátula como "tinta" de un rectángulo redondeado, los bordes quedan suaves.
        BitmapShader ink = new BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        Matrix fit = new Matrix();
        float scale = side / (float) Math.min(art.getWidth(), art.getHeight());
        fit.setScale(scale, scale);
        fit.postTranslate((side - art.getWidth() * scale) / 2, (side - art.getHeight() * scale) / 2);
        ink.setLocalMatrix(fit);
        paint.setShader(ink);
        // El mismo radio del recuadro donde va: 18 de 96.
        float radius = side * 18f / 96;
        new Canvas(out).drawRoundRect(new RectF(0, 0, side, side), radius, radius, paint);
        return out;
    }

    // La portada se integra en la tarjeta y conserva el color de la fuente.
    private static final class PosterArt {
        final Bitmap image, glow;
        final int accent;

        PosterArt(Bitmap image, int accent) {
            this.image = image;
            this.accent = accent;
            // Máscara a media resolución con 20 unidades de margen por lado.
            glow = Bitmap.createBitmap((int) Ui.CARD_WIDTH / 2 + 20,
                    (int) Ui.CARD_HEIGHT / 2 + 20, Bitmap.Config.ARGB_8888);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setColor(accent);
            paint.setMaskFilter(new android.graphics.BlurMaskFilter(8, android.graphics.BlurMaskFilter.Blur.NORMAL));
            new Canvas(glow).drawRoundRect(10, 10, glow.getWidth() - 10, glow.getHeight() - 10,
                    Ui.CARD_RADIUS / 2, Ui.CARD_RADIUS / 2, paint);
        }
    }

    private Bitmap posterBitmap(Bitmap art) {
        float width = Ui.CARD_WIDTH, height = Ui.CARD_HEIGHT;
        DisplayMetrics m = getResources().getDisplayMetrics();
        float k = Math.min(m.widthPixels / (float) Ui.WIDTH, m.heightPixels / (float) Ui.HEIGHT);
        k = Math.min(k, 2f);
        int w = Math.max(1,Math.round(width*k)), h = Math.max(1,Math.round(height*k));
        Bitmap bitmap = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        BitmapShader photo = new BitmapShader(art,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP);
        float scale = Math.max(w/(float)art.getWidth(),h/(float)art.getHeight());
        Matrix matrix = new Matrix();
        matrix.setScale(scale,scale);
        matrix.postTranslate((w-art.getWidth()*scale)/2,(h-art.getHeight()*scale)*.35f);
        photo.setLocalMatrix(matrix);
        paint.setShader(photo);
        float radius = Ui.CARD_RADIUS * k;
        canvas.drawRoundRect(0, 0, w, h, radius, radius, paint);
        int alpha = logoShadeAlpha(bitmap, k);
        if (alpha > 0) {
            paint.setShader(new LinearGradient(0, 0, 62 * k, 62 * k,
                    new int[] {alpha << 24, Math.round(alpha * .8f) << 24,
                            Math.round(alpha * .2f) << 24, Color.TRANSPARENT},
                    new float[] {0, .36f, .73f, 1}, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(0, 0, w, h, radius, radius, paint);
        }
        return bitmap;
    }

    private static int logoShadeAlpha(Bitmap poster, float scale) {
        // Incluye los trazos finos de texto que se pierden al muestrear una cuadrícula.
        int left = Math.round(9 * scale);
        int top = Math.round(11 * scale);
        int width = Math.max(1, Math.round(28 * scale));
        int height = Math.max(1, Math.round(24 * scale));
        int[] pixels = new int[width * height];
        poster.getPixels(pixels, 0, width, left, top, width, height);
        int dark = 0;
        int bright = 0;
        int[] histogram = new int[256];
        for (int pixel : pixels) {
            int luma = (54 * Color.red(pixel) + 183 * Color.green(pixel)
                    + 19 * Color.blue(pixel)) / 256;
            histogram[luma]++;
            if (luma < 85) dark++;
            if (luma >= 180) bright++;
        }
        // Un fondo oscuro con detalles blancos necesita contraste incluso si son escasos.
        if (dark >= pixels.length * .15f && bright >= pixels.length * .01f) return 210;
        int remaining = Math.max(1, pixels.length / 4);
        int level = 255;
        while (remaining > histogram[level]) remaining -= histogram[level--];
        if (level <= 110) return 0;
        return Math.min(160, Math.round(320f * (level - 110) / level));
    }

    private final MediaController.Callback changes = new MediaController.Callback() {
        @Override public void onMetadataChanged(MediaMetadata m) {
            music();
        }

        @Override public void onPlaybackStateChanged(PlaybackState s) {
            music();
        }

        @Override public void onSessionDestroyed() {
            follow(null);
        }
    };

    private final MediaSessionManager.OnActiveSessionsChangedListener sessions =
            new MediaSessionManager.OnActiveSessionsChangedListener() {
                @Override public void onActiveSessionsChanged(List<MediaController> all) {
                    follow(all);
                }
            };

    /** Solo mientras esta pantalla está a la vista. */
    private void watchMusic() {
        MediaSessionManager manager = (MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE);
        ComponentName listener = new ComponentName(this, Media.class);
        try {
            manager.addOnActiveSessionsChangedListener(sessions, listener, handler);
            state.mediaAccess = true;
            follow(manager.getActiveSessions(listener));
        } catch (SecurityException e) {
            state.mediaAccess = false;
            follow(null);
        }
    }

    private void unwatchMusic() {
        ((MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE)).removeOnActiveSessionsChangedListener(sessions);
        follow(null);
    }

    private void updateSolar(Calendar now) {
        try {
            state.solar.update(now, Double.parseDouble(prefs().getString("city_lat", "")),
                    Double.parseDouble(prefs().getString("city_lon", "")));
        } catch (NumberFormatException missingCity) {
            state.solar.update(now, Double.NaN, Double.NaN);
        }
    }

    private Forecast forecast;
    private volatile int weatherGeneration;
    private void network() {
        if (System.currentTimeMillis() - lastWeather <= 1800000) return;
        final String city = prefs().getString("city", "");
        final String lat = prefs().getString("city_lat", ""), lon = prefs().getString("city_lon", "");
        state.weatherConfigured = !city.isEmpty() || (!lat.isEmpty() && !lon.isEmpty());
        if (!state.weatherConfigured) return;
        lastWeather = System.currentTimeMillis();
        state.weatherLoading = true;
        final int request = weatherGeneration;
        new Thread() {
            @Override public void run() {
                JSONObject result = null;
                Forecast outlook = null;
                String name = prefs().getString("location", "");
                try {
                    String at = lat, to = lon;
                    if (city.length() > 0) {
                        // Una sola vez: convierte el nombre de la ciudad en coordenadas y las guarda.
                        JSONObject found = find(city);
                        name = found.getString("name");
                        at = found.getString("latitude");
                        to = found.getString("longitude");
                        // Si mientras tanto cambiaron la ciudad, estas coordenadas ya no sirven.
                        if (!city.equals(prefs().getString("city", ""))) return;
                        prefs().edit().putString("location", name).putString("city_lat", at).putString("city_lon", to).remove("city").apply();
                    }
                    JSONObject data = get("https://api.open-meteo.com/v1/forecast?latitude="
                            + Float.parseFloat(at) + "&longitude=" + Float.parseFloat(to)
                            + Forecast.QUERY);
                    result = data.getJSONObject("current");
                    outlook = new Forecast(data);
                } catch (Exception ignored) {}
                final JSONObject w = result;
                final Forecast nextForecast = outlook;
                final String resolved = name;
                handler.post(new Runnable() {
                    @Override public void run() {
                        if (request != weatherGeneration) return;
                        state.weatherLoading = false;
                        updateSolar(Calendar.getInstance());
                        if (w != null && !Double.isNaN(w.optDouble("temperature_2m"))) {
                            forecast = nextForecast;
                            state.city = resolved.toUpperCase(Locale.ROOT);
                            state.weather = Math.round(w.optDouble("temperature_2m")) + "°C";
                            state.weatherCode = w.optInt("weather_code");
                            state.daylight = w.optInt("is_day") == 1;
                            lastWeather = System.currentTimeMillis();
                        } else {
                            lastWeather = System.currentTimeMillis() - 1500000;
                        }
                        screen.invalidate();
                    }
                });
            }
        }.start();
    }

    /** "Medellin" o "Cartagena, CO" (con código de país, si hay varias ciudades con ese nombre). */
    private static JSONObject find(String city) throws Exception {
        String[] parts = city.split(",");
        String url = "https://geocoding-api.open-meteo.com/v1/search?count=1&name="
                + URLEncoder.encode(parts[0].trim(), "UTF-8");
        if (parts.length > 1 && parts[1].trim().length() == 2)
            url += "&countryCode=" + URLEncoder.encode(parts[1].trim().toUpperCase(Locale.ROOT), "UTF-8");
        return get(url).getJSONArray("results").getJSONObject(0);
    }

    private static JSONObject get(String url) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(4000);
        h.setReadTimeout(4000);
        try (BufferedReader r = new BufferedReader(new InputStreamReader(h.getInputStream(), "UTF-8"))) {
            StringBuilder body = new StringBuilder();
            for (String line; (line = r.readLine()) != null; ) body.append(line);
            return new JSONObject(body.toString());
        } finally {
            h.disconnect();
        }
    }

    private boolean start(Intent i) {
        if (i == null) { notice("Aplicación no disponible"); return false; }
        if (tryStart(i)) return true;
        notice("No se pudo abrir");
        return false;
    }

    private boolean tryStart(Intent intent) {
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            return false;
        }
    }

    private void launchApp(String pkg, String kind) {
        Intent intent = launchIntent(pkg);
        if (intent == null) { notice("Aplicación no disponible"); return; }
        try {
            Bundle animation = ValueAnimator.areAnimatorsEnabled()
                    ? android.app.ActivityOptions.makeCustomAnimation(this, R.anim.app_enter, R.anim.app_exit).toBundle()
                    : null;
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), animation);
            rememberLaunch(kind, pkg);
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            notice("No se pudo abrir");
        }
    }

    private void quickSettings() {
        // Google TV displays its dashboard in place of the notification shade.
        try {
            Object bar = getSystemService("statusbar");
            bar.getClass().getMethod("expandNotificationsPanel").invoke(bar);
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            start(new Intent(Settings.ACTION_SETTINGS));
        }
    }

    private void press() {
        if (state.moving) {
            drop();
        } else if (state.row == 0) {
            pressHeader(state.col);
        } else if (state.row == 2) {
            if (state.col < inputIds.size()) openInput(inputIds.get(state.col));
        } else if (state.row == 1) {
            if (state.col == state.apps.size()) chooseApps();
            else {
                String pkg = state.apps.get(state.col);
                launchApp(pkg, "favorite");
            }
        } else if (Ui.State.mediaRow(state.row)) {
            openProgram();
        } else if (player == null || state.track == null) {
            return;
        } else if (state.action(state.col) == Ui.State.STOP_CONTROL) {
            dismissedPlayers.put(player.getSessionToken(), state.playing);
            long actions = playback.getActions();
            if ((actions & PlaybackState.ACTION_STOP) != 0) player.getTransportControls().stop();
            else if (state.playing && (actions & (PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE)) != 0)
                player.getTransportControls().pause();
            music();
        } else if (state.action(state.col) == 1) {
            player.getTransportControls().skipToPrevious();
        } else if (state.action(state.col) == 4) {
            player.getTransportControls().skipToNext();
        } else if (state.playing) {
            player.getTransportControls().pause();
        } else {
            player.getTransportControls().play();
        }
    }

    private void pressHeader(int column) {
        if (column < 3) return;
        int button = column - 3 + (state.timer == null ? 1 : 0);
        if (button == 0) nextTimer();
        else if (button == 1) {
            String current = prefs().getString("theme", "auto");
            String mode = "auto".equals(current) ? "claro" : "claro".equals(current) ? "oscuro" : "auto";
            prefs().edit().putString("theme", mode).apply();
            theme();
        } else if (button == 2) handler.post(this::options);
        else if (button == 3) quickSettings();
        screen.invalidate();
    }

    private void focusFavorites() {
        state.row = 1;
        state.col = Math.min(state.lastApp, state.apps.size());
    }

    // tv.sh verifica las rutas con índices, sin registrar aplicaciones ni títulos.
    private void logFocus() {
        android.util.Log.i("NothingTV", state.library ? "library " + state.index
                : state.forecastPage ? "weather" : "home " + state.row + " " + state.col);
    }

    private void openLibrary() {
        screen.showPage(1);
        state.libraryTab = state.catalog.isEmpty() ? 1 : -1;
        logFocus();
        screen.invalidate();
    }

    private AlertDialog optionsDialog;

    private final ClockFaces clocks = new ClockFaces();

    private void chooseClock() {
        if (optionsDialog != null) optionsDialog.dismiss();
        int dp = Math.max(1, Math.round(getResources().getDisplayMetrics().density));
        LinearLayout items = new LinearLayout(this);
        items.setOrientation(LinearLayout.VERTICAL);
        items.setPadding(10*dp, 4*dp, 10*dp, 0);
        for (int i=0; i<ClockFaces.NAMES.length; i++) {
            final int style = i;
            View sample = new View(this) {
                @Override protected void onMeasure(int width, int height) {
                    setMeasuredDimension(resolveSize(146*dp, width), resolveSize(44*dp, height));
                }
                @Override protected void onDraw(Canvas c) {
                    int color = state.light ? 0xFF171719 : 0xFFF2F2F2;
                    float h = getHeight() * .70f;
                    float base = (getHeight()+h)/2;
                    if (style != 0) {
                        clocks.draw(c, style == 1 ? "10:11" : "13:57", style, 0, base, h, color);
                    } else {
                        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                        p.setTypeface(screen.fonts[G.DOT]);
                        p.setTextSize(h/.7f);
                        p.setColor(color);
                        c.drawText("10", 0, base, p);
                        c.drawText(":", p.measureText("10"), base - h/7, p);
                        c.drawText("11", p.measureText("10:"), base, p);
                    }
                }
            };
            optionRow(items, ClockFaces.NAMES[i], "", "", null, sample);
        }
        AlertDialog dialog = showMenu("Reloj", items, -2, 440, screen.okDownTime);
        for (int i=0; i<items.getChildCount(); i++) {
            final int style = i;
            items.getChildAt(i).setOnClickListener(v -> {
                screen.minute.snap(1);
                state.clockStyle = style;
                prefs().edit().putInt("clockStyle", style).apply();
                dialog.dismiss();
                screen.invalidate();
            });
        }
        items.getChildAt(state.clockStyle).requestFocus();
    }

    private void backgroundToggle(LinearLayout parent) {
        android.widget.Switch toggle = new android.widget.Switch(this);
        toggle.setChecked(state.dynamicBackground);
        toggle.setClickable(false);
        toggle.setFocusable(false);
        int accent = state.light ? 0xFFD8322D : 0xFFFF625B;
        int[][] states = {{android.R.attr.state_checked}, {}};
        toggle.setThumbTintList(new android.content.res.ColorStateList(states,
                new int[]{accent, state.light ? 0xFF747478 : 0xFFBBBBBF}));
        toggle.setTrackTintList(new android.content.res.ColorStateList(states,
                new int[]{(accent & 0xFFFFFF) | 0x55000000, state.light ? 0x33000000 : 0x44FFFFFF}));
        optionRow(parent, "Fondo dinámico", "Ciclo solar y halo al navegar", "", () -> {
            state.dynamicBackground = !state.dynamicBackground;
            prefs().edit().putBoolean("dynamicBackground", state.dynamicBackground)
                    .remove("backgroundStyle").apply();
            toggle.setChecked(state.dynamicBackground);
            screen.invalidate();
        }, toggle);
    }

    private void options() {
        int dp = (int)(getResources().getDisplayMetrics().density + .5f);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(22*dp, 8*dp, 22*dp, 16*dp);

        LinearLayout home = optionSection(content, "INICIO");
        optionRow(home, "Apps favoritas", "Elige qué apps aparecen en Inicio", "", this::chooseApps);
        optionRow(home, "Recomendaciones", "Fuentes y fila Para ti",
                prefs().getBoolean("suggestions", true) ? "ACTIVAS" : "OCULTAS", this::chooseSuggestions);
        int hiddenPrograms = prefs().getStringSet("hiddenPrograms", Collections.emptySet()).size();
        if (hiddenPrograms > 0) {
            optionRow(home, "Títulos ocultos", "Volver a mostrarlos en Para ti", "" + hiddenPrograms, () -> {
                prefs().edit().remove("hiddenPrograms").apply();
                filterSuggestions();
            });
        }

        LinearLayout look = optionSection(content, "APARIENCIA");
        String iconMode = prefs().getString("icons", "lisos");
        String iconLabel = "puntos".equals(iconMode) ? "PUNTOS"
                : "originales".equals(iconMode) ? "ORIGINALES" : "LISOS";
        optionRow(look, "Iconos", "Estilo de los iconos de las apps", iconLabel, this::chooseIcons);
        optionRow(look, "Reloj", "Estilo de la hora y la temperatura", ClockFaces.NAMES[state.clockStyle], this::chooseClock);
        backgroundToggle(look);

        LinearLayout info = optionSection(content, "INFORMACIÓN");
        String city = prefs().getString("city", prefs().getString("location", ""));
        optionRow(info, "Tiempo", city.isEmpty() ? "Añade una ciudad para mostrar el tiempo" : "Ciudad del tiempo", city,
                () -> edit("location", "Ciudad para Open-Meteo (vacía para desactivar)"));
        int connected = state.accessories.size();
        optionRow(info, "Bluetooth", "Accesorios conectados y batería",
                connected == 0 ? "NINGUNO" : connected + (connected == 1 ? " CONECTADO" : " CONECTADOS"), this::accessories);
        LinearLayout system = optionSection(content, "SISTEMA");
        optionRow(system, "Actualizaciones", "Buscar e instalar una versión nueva", "", this::checkForUpdate);

        Set<String> hidden = prefs().getStringSet("hidden", Collections.emptySet());
        if (!hidden.isEmpty()) {
            LinearLayout apps = optionSection(content, "APPS");
            optionRow(apps, "Apps ocultas", "Volver a mostrarlas en la biblioteca", "" + hidden.size(), () -> {
                prefs().edit().remove("hidden").apply();
                loadApps();
                screen.invalidate();
            });
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(content);
        int scrollHeight = (hidden.isEmpty() ? 460 : 530) * dp;
        optionsDialog = showMenu("Opciones", scroll, Math.min(scrollHeight,
                (int)(getResources().getDisplayMetrics().heightPixels * .76f)), 720, -1);
    }

    private void contextMenu(String title, String[] choices, java.util.function.IntConsumer action) {
        contextMenu(title, choices, action, 0);
    }

    private void contextMenu(String title, String[] choices, java.util.function.IntConsumer action, int selected) {
        int dp = (int)(getResources().getDisplayMetrics().density + .5f);
        LinearLayout items = new LinearLayout(this);
        items.setOrientation(LinearLayout.VERTICAL);
        items.setPadding(10*dp, 4*dp, 10*dp, 0);
        for (String choice : choices) optionRow(items, choice, "", "", null);
        AlertDialog dialog = showMenu(title, items, -2, 440, screen.okDownTime);
        for (int i = 0; i < choices.length; i++) {
            final int choice = i;
            items.getChildAt(i).setOnClickListener(v -> {
                dialog.dismiss();
                action.accept(choice);
            });
        }
        items.getChildAt(selected).requestFocus();
    }

    private AlertDialog showMenu(String heading, View content, int height, int maxWidth, long openingPress) {
        int dp = (int)(getResources().getDisplayMetrics().density + .5f);
        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setPadding(0, 0, 0, 14*dp);
        GradientDrawable surface = new GradientDrawable();
        surface.setColor(state.light ? 0xFFF1F1EE : 0xFF151517);
        surface.setCornerRadius(20*dp);
        shell.setBackground(surface);
        TextView title = new TextView(this);
        title.setText(heading);
        title.setTextSize(25);
        title.setTypeface(screen.fonts[G.DOT_BOLD]);
        title.setTextColor(state.light ? 0xFF141416 : 0xFFF4F4F4);
        title.setPadding(26*dp, 20*dp, 26*dp, 8*dp);
        title.setMaxLines(2);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        shell.addView(title, new LinearLayout.LayoutParams(-1, -2));
        shell.addView(content, new LinearLayout.LayoutParams(-1, height));
        AlertDialog dialog = new AlertDialog.Builder(this, dialogTheme()).setView(shell).create();
        dialog.setOnKeyListener((d, code, event) ->
                isConfirm(code) && event.getDownTime() == openingPress);
        if (dialog.getWindow() != null)
            dialog.getWindow().setWindowAnimations(ValueAnimator.areAnimatorsEnabled() ? R.style.OptionsMotion : 0);
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(android.graphics.Color.TRANSPARENT));
            int width = Math.min((int)(getResources().getDisplayMetrics().widthPixels * .74f), maxWidth*dp);
            dialog.getWindow().setLayout(width, -2);
        }
        return dialog;
    }

    private static boolean isConfirm(int key) {
        return key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER;
    }

    private void checkForUpdate() {
        ProgressDialog progress = new ProgressDialog(this, dialogTheme());
        progress.setMessage("Buscando actualizaciones…");
        progress.setIndeterminate(true);
        progress.setCancelable(false);
        progress.show();
        worker.execute(() -> {
            try {
                HttpURLConnection connection = (HttpURLConnection) new URL(RELEASE_API).openConnection();
                connection.setConnectTimeout(12000);
                connection.setReadTimeout(12000);
                connection.setRequestProperty("Accept", "application/vnd.github+json");
                connection.setRequestProperty("User-Agent", "NothingTV");
                int status = connection.getResponseCode();
                if (status == 404) throw new Exception("Aún no hay una versión publicada en GitHub.");
                if (status < 200 || status >= 300) throw new Exception("GitHub respondió con el código " + status + ".");
                BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream(), "UTF-8"));
                StringBuilder body = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) body.append(line);
                reader.close();
                connection.disconnect();
                JSONObject release = new JSONObject(body.toString());
                String tag = release.optString("tag_name", "");
                String assetUrl = null;
                org.json.JSONArray assets = release.optJSONArray("assets");
                if (assets != null) for (int i = 0; i < assets.length(); i++) {
                    JSONObject asset = assets.getJSONObject(i);
                    if ("NothingTV.apk".equalsIgnoreCase(asset.optString("name"))) {
                        assetUrl = asset.optString("browser_download_url", null);
                        break;
                    }
                }
                if (assetUrl == null) throw new Exception("La última publicación no contiene NothingTV.apk.");
                String installed = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
                if (compareVersions(tag, installed) <= 0) {
                    handler.post(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        progress.dismiss();
                        new AlertDialog.Builder(this, dialogTheme()).setTitle("NothingTV está actualizado")
                                .setMessage("Versión instalada: " + installed + "\nÚltima versión: " + tag)
                                .setPositiveButton("Aceptar", null).show();
                    });
                    return;
                }
                String finalAssetUrl = assetUrl;
                handler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    progress.dismiss();
                    new AlertDialog.Builder(this, dialogTheme()).setTitle("Actualización disponible")
                            .setMessage("NothingTV " + tag + " está disponible.\n\nLa instalación conservará tus ajustes.")
                            .setNegativeButton("Ahora no", null)
                            .setPositiveButton("Descargar e instalar", (d, which) -> downloadUpdate(finalAssetUrl, tag))
                            .show();
                });
            } catch (Exception error) {
                handler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    progress.dismiss();
                    new AlertDialog.Builder(this, dialogTheme()).setTitle("No se pudo buscar")
                            .setMessage(error.getMessage() == null ? "Comprueba la conexión e inténtalo de nuevo." : error.getMessage())
                            .setPositiveButton("Aceptar", null).show();
                });
            }
        });
    }

    private static int compareVersions(String a, String b) {
        String[] left = a == null ? new String[0] : a.replaceFirst("^[vV]", "").split("[.+-]");
        String[] right = b == null ? new String[0] : b.replaceFirst("^[vV]", "").split("[.+-]");
        for (int i = 0; i < Math.max(left.length, right.length); i++) {
            int x = i < left.length ? parseVersionPart(left[i]) : 0;
            int y = i < right.length ? parseVersionPart(right[i]) : 0;
            if (x != y) return Integer.compare(x, y);
        }
        return 0;
    }

    private static int parseVersionPart(String value) {
        try { return Integer.parseInt(value.replaceAll("[^0-9].*$", "")); }
        catch (Exception ignored) { return 0; }
    }

    private void downloadUpdate(String url, String tag) {
        if (android.os.Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(this, dialogTheme()).setTitle("Permiso de instalación")
                    .setMessage("Android necesita permiso para instalar NothingTV desde esta app. Actívalo y vuelve a pulsar Actualizaciones.")
                    .setNegativeButton("Cancelar", null)
                    .setPositiveButton("Abrir ajustes", (d, which) -> {
                        Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                android.net.Uri.parse("package:" + getPackageName()));
                        startActivity(intent);
                    }).show();
            return;
        }
        ProgressDialog progress = new ProgressDialog(this, dialogTheme());
        progress.setTitle("Actualizando NothingTV");
        progress.setMessage("Descargando " + tag + "…");
        progress.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        progress.setIndeterminate(true);
        progress.setCancelable(false);
        progress.show();
        worker.execute(() -> {
            File apk = null;
            try {
                HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(30000);
                connection.setInstanceFollowRedirects(true);
                int length = connection.getContentLength();
                handler.post(() -> { if (!isFinishing()) { progress.setIndeterminate(length <= 0); if (length > 0) progress.setMax(length); } });
                File dir = getExternalFilesDir("updates");
                if (dir == null) throw new Exception("No hay almacenamiento disponible.");
                apk = new File(dir, "NothingTV.apk");
                File partial = new File(dir, "NothingTV.apk.part");
                InputStream input = connection.getInputStream();
                FileOutputStream output = new FileOutputStream(partial);
                byte[] buffer = new byte[32768];
                int count, total = 0;
                while ((count = input.read(buffer)) != -1) {
                    output.write(buffer, 0, count);
                    total += count;
                    if (length > 0) {
                        int now = total;
                        handler.post(() -> { if (!isFinishing()) progress.setProgress(now); });
                    }
                }
                output.getFD().sync();
                output.close();
                input.close();
                connection.disconnect();
                if (!partial.renameTo(apk)) throw new Exception("No se pudo guardar el APK descargado.");
                PackageInfo candidate = getPackageManager().getPackageArchiveInfo(apk.getAbsolutePath(), 0);
                if (candidate == null || !getPackageName().equals(candidate.packageName))
                    throw new Exception("El archivo descargado no es una actualización válida de NothingTV.");
                PackageInfo current = getPackageManager().getPackageInfo(getPackageName(), 0);
                long candidateCode = android.os.Build.VERSION.SDK_INT >= 28 ? candidate.getLongVersionCode() : candidate.versionCode;
                long currentCode = android.os.Build.VERSION.SDK_INT >= 28 ? current.getLongVersionCode() : current.versionCode;
                if (candidateCode <= currentCode) throw new Exception("La versión descargada no es más nueva que la instalada.");
                int sessionId = getPackageManager().getPackageInstaller().createSession(
                        new android.content.pm.PackageInstaller.SessionParams(android.content.pm.PackageInstaller.SessionParams.MODE_FULL_INSTALL));
                android.content.pm.PackageInstaller installer = getPackageManager().getPackageInstaller();
                android.content.pm.PackageInstaller.Session session = installer.openSession(sessionId);
                InputStream fileIn = new java.io.FileInputStream(apk);
                OutputStream sessionOut = session.openWrite("NothingTV.apk", 0, apk.length());
                byte[] chunk = new byte[32768];
                while ((count = fileIn.read(chunk)) != -1) sessionOut.write(chunk, 0, count);
                session.fsync(sessionOut);
                fileIn.close();
                sessionOut.close();
                Intent statusIntent = new Intent(this, UpdateInstallReceiver.class).setAction(INSTALL_STATUS_ACTION);
                // PackageInstaller añade el estado y la acción de confirmación al Intent.
                int flags = PendingIntent.FLAG_UPDATE_CURRENT;
                if (android.os.Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
                PendingIntent callback = PendingIntent.getBroadcast(this, sessionId, statusIntent, flags);
                session.commit(callback.getIntentSender());
                session.close();
                handler.post(() -> progress.dismiss());
            } catch (Exception error) {
                if (apk != null) apk.delete();
                String message = error.getMessage() == null ? "Comprueba la conexión e inténtalo de nuevo." : error.getMessage();
                handler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    progress.dismiss();
                    new AlertDialog.Builder(this, dialogTheme()).setTitle("No se pudo actualizar")
                            .setMessage(message).setPositiveButton("Aceptar", null).show();
                });
            }
        });
    }

    private LinearLayout optionSection(LinearLayout parent, String title) {
        TextView heading = new TextView(this);
        heading.setText(title);
        heading.setTextSize(11);
        heading.setTypeface(screen.fonts[G.DOT_BOLD]);
        heading.setLetterSpacing(.12f);
        heading.setTextColor(state.light ? 0xFF77777B : 0xFF8F8F94);
        heading.setPadding(5, 9, 5, 4);
        parent.addView(heading, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable panel = new GradientDrawable();
        panel.setColor(state.light ? 0xFFFFFFFF : 0xFF1E1E21);
        panel.setCornerRadius(12 * getResources().getDisplayMetrics().density);
        rows.setBackground(panel);
        LinearLayout.LayoutParams rowsParams = new LinearLayout.LayoutParams(-1, -2);
        rowsParams.bottomMargin = 12 * (int)(getResources().getDisplayMetrics().density + .5f);
        parent.addView(rows, rowsParams);
        return rows;
    }

    private void optionRow(LinearLayout parent, String title, String detail, String value, Runnable action) {
        optionRow(parent, title, detail, value, action, null);
    }

    private void optionRow(LinearLayout parent, String title, String detail, String value,
                           Runnable action, View accessory) {
        int dp = (int)(getResources().getDisplayMetrics().density + .5f);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(16*dp, 5*dp, 14*dp, 5*dp);
        row.setMinimumHeight(52*dp);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setFocusable(true);
        row.setClickable(true);
        GradientDrawable normal = new GradientDrawable();
        normal.setColor(android.graphics.Color.TRANSPARENT);
        normal.setCornerRadius(9*dp);
        GradientDrawable focused = new GradientDrawable();
        focused.setColor(state.light ? 0xFFE9E9E5 : 0xFF303034);
        focused.setCornerRadius(9*dp);
        android.graphics.drawable.StateListDrawable bg = new android.graphics.drawable.StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused}, focused);
        bg.addState(new int[]{}, normal);
        row.setBackground(bg);

        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(this);
        name.setText(title);
        name.setTextSize(16);
        name.setTypeface(screen.fonts[G.SANS]);
        name.setTextColor(state.light ? 0xFF171719 : 0xFFF2F2F2);
        TextView description = new TextView(this);
        description.setText(detail);
        description.setTextSize(12);
        description.setTextColor(state.light ? 0xFF747478 : 0xFFAAAAAE);
        labels.addView(name);
        if (!detail.isEmpty()) labels.addView(description);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        if (!value.isEmpty()) {
            TextView stateText = new TextView(this);
            stateText.setText(value);
            stateText.setTextSize(11);
            stateText.setLetterSpacing(.04f);
            stateText.setTextColor(state.light ? 0xFF66666B : 0xFFB8B8BC);
            row.addView(stateText, new LinearLayout.LayoutParams(-2, -2));
        }
        if (accessory != null) {
            row.addView(accessory, new LinearLayout.LayoutParams(-2, -2));
        } else {
            TextView arrow = new TextView(this);
            arrow.setText("›");
            arrow.setTextSize(23);
            arrow.setTextColor(state.light ? 0xFF77777B : 0xFF99999D);
            arrow.setPadding(10*dp, 0, 0, 0);
            row.addView(arrow, new LinearLayout.LayoutParams(-2, -2));
        }
        if (action != null) row.setOnClickListener(v -> action.run());
        parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    private void chooseIcons() {
        String[] modes = {"lisos", "puntos", "originales"};
        String current = prefs().getString("icons", "lisos");
        int selected = Math.max(0, java.util.Arrays.asList(modes).indexOf(current));
        new AlertDialog.Builder(this, dialogTheme()).setTitle("Iconos")
                .setSingleChoiceItems(new String[]{"Lisos", "Puntos", "Originales"}, selected, (dialog, i) -> {
                    dialog.dismiss();
                    if (i == selected) return;
                    prefs().edit().putString("icons", modes[i]).apply();
                    generation++;
                    screen.iconMode = modes[i];
                    icons.clear();
                    pending.clear();
                    screen.invalidate();
                }).show();
    }

    private Bitmap originalIcon(String pkg) throws Exception {
        Drawable d = icon(getPackageManager().getApplicationInfo(pkg, 0));
        Bitmap image = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, 256, 256);
        d.draw(new Canvas(image));
        // Estos logos llegan casi al borde. Prolonga el fondo hasta las esquinas.
        int inset;
        switch (pkg) {
            case "com.stremio.one": inset = 24; break;
            case "com.android.vending": inset = 28; break;
            case "com.android.tv.settings": inset = 20; break;
            default: return image;
        }
        Bitmap result = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(result);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        if ("com.stremio.one".equals(pkg)) {
            paint.setShader(new LinearGradient(0, 0, 256, 0, image.getPixel(4, 128),
                    image.getPixel(251, 128), Shader.TileMode.CLAMP));
            canvas.drawPaint(paint);
            paint.setShader(null);
        }
        canvas.drawBitmap(image, null, new Rect(inset, inset, 256 - inset, 256 - inset), paint);
        return result;
    }

    private void edit(String key, String title) {
        EditText text = new EditText(new ContextThemeWrapper(this, dialogTheme()));
        text.setSingleLine(true);
        text.setFilters(new InputFilter[]{new InputFilter.LengthFilter(32)});
        text.setText(prefs().getString(key,""));
        new AlertDialog.Builder(this, dialogTheme()).setTitle(title).setView(text)
                .setNegativeButton("Cancelar", null).setPositiveButton("Guardar", (dialog,i) -> {
                    String value = text.getText().toString().trim();
                    SharedPreferences.Editor change = prefs().edit().putString(key, value);
                    if (key.equals("location")) {
                        weatherGeneration++;
                        forecast = null;
                        state.weather = "";
                        state.weatherLoading = false;
                        lastWeather = 0;
                        change.putString("city", value).remove("city_lat").remove("city_lon");
                    }
                    change.apply();
                    refresh();
                }).show();
    }

    private void libraryPress(boolean held) {
        if (state.catalog.isEmpty()) return;
        String pkg = state.catalog.get(state.index);
        if (!held) {
            launchApp(pkg, "app");
            return;
        }
        boolean pinned = state.apps.contains(pkg);
        List<String> actions = new ArrayList<>(Arrays.asList(
                pinned ? "Quitar de favoritos" : "Añadir a favoritos", "Ocultar en NothingTV", "Información"));
        if (pinned) actions.add(0, "Mover favorito");
        String[] choices = actions.toArray(new String[0]);
        contextMenu(names.get(pkg), choices, i -> {
            if (pinned && i == 0) {
                moveFavorite(pkg);
                return;
            }
            if (pinned) i--;
            if (i == 2) {
                start(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + pkg)));
                return;
            }
            List<String> next = new ArrayList<>(state.apps);
            if (i == 1) {
                Set<String> hidden = new HashSet<>(prefs().getStringSet("hidden", Collections.emptySet()));
                hidden.add(pkg);
                prefs().edit().putStringSet("hidden", hidden).apply();
                next.remove(pkg);
            } else if (pinned) next.remove(pkg);
            else if (next.size() < Ui.MAX_APPS) next.add(pkg);
            else { notice("Quita primero un favorito (máximo 8)"); return; }
            saveOrder(next);
            loadApps();
            screen.invalidate();
        });
    }

    /** Marcar y desmarcar apps; el orden es el orden en que se marcan. */
    private void chooseApps() {
        final List<String> all = new ArrayList<>(state.catalog);
        final List<String> picked = new ArrayList<String>(state.apps);
        CharSequence[] names = new CharSequence[all.size()];
        boolean[] checked = new boolean[all.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = this.names.get(all.get(i));
            checked[i] = picked.contains(all.get(i));
        }
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle("Apps en la pantalla (máximo " + Ui.MAX_APPS + ")")
                .setMultiChoiceItems(names, checked, new DialogInterface.OnMultiChoiceClickListener() {
                    @Override public void onClick(DialogInterface d, int which, boolean on) {
                        if (on && picked.size() >= Ui.MAX_APPS) {
                            ((AlertDialog)d).getListView().setItemChecked(which, false);
                            notice("Máximo 8 favoritos");
                        } else if (on) picked.add(all.get(which));
                        else picked.remove(all.get(which));
                    }
                })
                .setPositiveButton("Guardar", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        saveOrder(picked);
                        loadApps();
                        screen.invalidate();
                    }
                })
                .show();
    }

    @Override public void onBackPressed() {
        if (state.moving) drop();
        else if (state.page() != 0) {
            screen.showPage(0);
            if (state.row == 0) state.col = 0;
            logFocus();
        }
        else finish();
    }

    private static Bitmap bitmap(Mono m) {
        return Bitmap.createBitmap(m.pixels, m.width, m.height, Bitmap.Config.ARGB_8888);
    }

    /**
     * La figura de una app, guardada en disco para calcularla una sola vez. Se vuelve a calcular si se
     * actualiza la app, NothingTV o el dibujo propio.
     */
    private Mono mono(String pkg) {
        File dir = new File(getCacheDir(), "figuras");
        File saved = new File(dir, pkg + "@" + stamp(pkg) + ".png");
        Bitmap b = saved.isFile() ? BitmapFactory.decodeFile(saved.getPath()) : null;
        if (b != null) {
            int[] px = new int[b.getWidth() * b.getHeight()];
            b.getPixels(px, 0, b.getWidth(), 0, 0, b.getWidth(), b.getHeight());
            return Mono.of(px, b.getWidth(), b.getHeight());
        }
        Mono m = custom(pkg);
        if (m == null) m = bundledIcon(pkg);
        if (m == null) m = shape(pkg);
        if (m == null) return null;
        dir.mkdirs();
        File[] old = dir.listFiles();
        if (old != null) for (File f : old)
            if (f.getName().startsWith(pkg + "@")) f.delete();
        // Se escribe aparte y se renombra, para no dejar un archivo a medias.
        File half = new File(dir, pkg + "@.tmp");
        try {
            FileOutputStream out = new FileOutputStream(half);
            try {
                bitmap(m).compress(Bitmap.CompressFormat.PNG, 100, out);
            } finally {
                out.close();
            }
            half.renameTo(saved);
        } catch (Exception ignored) {}
        return m;
    }

    /** Cambia cuando hay que volver a calcular la figura. */
    private String stamp(String pkg) {
        PackageManager pm = getPackageManager();
        long app = 0, own = 0;
        try {
            app = pm.getPackageInfo(pkg, 0).lastUpdateTime;
            own = pm.getPackageInfo(getPackageName(), 0).lastUpdateTime;
        } catch (Exception ignored) {}
        File dir = getExternalFilesDir("icons");
        return app + "-" + own + "-" + (dir == null ? 0 : new File(dir, pkg + ".png").lastModified());
    }

    /** Dibujo propio: Android/data/com.aaronsr.nothingtv/files/icons/<paquete>.png */
    private Mono custom(String pkg) {
        File dir = getExternalFilesDir("icons");
        if (dir == null) return null;
        File file = new File(dir, pkg + ".png");
        if (!file.isFile()) return null;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), options);
        if (options.outWidth < 1 || options.outHeight < 1) return null;
        options.inJustDecodeBounds = false;
        options.inSampleSize = 1;
        while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 768)
            options.inSampleSize *= 2;
        return drawnIcon(BitmapFactory.decodeFile(file.getPath(), options));
    }

    private Mono bundledIcon(String pkg) {
        try (InputStream input = getAssets().open("icons/" + pkg + ".png")) {
            return drawnIcon(BitmapFactory.decodeStream(input));
        } catch (java.io.IOException ignored) {
            return null;
        }
    }

    private static Mono drawnIcon(Bitmap image) {
        if (image == null) return null;
        float k = Math.min(1f, 512f / Math.max(image.getWidth(), image.getHeight()));
        int w = Math.max(16, Math.round(image.getWidth() * k)), h = Math.max(16, Math.round(image.getHeight() * k));
        int[] px = new int[w * h];
        Bitmap.createScaledBitmap(image, w, h, true).getPixels(px, 0, w, 0, 0, w, h);
        return Mono.from(px, w, h, false);
    }

    private Mono shape(String pkg) {
        try {
            Drawable drawable = icon(getPackageManager().getApplicationInfo(pkg, 0));
            int size = 384;
            if (drawable instanceof AdaptiveIconDrawable) {
                AdaptiveIconDrawable adaptive = (AdaptiveIconDrawable) drawable;
                if (android.os.Build.VERSION.SDK_INT >= 33) {
                    Mono themed = iconLayer(adaptive.getMonochrome(), size);
                    if (themed != null) return themed;
                }
                Mono foreground = iconLayer(adaptive.getForeground(), size);
                if (foreground != null) return foreground;
            }
            Mono extracted = Mono.from(iconPixels(drawable, size), size, size);
            return extracted != null && !extracted.isSolidBlock() ? extracted : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static Mono iconLayer(Drawable layer, int size) {
        if (layer == null) return null;
        return Mono.fromLayer(iconPixels(layer, size), size, size);
    }

    private static int[] iconPixels(Drawable drawable, int size) {
        Bitmap image = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        drawable.setBounds(0, 0, size, size);
        drawable.draw(new Canvas(image));
        int[] pixels = new int[size * size];
        image.getPixels(pixels, 0, size, 0, 0, size, size);
        return pixels;
    }

    /** El icono en su mayor resolución, no en la que corresponde a la densidad del TV. */
    @SuppressWarnings("deprecation")
    private Drawable icon(ApplicationInfo app) throws Exception {
        Drawable d = null;
        if (app.icon != 0) try {
            d = getPackageManager().getResourcesForApplication(app)
                    .getDrawableForDensity(app.icon, DisplayMetrics.DENSITY_XXXHIGH);
        } catch (Exception ignored) {}
        if (d == null) d = getPackageManager().getApplicationIcon(app);
        d.setFilterBitmap(true);
        return d;
    }

    private final class Screen extends View implements G {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Typeface[] fonts;
        private Canvas canvas;
        private final Motion launchPress = new Motion(0);
        private boolean okDown;
        // API 29+: reutiliza las órdenes de dibujo sin mantener una captura de pantalla.
        private final RowDisplayList rows = android.os.Build.VERSION.SDK_INT >= 29 ? new RowDisplayList() : null;
        private boolean rowsDirty = true;
        private final Paint circlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final DashPathEffect dashes = new DashPathEffect(new float[]{5,4}, 0);
        private final Path dashedOutline = new Path();

        @Override public void invalidate() {
            rowsDirty = true;
            super.invalidate();
        }

        @Override public boolean beginRows() {
            if (rows == null || !canvas.isHardwareAccelerated()) return true;
            // Durante una transición estos comandos caducan en el siguiente fotograma.
            if (focus.running() || page.running() || favoriteColor.running() || homeScroll.running()
                    || launchPress.running() || cards.running() || catalog.running() || state.moving) {
                rowsDirty = true;
                return true;
            }
            if (rowsDirty || !rows.ready()) {
                canvas = rows.record(canvas);
                return true;
            }
            rows.draw(canvas);
            return false;
        }

        @Override public void endRows() {
            if (rows != null && rows.recording()) {
                canvas = rows.finish();
                rowsDirty = state.iconLoading || state.posterLoading || state.suggestionsSkeleton;
            }
        }

        private long okDownTime;
        private final Runnable holdConfirm = () -> {
            if (!okDown || !hasWindowFocus() || state.moving) return;
            launchPress.to(0, 100);
            if (state.library && state.libraryTab < 0 && !state.catalog.isEmpty()) {
                okDown = false;
                libraryPress(true);
            } else if (state.page() == 0 && state.row == 1 && state.col < state.apps.size()) {
                okDown = false;
                favoriteMenu(state.apps.get(state.col));
            } else if (state.page() == 0 && Ui.State.mediaRow(state.row) && state.col < state.media(state.row).size()) {
                okDown = false;
                programMenu(state.media(state.row).get(state.col));
            } else if (state.page() == 0 && state.row == 2 && state.col < inputIds.size()) {
                okDown = false;
                int input = state.col;
                contextMenu(state.inputs.get(input), new String[]{"Cambiar nombre"}, i -> {
                    if (input < inputIds.size()) renameInput(input);
                });
            }
        };

        private void cancelConfirm() {
            launchPress.to(0, 120);
            okDown = false;
            handler.removeCallbacks(holdConfirm);
        }

        @Override public void onWindowFocusChanged(boolean focused) {
            super.onWindowFocusChanged(focused);
            if (!focused) cancelConfirm();
            else invalidate();
        }
        private String iconMode = "lisos";
        private String lastIcon, lastKey;

        Screen(Context c) {
            super(c);
            setFocusable(true);
            fonts = new Typeface[] {Typeface.create("sans-serif", Typeface.NORMAL),
                    Typeface.createFromAsset(c.getAssets(), "doto900.ttf"),
                    Typeface.createFromAsset(c.getAssets(), "doto700.ttf")};
        }

        private final Motion page = new Motion(1), tab = new Motion(0), tabFocus = new Motion(0);
        private final Motion focus = new Motion(1), cards = new Motion(1), catalog = new Motion(1);
        private final Motion minute = new Motion(1);
        private String displayedTime;
        private final Runnable ambientFrame = this::drawAmbientFrame;
        private void drawAmbientFrame() {
            framePending = false;
            if (foreground && hasWindowFocus() && isShown() && !focus.running()
                    && !page.running() && !haloStrength.running() && !homeScroll.running()) super.invalidate();
        }

        void pauseDrawing() {
            removeCallbacks(ambientFrame);
            removeCallbacks(releaseHalo);
            framePending = false;
            cancelConfirm();
            launchPress.snap(0);
            haloStrength.snap(0);
            hadFocusHalo = false;
        }

        void resumeDrawing() {
            iconMode = prefs().getString("icons", "lisos");
            invalidate();
        }
        private boolean framePending;

        private void scheduleAmbientFrame() {
            if (!foreground || framePending || !isShown() || !hasWindowFocus()) return;
            framePending = true;
            postOnAnimationDelayed(ambientFrame, 190);
        }

        private final Motion weather = new Motion(1), player = new Motion(1), homeScroll = new Motion(0);
        private int lastFocus = Integer.MIN_VALUE, lastCatalogPage, lastCardsPage, lastWeather;
        private boolean hadCards, hadTrack;
        private final Motion backdrop = new Motion(1), favoriteColor = new Motion(1);
        private String tintedFavorite;
        private final Motion haloX = new Motion(128), haloY = new Motion(0), haloStrength = new Motion(0);
        private boolean hadFocusHalo;
        private final Runnable releaseHalo = () -> haloStrength.to(0, 1550);
        private final Paint backdropPaint = new Paint(Paint.DITHER_FLAG);
        private PosterArt backdropPoster;
        private Shader previousBackdrop, currentBackdrop;
        private float backdropTop;

        @Override public void ambientBackdrop(float cardTop) {
            PosterArt poster = null;
            if (Ui.State.mediaRow(state.row) && state.col >= 0 && state.col < state.media(state.row).size()) {
                Ui.Program item = state.media(state.row).get(state.col);
                poster = images.get(item.pkg + "|" + item.image);
            }
            if (poster != backdropPoster || cardTop != backdropTop) {
                if (backdrop.value >= .5f) previousBackdrop = currentBackdrop;
                backdropPoster = poster;
                backdropTop = cardTop;
                currentBackdrop = poster == null ? null : backdropShader(poster.accent, cardTop);
                if (ValueAnimator.areAnimatorsEnabled()) backdrop.reveal(330);
                else backdrop.snap(1);
            }
            if (backdrop.value == 1) previousBackdrop = null;
            int opacity = state.light ? 72 : 30;
            drawBackdrop(previousBackdrop, opacity * (1 - backdrop.value));
            drawBackdrop(currentBackdrop, opacity * backdrop.value);
        }

        private int posterTint(Bitmap poster) {
            float[] hsv = new float[3];
            double hueX = 0, hueY = 0, weightSum = 0;
            for (int row = 1; row <= 7; row++) {
                for (int column = 1; column <= 8; column++) {
                    int pixel = poster.getPixel(column * poster.getWidth() / 9,
                            row * poster.getHeight() / 8);
                    Color.colorToHSV(pixel, hsv);
                    float weight = hsv[1] * hsv[1] * hsv[2] * Color.alpha(pixel) / 255f;
                    double angle = Math.toRadians(hsv[0]);
                    hueX += Math.cos(angle) * weight;
                    hueY += Math.sin(angle) * weight;
                    weightSum += weight;
                }
            }
            float hue = (float) ((Math.toDegrees(Math.atan2(hueY, hueX)) + 360) % 360);
            float saturation = (float) (.44 * Math.min(1, Math.hypot(hueX, hueY) /
                    Math.max(2, weightSum)));
            return Color.HSVToColor(new float[] {hue, saturation, .80f});
        }

        private Shader backdropShader(int tint, float top) {
            int rgb = tint & 0x00FFFFFF;

            RadialGradient fade = new RadialGradient(0, 0, 1,
                    new int[] {rgb | 0xFF000000, rgb | 0x90000000, rgb | 0x24000000, rgb},
                    new float[] {0, .40f, .73f, 1}, Shader.TileMode.CLAMP);
            Matrix spread = new Matrix();
            spread.setScale(Ui.WIDTH * .72f, Ui.HEIGHT - top + 134);
            spread.postTranslate(Ui.WIDTH * .5f, Ui.HEIGHT);
            fade.setLocalMatrix(spread);
            return fade;
        }

        private void drawBackdrop(Shader shader, float opacity) {
            if (shader == null || opacity < 1) return;
            backdropPaint.setShader(shader);
            backdropPaint.setAlpha(Math.round(opacity));
            canvas.drawRect(0, backdropTop - 135, Ui.WIDTH, Ui.HEIGHT, backdropPaint);
        }

        private final class Motion {
            float value, target;
            ValueAnimator animator;

            Motion(float initial) { snap(initial); }

            boolean running() { return animator != null && animator.isRunning(); }

            void snap(float end) {
                if (animator != null) animator.cancel();
                value = target = end;
            }

            void to(float end, long duration) {
                if (target == end) return;
                if (animator != null) animator.cancel();
                target = end;
                animator = ValueAnimator.ofFloat(value, end);
                animator.setDuration(duration);
                animator.setInterpolator(this == haloStrength ? new android.view.animation.AccelerateDecelerateInterpolator()
                        : this == minute ? new android.view.animation.LinearInterpolator()
                        : new android.view.animation.PathInterpolator(.23f, 1, .32f, 1));
                animator.addUpdateListener(a -> {
                    value = (Float) a.getAnimatedValue();
                    if (this != haloStrength && this != haloX && this != haloY && this != minute
                            && this != tab && this != tabFocus && this != weather && this != player)
                        rowsDirty = true;
                    // ValueAnimator ya entrega el cambio en el pulso del compositor.
                    Screen.super.invalidate();
                });
                animator.start();
            }

            void reveal(long duration) {
                snap(0);
                to(1, duration);
            }
        }

        void showPage(int next) {
            int previous = state.page();
            if (previous == next) return;
            state.library = next == 1;
            state.forecastPage = next == 2;
            if (state.forecastPage && !state.weatherLoading) network();
            if (next != 0) {
                backdrop.snap(1);
                backdropPoster = null;
                previousBackdrop = currentBackdrop = null;
                backdropPaint.setShader(null);
            }
            state.pageDirection = Integer.compare(next, previous);
            tab.to(next, 240);
            page.reveal(300);
            invalidate();
        }

        private void updateMotion() {
            int header = state.headerColumn();
            boolean tabSelected = header >= 0 && header < 3;
            int selection = state.library ? 10000 + (header < 0 ? state.index : 1000 + header)
                    : 100 * state.row + state.col;
            int catalogPage = state.index / Navigation.PAGE;
            int cardsPage = state.mediaIndex(state.row) / 5;
            boolean hasCards = !state.programs.isEmpty() || !state.resumed.isEmpty();
            int weatherMode = !state.weather.isEmpty() ? 2 : state.weatherConfigured || state.weatherLoading ? 1 : 0;
            boolean hasTrack = state.track != null;
            boolean first = lastFocus == Integer.MIN_VALUE;
            float scrollTarget = Ui.homeScrollTarget(state);
            if (first || state.page() != 0 || !ValueAnimator.areAnimatorsEnabled()) homeScroll.snap(scrollTarget);
            else homeScroll.to(scrollTarget, 260);
            state.homeOffset = homeScroll.value;

            String favorite = state.page() == 0 && state.row == 1 && state.col < state.apps.size()
                    ? state.apps.get(state.col) : null;
            if (!Objects.equals(tintedFavorite, favorite)) {
                state.previousFavorite = tintedFavorite;
                tintedFavorite = favorite;
                if (first || state.library || !ValueAnimator.areAnimatorsEnabled()) favoriteColor.snap(1);
                else favoriteColor.reveal(165);
            }
            boolean catalogFocus = state.library && header < 0 && !state.catalog.isEmpty();
            boolean animateHalo = foreground && state.dynamicBackground && ValueAnimator.areAnimatorsEnabled();
            state.haloTime = animateHalo ? SystemClock.uptimeMillis() : -1;
            boolean focusHalo = animateHalo && (catalogFocus || (state.page() == 0 && state.row == 1));
            if (focusHalo && (selection != lastFocus || !hadFocusHalo)) {
                float center = catalogFocus ? Ui.libraryX(state.index) + 48 : 128 + state.col * 136f;
                float centerY = Ui.haloCenterY(state);
                if (haloStrength.value > 0) {
                    haloX.to(center, 300);
                    haloY.to(centerY, 300);
                } else {
                    haloX.snap(center);
                    haloY.snap(centerY);
                }
                removeCallbacks(releaseHalo);
                haloStrength.to(1, 620);
                postDelayed(releaseHalo, 1250);
            } else if (!animateHalo || (!focusHalo && hadFocusHalo)) {
                removeCallbacks(releaseHalo);
                if (animateHalo) haloStrength.to(0, 900);
                else if (haloStrength.value != 0 || haloStrength.target != 0) haloStrength.snap(0);
            }
            hadFocusHalo = focusHalo;
            state.haloX = haloX.value;
            state.haloY = haloY.value;
            state.haloStrength = haloStrength.value;
            state.favoriteTint = favoriteColor.value;
            if (state.favoriteTint == 1) state.previousFavorite = null;

            if (first || !ValueAnimator.areAnimatorsEnabled()) {
                tab.snap(state.page());
                tabFocus.snap(tabSelected ? 1 : 0);
                page.snap(1);
                focus.snap(1);
                catalog.snap(1);
                cards.snap(1);
                weather.snap(1);
                player.snap(1);
                if (first && ValueAnimator.areAnimatorsEnabled()) page.reveal(300);
            } else {
                tabFocus.to(tabSelected ? 1 : 0, 120);
                if (selection != lastFocus) focus.reveal(120);
                if (catalogPage != lastCatalogPage && state.library) {
                    state.libraryDirection = Integer.compare(catalogPage, lastCatalogPage);
                    catalog.reveal(180);
                }
                if (hasCards && (!hadCards || cardsPage != lastCardsPage) && state.page() == 0) {
                    state.cardsDirection = hadCards ? Integer.compare(cardsPage, lastCardsPage) : 0;
                    cards.reveal(200);
                }
                if (weatherMode != lastWeather && state.page() == 0) weather.reveal(200);
                if (hasTrack && !hadTrack && state.page() == 0) player.reveal(200);
            }
            lastFocus = selection;
            lastCatalogPage = catalogPage;
            lastCardsPage = cardsPage;
            hadCards = hasCards;
            lastWeather = weatherMode;
            hadTrack = hasTrack;
            state.tabPosition = tab.value;
            state.tabFocus = tabFocus.value;
            state.pageReveal = page.value;
            state.focusReveal = focus.value;
            state.launchPress = launchPress.value;
            state.libraryReveal = catalog.value;
            state.cardsReveal = cards.value;
            boolean visible = state.page() == 0 && state.homeOffset < 200
                    && hasWindowFocus() && ValueAnimator.areAnimatorsEnabled();
            state.ambientMs = visible ? SystemClock.uptimeMillis() : -1;
            if ((visible || (state.forecastPage && ValueAnimator.areAnimatorsEnabled())) && !state.weather.isEmpty()) scheduleAmbientFrame();
            if (!state.time.equals(displayedTime)) {
                if (visible && state.track == null && displayedTime != null) {
                    Ui.prepareMinute(state, displayedTime);
                    minute.reveal(state.clockStyle == 0 ? 1000 : state.clockStyle == 1 ? 540 : 760);
                } else minute.snap(1);
                displayedTime = state.time;
            }
            state.minuteReveal = minute.value;
            state.weatherReveal = weather.value;
            state.playerReveal = player.value;
        }

        @Override protected void onDetachedFromWindow() {
            removeCallbacks(ambientFrame);
            framePending = false;
            if (rows != null) rows.clear();
            minute.snap(1);
            tab.snap(state.page());
            tabFocus.snap(tabFocus.target);
            page.snap(1);
            focus.snap(1);
            catalog.snap(1);
            cards.snap(1);
            weather.snap(1);
            player.snap(1);
            backdrop.snap(1);
            homeScroll.snap(0);
            favoriteColor.snap(1);
            removeCallbacks(releaseHalo);
            haloY.snap(0);
            haloX.snap(128);
            haloStrength.snap(0);
            hadFocusHalo = false;
            super.onDetachedFromWindow();
        }

        @Override public void beginHomeViewport(float offset) {
            canvas.save();
            canvas.clipRect(0, 84, Ui.WIDTH, Ui.HEIGHT);
            canvas.translate(0, -offset);
        }

        @Override public void endHomeViewport() {
            canvas.restore();
        }

        @Override public void beginMotion(float left, float top, float right, float bottom,
                                          float dx, float dy, float opacity) {
            canvas.save();
            canvas.translate(dx, dy);
            if (opacity < 1) canvas.saveLayerAlpha(left, top, right, bottom, Math.round(255 * opacity));
            else canvas.save();
        }

        @Override public void endMotion() {
            canvas.restore();
            canvas.restore();
        }

        private final android.util.LruCache<Integer, Bitmap> weatherIcons = new android.util.LruCache<>(24);

        private void forecastIcon(int code, boolean day, float x, float y, float scale) {
            if (scale < .5f) {
                int key = code*4 + (day ? 2 : 0) + (state.light ? 1 : 0);
                Bitmap icon = weatherIcons.get(key);
                if (icon == null) {
                    icon = Bitmap.createBitmap(104, 104, Bitmap.Config.ARGB_8888);
                    Canvas target = canvas;
                    canvas = new Canvas(icon);
                    canvas.translate(52, 52);
                    canvas.scale(.65f, .65f);
                    canvas.translate(-(18 + 82 * (34f/3)), -Ui.HERO_CENTER);
                    Ui.weatherIcon(this, code, day, state.light, -1);
                    canvas = target;
                    weatherIcons.put(key, icon);
                }
                fill(Color.WHITE);
                paint.setFilterBitmap(true);
                float r = 80 * scale;
                canvas.drawBitmap(icon, null, box(x-r, y-r, 2*r, 2*r), paint);
                return;
            }
            canvas.save();
            canvas.translate(x, y);
            canvas.scale(scale, scale);
            canvas.translate(-(18 + 82 * (34f/3)), -Ui.HERO_CENTER);
            Ui.weatherIcon(this, code, day, state.light, ValueAnimator.areAnimatorsEnabled() ? SystemClock.uptimeMillis() : -1);
            canvas.restore();
        }

        @Override public void drawForecast() {
            int fg = Ui.FG, grey = Ui.GREY;
            Forecast f = forecast;
            String city = state.city.isEmpty() ? "TIEMPO" : state.city;
            text(Ui.fit(this, city, 26, G.DOT_BOLD, 560), 68, 148, 26, G.DOT_BOLD, grey);
            if (f == null) {
                String hint = !state.weatherConfigured ? "Pulsa OK en Tiempo para elegir una ciudad"
                        : state.weatherLoading ? "Cargando previsión…" : "Sin previsión · Pulsa OK en Tiempo para reintentar";
                text(hint, 68, 224, 26, G.SANS, fg);
                forecastIcon(3, true, 1100, 214, 1.35f);
                return;
            }
            if (state.clockStyle == 0) text(state.weather, 64, 253, 112, G.DOT, fg);
            else clocks.draw(canvas, state.weather, state.clockStyle, 68, 253, 78.4f, fg);
            text("Sensación térmica  " + f.feels + "    ·    Lluvia  " + f.rain, 68, 296, 21, G.SANS, grey);
            text("Máxima    " + f.high + "      Mínima    " + f.low, 580, 199, 22, G.SANS, fg);
            text("Amanecer    " + f.sunrise + "      Atardecer    " + f.sunset, 580, 249, 19, G.SANS, grey);
            forecastIcon(state.weatherCode, state.daylight, 1150, 209, 1.42f);
            text("PRÓXIMAS HORAS", 68, 362, 21, G.DOT_BOLD, grey);
            int i = 0;
            for (Forecast.Period h : f.hours) {
                float x = 68 + 207*i++;
                text(h.label, x, 409, 19, G.SANS, grey);
                forecastIcon(h.code, h.daylight, x+30, 456, .43f);
                text(h.high, x+72, 459, 30, G.SANS, fg);
                text(h.rain, x+73, 486, 17, G.SANS, grey);
            }
            text("PRÓXIMOS DÍAS", 68, 556, 21, G.DOT_BOLD, grey);
            i = 0;
            for (Forecast.Period d : f.days) {
                float x = 68 + 248*i++;
                text(d.label, x, 603, 21, G.SANS, fg);
                forecastIcon(d.code, true, x+35, 656, .49f);
                text(d.high, x+83, 653, 26, G.SANS, fg);
                text(d.low, x+147, 653, 22, G.SANS, grey);
                text(d.rain, x+84, 682, 17, G.SANS, grey);
            }
            text("Open-Meteo", 1172, 725, 15, G.SANS, grey);
        }

        @Override protected void onDraw(Canvas c) {
            canvas = c;
            if ((long)getWidth()*Ui.HEIGHT != (long)getHeight()*Ui.WIDTH) c.drawColor(Ui.theme(state.light));
            float s = Math.min(getWidth() / (float) Ui.WIDTH, getHeight() / (float) Ui.HEIGHT);
            c.save();
            c.translate((getWidth() - Ui.WIDTH*s)/2, (getHeight() - Ui.HEIGHT*s)/2);
            c.scale(s, s);
            state.originalIcons = "originales".equals(iconMode);
            updateMotion();
            Ui.draw(this, state);
            if (state.posterLoading || state.iconLoading) animateLoading();
            c.restore();
        }

        @Override public boolean onKeyDown(int code, KeyEvent e) {
            pendingProgramFocus = null;
            if (code == KeyEvent.KEYCODE_INFO && !state.moving) {
                if (e.getRepeatCount() == 0) {
                    cancelConfirm();
                    if (state.forecastPage) onBackPressed();
                    else {
                        state.libraryTab = 2;
                        showPage(2);
                    }
                }
                return true;
            }
            if (state.moving) {
                int step = code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0;
                int to = state.col + step;
                if (step != 0 && to >= 0 && to < state.apps.size()) {
                    Collections.swap(state.apps, state.col, to);
                    Collections.swap(state.labels, state.col, to);
                    state.col = to;
                    invalidate();
                }
                if (step != 0) return true;
                if (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) drop();
            }
            if (code == KeyEvent.KEYCODE_BUTTON_Y) {
                if (e.getRepeatCount() == 0) { drop(); openLibrary(); }
                return true;
            }
            if (code == KeyEvent.KEYCODE_MENU && state.page() == 0) {
                if (e.getRepeatCount() == 0) { drop(); handler.post(MainActivity.this::options); }
                return true;
            }
            if (isConfirm(code)) {
                if (e.getRepeatCount() == 0) {
                    cancelConfirm();
                    okDown = true;
                    if (ValueAnimator.areAnimatorsEnabled() && !state.moving &&
                            ((state.library && state.libraryTab < 0 && !state.catalog.isEmpty())
                            || (state.page() == 0 && state.row == 1 && state.col < state.apps.size())))
                        launchPress.to(1, 125);
                    okDownTime = e.getDownTime();
                    handler.postAtTime(holdConfirm, okDownTime + android.view.ViewConfiguration.getLongPressTimeout());
                } else if (e.isLongPress()) {
                    handler.removeCallbacks(holdConfirm);
                    holdConfirm.run();
                }
                return true;
            }
            int dx = code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0;
            int dy = code == KeyEvent.KEYCODE_DPAD_UP ? -1 : code == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : 0;
            if (dx == 0 && dy == 0) return super.onKeyDown(code, e);
            cancelConfirm();
            Navigation.move(state, dx, dy);
            int destination = state.headerColumn();
            if (dx != 0 && destination >= 0 && destination < 3) {
                if (destination == 0) {
                    state.row = state.col = 0;
                } else state.libraryTab = destination;
                showPage(destination);
            }
            logFocus();
            invalidate();
            return true;
        }

        @Override public boolean onKeyUp(int code, KeyEvent e) {
            if (isConfirm(code)) {
                boolean pressed = okDown && !e.isCanceled() && e.getDownTime() == okDownTime;
                cancelConfirm();
                if (pressed && state.forecastPage) {
                    if (state.libraryTab == 2) {
                        if (!state.weatherConfigured) edit("location", "Ciudad para Open-Meteo (vacía para desactivar)");
                        else if (forecast == null && !state.weatherLoading) {
                            lastWeather = 0;
                            network();
                            invalidate();
                        }
                    } else pressHeader(state.libraryTab);
                } else if (pressed && state.library) {
                    if (state.libraryTab < 0) libraryPress(false);
                    else if (state.libraryTab == 1) {
                        Navigation.move(state, 0, 1);
                        invalidate();
                    } else pressHeader(state.libraryTab);
                } else if (pressed) press();
                return true;
            }
            return super.onKeyUp(code, e);
        }

        private RectF box(float x, float y, float w, float h) {
            box.set(x, y, x + w, y + h);
            return box;
        }

        private void fill(int color) {
            paint.reset();
            paint.setAntiAlias(true);
            paint.setColor(color);
        }

        @Override public void rect(float x, float y, float w, float h, float r, int color) {
            fill(color);
            canvas.drawRoundRect(box(x, y, w, h), r, r, paint);
        }

        @Override public void stroke(float x, float y, float w, float h, float r, int color, float width, boolean dashed) {
            fill(color);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(width);
            if (dashed) paint.setPathEffect(dashes);
            if (!dashed) { canvas.drawRoundRect(box(x, y, w, h), r, r, paint); return; }
            dashedOutline.rewind();
            dashedOutline.addRoundRect(box(x, y, w, h), r, r, Path.Direction.CW);
            canvas.drawPath(dashedOutline, paint);
        }

        @Override public void circle(float cx, float cy, float r, int color) {
            circlePaint.setColor(color);
            canvas.drawCircle(cx, cy, r, circlePaint);
        }

        private Bitmap baseLayer;
        private boolean baseLight;

        @Override public void homeLighting(boolean light) {
            // La luz y la trama son estáticas. Una sola textura opaca sustituye a tres pasadas.
            if (baseLayer == null || baseLight != light) {
                baseLight = light;
                baseLayer = Bitmap.createBitmap(Ui.WIDTH, Ui.HEIGHT, Bitmap.Config.ARGB_8888);
                Canvas bg = new Canvas(baseLayer);
                bg.drawColor(Ui.BG);
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
                p.setShader(ovalLight(light ? 0xBFFFFFFF : 0xFF28282A, 672, 138, 850, 455));
                bg.drawRect(0, 0, Ui.WIDTH, Ui.HEIGHT, p);
                p.setShader(null);
                int rgb = (light ? Ui.DOTS : 0xFF37373B) & 0xFFFFFF;
                int[] levels = light ? new int[]{136,97,41,12} : new int[]{170,133,67,25};
                for (int j = 0; j < levels.length; j++) levels[j] = (levels[j]<<24) | rgb;
                p.setShader(new LinearGradient(0, 0, 0, Ui.HEIGHT, levels,
                        new float[]{0,.27f,.52f,1}, Shader.TileMode.CLAMP));
                for (int y = 16; y < Ui.HEIGHT; y += 34)
                    for (int x = 18; x < Ui.WIDTH; x += 34) bg.drawCircle(x,y,1.6f,p);
                baseLayer.setHasAlpha(false);
            }
            fill(Color.WHITE);
            paint.setFilterBitmap(true);
            canvas.drawBitmap(baseLayer, null, box(0, 0, Ui.WIDTH, Ui.HEIGHT), paint);
        }

        @Override public void homeGrid(float x0, float y0, float step, float r, int color, boolean light) {
            // Ya está en baseLayer.
        }

        private final Bitmap[] washes = new Bitmap[2];
        private final int[] washColors = new int[2];

        @Override public void ambientLights(boolean light, long time, int primary, int secondary) {
            long ms = Math.max(0, time);
            double a = (ms % 55000) * (2 * Math.PI / 55000);
            double b = (ms % 83000) * (2 * Math.PI / 83000);
            wash(0, primary, light ? 20 : 17, 672 + 460 * (float)Math.sin(a),
                    275 + 154 * (float)Math.cos(a), 590, 414);
            wash(1, secondary, light ? 15 : 12, 672 + 490 * (float)Math.cos(b),
                    365 + 182 * (float)Math.sin(b), 495, 390);
            if (time >= 0) scheduleAmbientFrame();
        }

        private void wash(int index, int tint, int alpha, float x, float y, float rx, float ry) {
            int color = (alpha << 24) | (tint & 0xFFFFFF);
            if (washes[index] == null || washColors[index] != color) {
                washColors[index] = color;
                Bitmap bitmap = Bitmap.createBitmap(224, 160, Bitmap.Config.ARGB_8888);
                Paint p = new Paint(Paint.DITHER_FLAG);
                p.setShader(ovalLight(color, 112, 80, 112, 80));
                new Canvas(bitmap).drawRect(0, 0, 224, 160, p);
                washes[index] = bitmap;
            }
            fill(Color.WHITE);
            paint.setFilterBitmap(true);
            canvas.drawBitmap(washes[index], null, box(x-rx, y-ry, 2*rx, 2*ry), paint);
        }

        @Override public void solarHalo(boolean light, float x, float y, int tint, float scroll, float focus) {
            float intensity = ((light ? 85 : 103) + 28 * focus) * Math.max(.45f, 1 - scroll / 360);
            if (state.forecastPage && forecast != null) {
                int code = state.weatherCode;
                if (code >= 51) {
                    boolean snow = (code >= 71 && code <= 77) || code == 85 || code == 86;
                    int period = snow ? 5200 : 2700;
                    float fall = Math.max(0, state.haloTime) % period / (float)period;
                    for (int i = 0; i < 6; i++) {
                        float t = (fall + i * .38197f) % 1;
                        float opacity = (float)Math.sin(t * Math.PI);
                        haloDots(710 + 112*i - 48*t, 80 + 295*t, snow ? 62 : 34, 72,
                                opacity * intensity, snow ? 0x91ADC2 : 0x608DC6);
                    }
                } else if (code <= 2 && state.daylight) {
                    float wave = (float)Math.sin((Math.max(0, state.haloTime)%5200)*Math.PI/2600);
                    haloDots(1150, 209, 285 + 48*wave, 175 + 32*wave, intensity, 0xEE854D);
                } else haloDots(x, y, 390, 150, intensity, 0x8294AE);
            } else haloDots(x, y, 385 - 155 * focus, 188 - 58 * focus, intensity, tint & 0xFFFFFF);
        }

        // Agrupar por opacidad limita las órdenes de dibujo aunque el halo cubra cientos de puntos.
        private final int[] dotCounts = new int[24];
        private final float[][] dotPositions = new float[24][2 * (Ui.WIDTH/34 + 1) * (Ui.HEIGHT/34 + 1)];
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        {
            dotPaint.setStrokeWidth(3.2f);
            dotPaint.setStrokeCap(Paint.Cap.ROUND);
        }

        private void haloDots(float x, float y, float rx, float ry, float intensity, int ink) {
            if (intensity < 1) return;
            Arrays.fill(dotCounts, 0);
            for (float dy = 16; dy < Ui.HEIGHT; dy += 34) {
                float ny = (dy - y) / ry;
                if (Math.abs(ny) >= 1) continue;
                for (float dx = 18; dx < Ui.WIDTH; dx += 34) {
                    float nx = (dx - x) / rx;
                    float falloff = 1 - nx * nx - ny * ny;
                    if (falloff <= 0) continue;
                    float glow = falloff * falloff;
                    int bucket = Math.round(glow * (dotCounts.length - 1));
                    if (bucket == 0) continue;
                    int at = dotCounts[bucket];
                    dotPositions[bucket][at] = dx;
                    dotPositions[bucket][at+1] = dy;
                    dotCounts[bucket] += 2;
                }
            }
            for (int i=1; i<dotCounts.length; i++) {
                if (dotCounts[i] == 0) continue;
                dotPaint.setColor((Math.round(intensity*i/(dotCounts.length-1)) << 24) | ink);
                canvas.drawPoints(dotPositions[i], 0, dotCounts[i], dotPaint);
            }
        }

        private Shader ovalLight(int center, float cx, float cy, float rx, float ry) {
            int rgb = center & 0x00FFFFFF;
            int middle = rgb | ((Color.alpha(center) / 2) << 24);
            RadialGradient wash = new RadialGradient(0, 0, 1, new int[]{center, middle, rgb},
                    new float[]{0, .54f, 1}, Shader.TileMode.CLAMP);
            Matrix shape = new Matrix();
            shape.setScale(rx, ry);
            shape.postTranslate(cx, cy);
            wash.setLocalMatrix(shape);
            return wash;
        }

        private BitmapShader dots;
        private int dotColor;

        private void prepareDots(float x0, float y0, float step, float r, int color) {
            if (dots != null && dotColor == color) return;
            Bitmap tile = Bitmap.createBitmap((int) step, (int) step, Bitmap.Config.ARGB_8888);
            fill(color);
            new Canvas(tile).drawCircle(x0, y0, r, paint);
            dots = new BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
            dotColor = color;
        }

        @Override public void grid(float x0, float y0, float step, float r, int color) {
            prepareDots(x0, y0, step, r, color);
            drawSurface(dots);
        }

        private void drawSurface(Shader shader) {
            fill(0xFFFFFFFF);
            paint.setDither(true);
            paint.setShader(shader);
            canvas.drawRect(0, 0, Ui.WIDTH, Ui.HEIGHT, paint);
        }

        @Override public void line(float x1, float y1, float x2, float y2, int color, float width) {
            fill(color);
            paint.setStrokeWidth(width);
            canvas.drawLine(x1, y1, x2, y2, paint);
        }

        @Override public void text(String s, float x, float y, float size, int font, int color) {
            fill(color);
            paint.setTextSize(size);
            paint.setTypeface(fonts[font]);
            canvas.drawText(s, x, y, paint);
        }

        @Override public float displayWidth(String value, int style, float height) {
            return ClockFaces.width(value, style, height);
        }

        @Override public float styledClock(String time, int style, float left, float baseline, float height, int color) {
            return clocks.draw(canvas, time, style, left, baseline, height, color);
        }

        @Override public float animatedClock(Ui.State s, float left, float baseline, float height, int color) {
            return clocks.drawTime(canvas, s.time, s.previousTime, s.minuteReveal, s.clockStyle,
                    left, baseline, height, color);
        }

        private final Path digitMask = new Path();

        @Override public void clockDigit(String digit, float x, float baseline, float size,
                                         int color, int[] dots, int count) {
            // Doto 900: cada celda mide 0,1 em. Recortar por los huecos conserva el glifo original.
            float step = size / 10f;
            digitMask.rewind();
            for (int n = 0; n < count; n++) {
                float left = x + dots[n] % 5 * step;
                float top = baseline - (7 - dots[n] / 5) * step;
                digitMask.addRect(left, top, left + step, top + step, Path.Direction.CW);
            }
            canvas.save();
            canvas.clipPath(digitMask);
            text(digit, x, baseline, size, G.DOT, color);
            canvas.restore();
        }

        @Override public float measure(String s, float size, int font) {
            paint.setTextSize(size);
            paint.setTypeface(fonts[font]);
            return paint.measureText(s);
        }

        @Override public int posterAccent(Ui.Program item) {
            PosterArt art = images.get(item.pkg + "|" + item.image);
            return art == null ? 0 : art.accent;
        }

        @Override public void posterGlow(Ui.Program item, float x, float y, float opacity) {
            PosterArt art = images.get(item.pkg + "|" + item.image);
            if (art == null) return;
            fill(Color.WHITE);
            paint.setAlpha(Math.round(255 * opacity));
            paint.setFilterBitmap(true);
            canvas.drawBitmap(art.glow, null, box(x - 20, y - 16, Ui.CARD_WIDTH + 40, Ui.CARD_HEIGHT + 40), paint);
        }

        @Override public boolean poster(Ui.Program item, float x, float y, float width, float height) {
            if (item.image.isEmpty()) return false;
            String key = item.pkg + "|" + item.image;
            PosterArt bitmap = images.get(key);
            if (bitmap == null) {
                if (failedPosters.contains(key)) return false;
                if (requested.add(key)) {
                    posters.execute(() -> {
                        Bitmap raw = Suggestions.artwork(MainActivity.this, item);
                        Bitmap poster = raw == null ? null : posterBitmap(raw);
                        PosterArt image = poster == null ? null : new PosterArt(poster, posterTint(poster));
                        handler.post(() -> {
                            if (isDestroyed()) return;
                            if (image == null) failedPosters.add(key);
                            else images.put(key, image);
                            requested.remove(key);
                            invalidate();
                        });
                    });
                }
                return false;
            }
            fill(0xFFFFFFFF);
            paint.setFilterBitmap(true);
            canvas.drawBitmap(bitmap.image, null, box(x, y, width, height), paint);
            return true;
        }

        @Override public boolean posterPending(Ui.Program item) {
            if (item.image == null || item.image.isEmpty()) return false;
            String key = item.pkg + "|" + item.image;
            return images.get(key) == null && !failedPosters.contains(key);
        }

        @Override public void cover(float x, float y, float size) {
            if (cover == null) return;
            fill(0xFFFFFFFF);
            paint.setFilterBitmap(true);
            canvas.drawBitmap(cover, null, box(x, y, size, size), paint);
        }

        @Override public boolean iconPending(String pkg) {
            return pkg.equals(lastIcon) && pending.contains(lastKey);
        }

        @Override public void icon(String pkg, float x, float y, float size, int color) {
            float screen = Math.min(getWidth() / (float) Ui.WIDTH, getHeight() / (float) Ui.HEIGHT);
            if (!"puntos".equals(iconMode)) {
                smooth(pkg, x, y, size, color);
                return;
            }
            // Cada punto ocupa un número entero de píxeles, para que todos salgan iguales.
            int grid = iconGrid(pkg);
            int dots = grid * Math.max(1, Math.round(size * screen / grid));
            lastIcon = pkg;
            lastKey = iconKey(pkg, dots);
            Bitmap b = prepared(pkg, dots);
            if (b == null) { placeholder(pkg,x,y,size,color); return; }
            fill(0xFFFFFFFF);
            paint.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
            // Centrado y sin reescalar: un píxel del dibujo es un píxel de la pantalla.
            float side = b.getWidth() / screen;
            float left = Math.round((x + (size - side) / 2) * screen) / screen;
            float top = Math.round((y + (size - side) / 2) * screen) / screen;
            canvas.drawBitmap(b, null, box(left, top, side, side), paint);
        }

        private final android.util.LruCache<Bitmap,Bitmap> logoCache = new android.util.LruCache<>(12);

        @Override public void sourceLogo(String pkg, float x, float y, float size) {
            Bitmap logo = prepared(pkg, 0);
            if (logo == null) return;
            Bitmap stamp = logoCache.get(logo);
            if (stamp == null) {
                stamp = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
                Canvas target = canvas;
                canvas = new Canvas(stamp);
                canvas.scale(2, 2);
                liso(logo, 8, 8, 32, Color.WHITE, true);
                canvas = target;
                logoCache.put(logo, stamp);
            }
            fill(Color.WHITE);
            paint.setFilterBitmap(true);
            float pad = size / 4;
            canvas.drawBitmap(stamp, null, box(x-pad, y-pad, size+2*pad, size+2*pad), paint);
        }

        @Override public void plainIcon(String pkg, float x, float y, float size, int color) {
            lastIcon = pkg;
            lastKey = iconKey(pkg, 0);
            Bitmap b = prepared(pkg, 0);
            if (b == null) { placeholder(pkg,x,y,size,color); return; }
            liso(b, x, y, size, color);
        }

        /** Figura lisa de un solo color, el estilo por defecto. */
        private void placeholder(String pkg, float x, float y, float size, int color) {
            String title = names.get(pkg);
            if (title == null || title.isEmpty()) return;
            String first = title.substring(0, title.offsetByCodePoints(0, 1));
            text(first, x + (size - measure(first, 36, G.SANS))/2, y + size/2 + 12, 36, G.SANS, color);
        }

        private void smooth(String pkg, float x, float y, float size, int color) {
            boolean original = state.originalIcons;
            int px = original ? -1 : 0;
            lastIcon = pkg;
            lastKey = iconKey(pkg, px);
            Bitmap b = prepared(pkg, px);
            if (b == null) { placeholder(pkg,x,y,size,color); return; }
            if (original) {
                fill(Color.WHITE);
                // El icono real, recortado en círculo.
                paint.setFilterBitmap(true);
                Path mask = new Path();
                mask.addCircle(x + size / 2, y + size / 2, size / 2, Path.Direction.CW);
                canvas.save();
                canvas.clipPath(mask);
                canvas.drawBitmap(b, null, box(x, y, size, size), paint);
                canvas.restore();
                return;
            }
            liso(b, x, y, size, color);
        }

        /** Figura lisa de un solo color, centrada y sin recortar. */
        private void liso(Bitmap b, float x, float y, float size, int color) {
            liso(b, x, y, size, color, false);
        }

        private void liso(Bitmap b, float x, float y, float size, int color, boolean shadow) {
            // Figuras anchas y cuadradas pesan parecido dentro del círculo.
            float side = size * 0.68f;
            float k = (float) Math.min(Math.min(side * 1.2f / b.getWidth(), side / b.getHeight()),
                    Math.sqrt(side * side * 0.72f / (b.getWidth() * b.getHeight())));
            float w = b.getWidth() * k, h = b.getHeight() * k;
            float left = x + (size - w) / 2, top = y + (size - h) / 2;
            fill(0xFFFFFFFF);
            paint.setFilterBitmap(true);
            paint.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
            if (shadow) paint.setShadowLayer(3.5f, 0, 1, 0xEE000000);
            canvas.drawBitmap(b, null, box(left, top, w, h), paint);
            if (shadow) paint.clearShadowLayer();
            paint.setColorFilter(null);
        }

        private String iconKey(String pkg, int px) {
            return px < 0 ? pkg + "|original" : px == 0 ? pkg + "|liso" : pkg + "|puntos|" + px;
        }

        /**
         * El icono listo para dibujar; px mayor que 0 lo pide en matriz de puntos.
         * Devuelve null mientras se prepara en segundo plano.
         */
        private Bitmap prepared(final String pkg, final int px) {
            final String key = iconKey(pkg, px);
            Bitmap b = icons.get(key);
            if (b != null || icons.containsKey(key) || !pending.add(key)) return b;
            final int asked = generation;
            worker.execute(new Runnable() {
                @Override public void run() {
                    Bitmap made = null;
                    try {
                        Mono m = px < 0 ? null : mono(pkg);
                        if (px < 0) made = originalIcon(pkg);
                        else if (m != null && px > 0) made = matrix(m, px, iconGrid(pkg));
                        else if (m != null) {
                            made = bitmap(m);
                            // Al reducirlo en pantalla, los niveles intermedios evitan los dientes de sierra.
                            made.setHasMipMap(true);
                        }
                    } catch (Exception ignored) {}
                    final Bitmap result = made;
                    handler.post(new Runnable() {
                        @Override public void run() {
                            if (asked != generation) return;
                            pending.remove(key);
                            icons.put(key, result);
                            invalidate();
                        }
                    });
                }
            });
            return null;
        }

        private int iconGrid(String pkg) {
            // El nombre y la sonrisa de Prime Video tienen trazos finos.
            return "com.amazon.amazonvideo.livingroom".equals(pkg) ? 44 : ICON_DOTS;
        }

        /** Convierte la silueta en una matriz de puntos. */
        private Bitmap matrix(Mono m, int px, int grid) {
            boolean[] on = m.dots(grid);
            Bitmap out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
            dot.setColor(0xFFFFFFFF);
            float cell = px / (float) grid;
            for (int i = 0; i < on.length; i++)
                if (on[i]) c.drawCircle((i % grid + 0.5f) * cell, (i / grid + 0.5f) * cell, cell * 0.45f, dot);
            return out;
        }
    }
}
