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

        screen = new Screen(this);
        setContentView(screen);
        screen.requestFocus();
    }

    private String pendingProgramFocus;

    private void rememberLaunch(String kind, String key) {
        prefs().edit().putString("launchKind", kind).putString("launchKey", key).apply();
    }

    private void restoreLaunchFocus() {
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
                    openLibrary(false);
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

    private boolean firstResume = true;

    @Override protected void onResume() {
        super.onResume();
        String deviceName = null;
        try {
            deviceName = Settings.Global.getString(getContentResolver(), "device_name");
        } catch (SecurityException ignored) { /* Algunos fabricantes restringen la lectura. */ }
        if (deviceName == null || deviceName.trim().isEmpty()) deviceName = android.os.Build.MODEL;
        state.deviceName = deviceName.trim().toUpperCase(java.util.Locale.ROOT);
        try {
            getContentResolver().registerContentObserver(TvContract.PreviewPrograms.CONTENT_URI, true, programObserver);
            getContentResolver().registerContentObserver(TvContract.WatchNextPrograms.CONTENT_URI, true, programObserver);
        } catch (SecurityException ignored) {}
        loadApps();
        if (firstResume) {
            firstResume = false;
            restoreLaunchFocus();
        }
        loadInputs();
        TvInputManager tim = (TvInputManager) getSystemService(TV_INPUT_SERVICE);
        if (tim != null) tim.registerCallback(inputChanges, handler);
        handler.post(tick);
        logFocus();
        watchMusic();
        IntentFilter filter = new IntentFilter(ConnectivityManager.CONNECTIVITY_ACTION);
        handler.post(accessoryTick);
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(signal, filter, RECEIVER_NOT_EXPORTED);
        else registerReceiver(signal, filter);
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        generation++;
        worker.shutdownNow();
        posters.shutdownNow();
    }

    @Override protected void onPause() {
        super.onPause();
        getContentResolver().unregisterContentObserver(programObserver);
        handler.removeCallbacks(reloadPrograms);
        drop();
        handler.removeCallbacks(tick);
        handler.removeCallbacks(showSkeleton);
        handler.removeCallbacks(loadingFrame);
        animating = false;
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

    private void loadApps() {
        String focused = state.row == 1 && state.col < state.apps.size() ? state.apps.get(state.col) : null;
        String selected = state.index < state.catalog.size() ? state.catalog.get(state.index) : null;
        Set<String> hidden = prefs().getStringSet("hidden", Collections.emptySet());
        names.clear();
        state.catalog.clear();
        state.titles.clear();
        for (String pkg : installed()) {
            if (hidden.contains(pkg)) continue;
            names.put(pkg, label(pkg));
            state.catalog.add(pkg);
        }
        Collections.sort(state.catalog, (a,b) -> names.get(a).compareToIgnoreCase(names.get(b)));
        for (String pkg : state.catalog) state.titles.add(names.get(pkg));
        state.index = state.catalog.contains(selected) ? state.catalog.indexOf(selected)
                : Math.max(0, Math.min(state.index, state.catalog.size() - 1));

        Order saved = Order.load(Order.file(this));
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
        if (state.library && state.catalog.isEmpty() && state.libraryTab < 0) state.libraryTab = 1;
        refreshSuggestions();
    }

    private final ExecutorService posters = Executors.newFixedThreadPool(3);
    private final android.util.LruCache<String,Bitmap> images = new android.util.LruCache<>(32);
    private final Set<String> requested = new HashSet<>();
    private final Set<String> failedPosters = new HashSet<>();
    private int suggestionGeneration;
    private List<Ui.Program> availablePrograms = Collections.emptyList();

    private final Runnable reloadPrograms = this::refreshSuggestions;
    private final android.database.ContentObserver programObserver = new android.database.ContentObserver(handler) {
        @Override public void onChange(boolean selfChange) {
            handler.removeCallbacks(reloadPrograms);
            handler.postDelayed(reloadPrograms, 1000);
        }
    };

    /** Arranca la animación de carga a unos 12 fps, solo mientras hay algo esperando. */
    private void animateLoading() {
        if (animating || !(state.suggestionsSkeleton || state.weatherLoading || state.posterLoading || state.iconLoading)) return;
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
        requested.clear();
        failedPosters.clear();
        boolean enabled = prefs().getBoolean("suggestions", true);
        handler.removeCallbacks(showSkeleton);
        state.suggestionsLoading = enabled;
        state.suggestionsSkeleton = false;
        if (enabled && state.programs.isEmpty() && state.resumed.isEmpty()) handler.postDelayed(showSkeleton, 250);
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
        screen.showPage(false);
        state.row = 1;
        state.col = state.lastApp = position;
        state.moving = true;
        screen.invalidate();
    }

    private void favoriteMenu(String pkg) {
        contextMenu(names.get(pkg), new String[]{"Mover favorito", "Quitar de favoritos"}, i -> {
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
    private Bitmap posterBitmap(Bitmap art, float width, float height) {
        DisplayMetrics m = getResources().getDisplayMetrics();
        float k = Math.min(m.widthPixels / (float) Ui.WIDTH, m.heightPixels / (float) Ui.HEIGHT);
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
        canvas.drawRoundRect(new RectF(0,0,w,h),22*k,22*k,paint);
        return bitmap;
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
                    result = get("https://api.open-meteo.com/v1/forecast?latitude="
                            + Float.parseFloat(at) + "&longitude=" + Float.parseFloat(to)
                            + "&current=temperature_2m,weather_code,is_day").getJSONObject("current");
                } catch (Exception ignored) {}
                final JSONObject w = result;
                final String resolved = name;
                handler.post(new Runnable() {
                    @Override public void run() {
                        if (request != weatherGeneration) return;
                        state.weatherLoading = false;
                        if (w != null && !Double.isNaN(w.optDouble("temperature_2m"))) {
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
        BufferedReader r = new BufferedReader(new InputStreamReader(h.getInputStream(), "UTF-8"));
        StringBuilder body = new StringBuilder();
        for (String line; (line = r.readLine()) != null; ) body.append(line);
        r.close();
        return new JSONObject(body.toString());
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
                if (start(launchIntent(pkg))) rememberLaunch("favorite", pkg);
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
        if (column < 2) return;
        int button = column - 2 + (state.timer == null ? 1 : 0);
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

    private void logFocus() {
        android.util.Log.i("NothingTV", state.library ? "library " + state.index
                : "home " + state.row + " " + state.col);
    }

    private void openLibrary(boolean fromTab) {
        screen.showPage(true);
        state.libraryTab = fromTab || state.catalog.isEmpty() ? 1 : -1;
        logFocus();
        screen.invalidate();
    }

    private static final String[] BACKGROUNDS = {
            "Neutro", "Matriz animada", "Halo flotante", "Halo al navegar", "Pulso del clima"
    };
    private static final List<String> BACKGROUND_KEYS = Arrays.asList(
            "neutral", "matrix", "floating", "focus", "weather");
    private AlertDialog optionsDialog;

    private int backgroundStyle() {
        return Math.max(0, BACKGROUND_KEYS.indexOf(prefs().getString("backgroundStyle", "neutral")));
    }

    private void chooseBackground() {
        if (optionsDialog != null) optionsDialog.dismiss();
        contextMenu("Fondo", BACKGROUNDS, choice -> {
            prefs().edit().putString("backgroundStyle", BACKGROUND_KEYS.get(choice)).apply();
            screen.invalidate();
        }, backgroundStyle());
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
        optionRow(look, "Fondo", "Estilo del fondo de Inicio", BACKGROUNDS[backgroundStyle()], this::chooseBackground);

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
                        progress.dismiss();
                        new AlertDialog.Builder(this, dialogTheme()).setTitle("NothingTV está actualizado")
                                .setMessage("Versión instalada: " + installed + "\nÚltima versión: " + tag)
                                .setPositiveButton("Aceptar", null).show();
                    });
                    return;
                }
                String finalAssetUrl = assetUrl;
                handler.post(() -> {
                    progress.dismiss();
                    new AlertDialog.Builder(this, dialogTheme()).setTitle("Actualización disponible")
                            .setMessage("NothingTV " + tag + " está disponible.\n\nLa instalación conservará tus ajustes.")
                            .setNegativeButton("Ahora no", null)
                            .setPositiveButton("Descargar e instalar", (d, which) -> downloadUpdate(finalAssetUrl, tag))
                            .show();
                });
            } catch (Exception error) {
                handler.post(() -> {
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
        TextView arrow = new TextView(this);
        arrow.setText("›");
        arrow.setTextSize(23);
        arrow.setTextColor(state.light ? 0xFF77777B : 0xFF99999D);
        arrow.setPadding(10*dp, 0, 0, 0);
        row.addView(arrow, new LinearLayout.LayoutParams(-2, -2));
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
            if (start(launchIntent(pkg))) rememberLaunch("app", pkg);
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
        else if (state.library) {
            screen.showPage(false);
            if (state.row == 0 && state.col == 1) state.col = 0;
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
        return drawnIcon(BitmapFactory.decodeFile(file.getPath()));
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
        private boolean okDown;
        private long okDownTime;
        private final Runnable holdConfirm = () -> {
            if (!okDown || !hasWindowFocus() || state.moving) return;
            if (state.library && state.libraryTab < 0 && !state.catalog.isEmpty()) {
                okDown = false;
                libraryPress(true);
            } else if (!state.library && state.row == 1 && state.col < state.apps.size()) {
                okDown = false;
                favoriteMenu(state.apps.get(state.col));
            } else if (!state.library && Ui.State.mediaRow(state.row) && state.col < state.media(state.row).size()) {
                okDown = false;
                programMenu(state.media(state.row).get(state.col));
            } else if (!state.library && state.row == 2 && state.col < inputIds.size()) {
                okDown = false;
                int input = state.col;
                contextMenu(state.inputs.get(input), new String[]{"Cambiar nombre"}, i -> {
                    if (input < inputIds.size()) renameInput(input);
                });
            }
        };

        private void cancelConfirm() {
            okDown = false;
            handler.removeCallbacks(holdConfirm);
        }

        @Override public void onWindowFocusChanged(boolean focused) {
            super.onWindowFocusChanged(focused);
            if (!focused) cancelConfirm();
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
        private final Motion weather = new Motion(1), player = new Motion(1), homeScroll = new Motion(0);
        private int lastFocus = Integer.MIN_VALUE, lastCatalogPage, lastCardsPage, lastWeather;
        private boolean hadCards, hadTrack;
        private final Motion backdrop = new Motion(1), favoriteColor = new Motion(1);
        private String tintedFavorite;
        private final Motion haloX = new Motion(128), haloStrength = new Motion(0);
        private boolean hadFocusHalo;
        private final Paint backdropPaint = new Paint(Paint.DITHER_FLAG);
        private Bitmap backdropPoster;
        private Shader previousBackdrop, currentBackdrop;
        private float backdropTop;

        @Override public void ambientBackdrop(float cardTop) {
            Bitmap poster = null;
            if (Ui.State.mediaRow(state.row) && state.col >= 0 && state.col < state.media(state.row).size()) {
                Ui.Program item = state.media(state.row).get(state.col);
                if (!item.image.isEmpty()) poster = images.get(item.pkg + "|" + item.image);
            }
            if (poster != backdropPoster || cardTop != backdropTop) {
                if (backdrop.value >= .5f) previousBackdrop = currentBackdrop;
                backdropPoster = poster;
                backdropTop = cardTop;
                currentBackdrop = poster == null ? null : backdropShader(poster, cardTop);
                if (ValueAnimator.areAnimatorsEnabled()) backdrop.reveal(330);
                else backdrop.snap(1);
            }
            if (backdrop.value == 1) previousBackdrop = null;
            int opacity = state.light ? 72 : 30;
            drawBackdrop(previousBackdrop, opacity * (1 - backdrop.value));
            drawBackdrop(currentBackdrop, opacity * backdrop.value);
        }

        private Shader backdropShader(Bitmap poster, float top) {
            float[] hsv = new float[3];
            double hueX = 0, hueY = 0, weightSum = 0;
            // Solo la parte superior de la portada aporta color: abajo está el sombreado del título.
            for (int row = 1; row <= 4; row++) {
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
            int tint = Color.HSVToColor(new float[] {hue, saturation, .80f});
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
                animator.setInterpolator(new android.view.animation.PathInterpolator(.23f, 1, .32f, 1));
                animator.addUpdateListener(a -> {
                    value = (Float) a.getAnimatedValue();
                    postInvalidateOnAnimation();
                });
                animator.start();
            }

            void reveal(long duration) {
                snap(0);
                to(1, duration);
            }
        }

        void showPage(boolean library) {
            if (state.library == library) return;
            state.library = library;
            if (library) {
                backdrop.snap(1);
                backdropPoster = null;
                previousBackdrop = currentBackdrop = null;
                backdropPaint.setShader(null);
            }
            state.pageDirection = library ? 1 : -1;
            tab.to(library ? 1 : 0, 240);
            page.reveal(240);
            invalidate();
        }

        private void updateMotion() {
            int header = state.library ? state.libraryTab : state.row == 0 ? state.col : -1;
            boolean tabSelected = header == 0 || header == 1;
            int selection = state.library ? 10000 + (header < 0 ? state.index : 1000 + header)
                    : 100 * state.row + state.col;
            int catalogPage = state.index / Navigation.PAGE;
            int cardsPage = state.mediaIndex(state.row) / 5;
            boolean hasCards = !state.programs.isEmpty() || !state.resumed.isEmpty();
            int weatherMode = !state.weather.isEmpty() ? 2 : state.weatherConfigured || state.weatherLoading ? 1 : 0;
            boolean hasTrack = state.track != null;
            boolean first = lastFocus == Integer.MIN_VALUE;
            float scrollTarget = Ui.homeScrollTarget(state);
            if (first || state.library || !ValueAnimator.areAnimatorsEnabled()) homeScroll.snap(scrollTarget);
            else homeScroll.to(scrollTarget, 260);
            state.homeOffset = homeScroll.value;

            String favorite = !state.library && state.row == 1 && state.col < state.apps.size()
                    ? state.apps.get(state.col) : null;
            if (!Objects.equals(tintedFavorite, favorite)) {
                state.previousFavorite = tintedFavorite;
                tintedFavorite = favorite;
                if (first || state.library || !ValueAnimator.areAnimatorsEnabled()) favoriteColor.snap(1);
                else favoriteColor.reveal(165);
            }
            boolean focusHalo = state.background == Ui.State.FOCUS_HALO && favorite != null;
            if (focusHalo && (selection != lastFocus || !hadFocusHalo)) {
                float center = 128 + state.col * 136f;
                if (!ValueAnimator.areAnimatorsEnabled()) {
                    haloX.snap(center);
                    haloStrength.snap(.35f);
                } else {
                    if (hadFocusHalo) haloX.to(center, 340);
                    else haloX.snap(center);
                    haloStrength.snap(1);
                    haloStrength.to(0, 2600);
                }
            } else if (!focusHalo && hadFocusHalo) {
                haloStrength.snap(0);
            }
            hadFocusHalo = focusHalo;
            state.haloX = haloX.value;
            state.haloStrength = haloStrength.value;
            state.favoriteTint = favoriteColor.value;
            if (state.favoriteTint == 1) state.previousFavorite = null;

            if (first || !ValueAnimator.areAnimatorsEnabled()) {
                tab.snap(state.library ? 1 : 0);
                tabFocus.snap(tabSelected ? 1 : 0);
                page.snap(1);
                focus.snap(1);
                catalog.snap(1);
                cards.snap(1);
                weather.snap(1);
                player.snap(1);
                if (first && ValueAnimator.areAnimatorsEnabled()) page.reveal(240);
            } else {
                tabFocus.to(tabSelected ? 1 : 0, 120);
                if (selection != lastFocus) focus.reveal(120);
                if (catalogPage != lastCatalogPage && state.library) {
                    state.libraryDirection = Integer.compare(catalogPage, lastCatalogPage);
                    catalog.reveal(180);
                }
                if (hasCards && (!hadCards || cardsPage != lastCardsPage) && !state.library) {
                    state.cardsDirection = hadCards ? Integer.compare(cardsPage, lastCardsPage) : 0;
                    cards.reveal(200);
                }
                if (weatherMode != lastWeather && !state.library) weather.reveal(200);
                if (hasTrack && !hadTrack && !state.library) player.reveal(200);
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
            state.libraryReveal = catalog.value;
            state.cardsReveal = cards.value;
            state.weatherReveal = weather.value;
            state.playerReveal = player.value;
        }

        @Override protected void onDetachedFromWindow() {
            tab.snap(state.library ? 1 : 0);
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

        @Override protected void onDraw(Canvas c) {
            canvas = c;
            c.drawColor(Ui.theme(state.light));
            float s = Math.min(getWidth() / (float) Ui.WIDTH, getHeight() / (float) Ui.HEIGHT);
            c.save();
            c.translate((getWidth() - Ui.WIDTH*s)/2, (getHeight() - Ui.HEIGHT*s)/2);
            c.scale(s, s);
            iconMode = prefs().getString("icons", "lisos");
            state.originalIcons = "originales".equals(iconMode);
            state.background = backgroundStyle();
            updateMotion();
            Ui.draw(this, state);
            if (state.posterLoading || state.iconLoading) animateLoading();
            c.restore();
        }

        @Override public boolean onKeyDown(int code, KeyEvent e) {
            pendingProgramFocus = null;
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
            int row = state.row, col = state.col;
            if (code == KeyEvent.KEYCODE_BUTTON_Y) {
                if (e.getRepeatCount() == 0) { drop(); openLibrary(false); }
                return true;
            }
            if (code == KeyEvent.KEYCODE_MENU && !state.library) {
                if (e.getRepeatCount() == 0) { drop(); handler.post(MainActivity.this::options); }
                return true;
            }
            if (isConfirm(code)) {
                if (e.getRepeatCount() == 0) {
                    cancelConfirm();
                    okDown = true;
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
            if (dx != 0 && state.library && state.libraryTab == 0) {
                showPage(false);
                state.row = 0;
                state.col = 0;
            } else if (dx != 0 && !state.library && state.row == 0 && state.col == 1) {
                openLibrary(true);
                return true;
            }
            logFocus();
            invalidate();
            return true;
        }

        @Override public boolean onKeyUp(int code, KeyEvent e) {
            if (isConfirm(code)) {
                boolean pressed = okDown && !e.isCanceled() && e.getDownTime() == okDownTime;
                cancelConfirm();
                if (pressed && state.library) {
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
            if (dashed) paint.setPathEffect(new DashPathEffect(new float[] {5, 4}, 0));
            if (!dashed) { canvas.drawRoundRect(box(x, y, w, h), r, r, paint); return; }
            Path p = new Path();
            p.addRoundRect(box(x, y, w, h), r, r, Path.Direction.CW);
            canvas.drawPath(p, paint);
        }

        @Override public void circle(float cx, float cy, float r, int color) {
            fill(color);
            canvas.drawCircle(cx, cy, r, paint);
        }

        private Shader lightWash, darkWash;

        @Override public void homeLighting(boolean light) {
            if (lightWash == null) {
                lightWash = ovalLight(0xBFFFFFFF, 672, 138, 850, 455);
                darkWash = ovalLight(0xFF28282A, 672, 138, 850, 455);
            }
            drawSurface(light ? lightWash : darkWash);
        }

        @Override public void matrixPulse(boolean light) {
            boolean moving = hasWindowFocus() && ValueAnimator.areAnimatorsEnabled();
            double phase = moving ? (SystemClock.uptimeMillis() % 16000) * (2 * Math.PI / 16000) : 0;
            float peak = 666 + 484 * (float) Math.sin(phase);
            int neutral = light ? 0x00343438 : 0x00C3C3CA;
            fill(Color.WHITE);
            for (int col = 0; col < 39; col++) {
                float x = 18 + col * 34;
                float distance = Math.abs(x - peak);
                if (distance > 285) continue;
                float strength = 1 - distance / 285;
                float ridge = 202 + 82 * (float) Math.sin(x / 190 + phase);
                for (int row = 2; row <= 13; row++) {
                    float y = 16 + row * 34;
                    float falloff = Math.max(0, 1 - Math.abs(y - ridge) / 160);
                    float glow = strength * strength * falloff * falloff;
                    if (glow < .025f) continue;
                    boolean crest = Math.abs(y - ridge) < 17 && distance < 92;
                    int alpha = Math.round(glow * (crest ? 130 : light ? 108 : 132));
                    paint.setColor((alpha << 24) | (crest ? 0x00F33732 : neutral));
                    canvas.drawCircle(x, y, 1.6f + glow * 2.45f, paint);
                }
            }
            if (moving) postInvalidateDelayed(80);
        }

        @Override public void matrixHalo(int style, boolean light, float focusX, float focusY,
                                         float strength, int weatherTint, float scroll) {
            boolean moving = hasWindowFocus() && ValueAnimator.areAnimatorsEnabled();
            float x, y, rx, ry, intensity;
            int ink = light ? 0x404044 : 0xC4C4CA;
            boolean loops = style != Ui.State.FOCUS_HALO;
            if (style == Ui.State.FLOATING) {
                double phase = moving ? (SystemClock.uptimeMillis() % 25000) * (2 * Math.PI / 25000) : 0;
                x = 672 + 355 * (float) Math.sin(phase);
                y = 187 + 35 * (float) Math.cos(phase);
                rx = 298;
                ry = 146;
                intensity = light ? 58 : 66;
            } else if (style == Ui.State.FOCUS_HALO) {
                x = focusX;
                y = focusY;
                rx = 208;
                ry = 107;
                intensity = strength * (light ? 61 : 73);
            } else {
                double phase = moving ? (SystemClock.uptimeMillis() % 7000) * (2 * Math.PI / 7000) : 0;
                float breath = .5f + .5f * (float) Math.cos(phase);
                x = 955;
                y = 214;
                rx = 139 + 51 * breath;
                ry = 92 + 35 * breath;
                intensity = (light ? 61 : 79) * (.55f + .45f * breath);
                ink = weatherTint & 0xFFFFFF;
            }
            if (loops) intensity *= Math.max(0, 1 - scroll / 170);
            if (intensity < 1) return;
            fill(Color.WHITE);
            for (float dy = 16; dy <= 443; dy += 34) {
                float ny = (dy - y) / ry;
                if (Math.abs(ny) >= 1) continue;
                for (float dx = 18; dx < Ui.WIDTH; dx += 34) {
                    float nx = (dx - x) / rx;
                    float falloff = 1 - nx * nx - ny * ny;
                    if (falloff <= 0) continue;
                    float glow = falloff * falloff;
                    paint.setColor((Math.round(intensity * glow) << 24) | ink);
                    canvas.drawCircle(dx, dy, 1.6f + .85f * glow, paint);
                }
            }
            if (moving && loops) postInvalidateDelayed(80);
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
        private Shader fadedDots;
        private int dotColor;

        private void prepareDots(float x0, float y0, float step, float r, int color) {
            if (dots != null && dotColor == color) return;
            Bitmap tile = Bitmap.createBitmap((int) step, (int) step, Bitmap.Config.ARGB_8888);
            fill(color);
            new Canvas(tile).drawCircle(x0, y0, r, paint);
            dots = new BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
            fadedDots = null;
            dotColor = color;
        }

        @Override public void grid(float x0, float y0, float step, float r, int color) {
            prepareDots(x0, y0, step, r, color);
            drawSurface(dots);
        }

        @Override public void homeGrid(float x0, float y0, float step, float r, int color, boolean light) {
            prepareDots(x0, y0, step, r, light ? color : 0xFF37373B);
            if (fadedDots == null) {
                int[] opacity = light ? new int[]{0x88000000, 0x61000000, 0x29000000, 0x0C000000}
                        : new int[]{0xAA000000, 0x85000000, 0x43000000, 0x19000000};
                Shader mask = new LinearGradient(0, 0, 0, Ui.HEIGHT, opacity,
                        new float[]{0, .27f, .52f, 1}, Shader.TileMode.CLAMP);
                fadedDots = new ComposeShader(dots, mask, PorterDuff.Mode.DST_IN);
            }
            drawSurface(fadedDots);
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

        @Override public float measure(String s, float size, int font) {
            paint.setTextSize(size);
            paint.setTypeface(fonts[font]);
            return paint.measureText(s);
        }

        @Override public boolean poster(Ui.Program item, float x, float y, float width, float height) {
            return poster(item, x, y, width, height, true);
        }

        @Override public boolean poster(Ui.Program item, float x, float y, float width, float height, boolean selected) {
            if (item.image.isEmpty()) return false;
            String key = item.pkg + "|" + item.image;
            Bitmap bitmap = images.get(key);
            if (bitmap == null) {
                if (failedPosters.contains(key)) return false;
                if (requested.add(key)) {
                    int version = suggestionGeneration;
                    posters.execute(() -> {
                        Bitmap raw = Suggestions.artwork(MainActivity.this, item);
                        Bitmap image = raw == null ? null : posterBitmap(raw, width, height);
                        handler.post(() -> {
                            if (version != suggestionGeneration) return;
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
            if (!selected) {
                ColorMatrix matrix = new ColorMatrix();
                matrix.setSaturation(0.18f);
                paint.setColorFilter(new ColorMatrixColorFilter(matrix));
            }
            canvas.drawBitmap(bitmap, null, box(x, y, width, height), paint);
            paint.setColorFilter(null);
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
            // Figuras anchas y cuadradas pesan parecido dentro del círculo.
            float side = size * 0.68f;
            float k = (float) Math.min(Math.min(side * 1.2f / b.getWidth(), side / b.getHeight()),
                    Math.sqrt(side * side * 0.72f / (b.getWidth() * b.getHeight())));
            float w = b.getWidth() * k, h = b.getHeight() * k;
            float left = x + (size - w) / 2, top = y + (size - h) / 2;
            fill(0xFFFFFFFF);
            paint.setFilterBitmap(true);
            paint.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
            canvas.drawBitmap(b, null, box(left, top, w, h), paint);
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
