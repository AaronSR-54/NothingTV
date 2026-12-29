package com.aaronsr.nothingtv;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/** Todo el diseño, sobre un lienzo de 1344x756. Aquí se cambia la apariencia. */
public final class Ui {
    public static final int WIDTH = 1344, HEIGHT = 756, MAX_APPS = 8;
    // Colores del tema activo; theme() los cambia.
    static int BG, CARD, FOCUS, FG, GREY, DIM, DOTS, ART;

    /** Aplica el tema claro u oscuro y devuelve el color de fondo. */
    public static int theme(boolean light) {
        BG = light ? 0xFFF1F1EE : 0xFF0B0B0C;
        CARD = light ? 0xFFFFFFFF : 0xFF1A1A1C;
        FOCUS = light ? 0xFFFFFFFF : 0xFF2C2C30;
        FG = light ? 0xFF141416 : 0xFFF4F4F4;
        GREY = light ? 0xFF66666B : 0xFF9A9A9E;
        DIM = light ? 0xFFC9C9C6 : 0xFF3A3A3E;
        DOTS = light ? 0xFFD3D3CF : 0xFF222225;
        ART = light ? 0xFF8E8E92 : 0xFF6A6A70;
        return BG;
    }

    public static final class Program {
        public String pkg, app, title, detail, link, image;
        public float progress;
        public long remainingMillis;
        public boolean resume;
    }

    /** Datos que cambian. */
    public static final class State {
        public List<Program> programs = new ArrayList<>();
        public List<Program> resumed = new ArrayList<>();
        public int programIndex, resumeIndex;
        static final int FOR_YOU = 4, CONTINUE = 5;

        static boolean mediaRow(int row) { return row == FOR_YOU || row == CONTINUE; }
        List<Program> media(int row) { return row == CONTINUE ? resumed : programs; }
        int mediaIndex(int row) { return row == CONTINUE ? resumeIndex : programIndex; }
        void setMediaIndex(int row, int index) {
            if (row == CONTINUE) resumeIndex = index;
            else programIndex = index;
        }

        boolean twoMediaRows() { return !resumed.isEmpty() && !programs.isEmpty(); }
        public String time = "8:45", ampm = "PM", date = "JUEVES 17 DE DICIEMBRE", weather = "", city = "",
                network = "Sin red";
        public List<String> apps = new ArrayList<String>(), labels = new ArrayList<String>();
        /** fila 0: botones de arriba; 1: favoritos y añadir; 2: entradas HDMI; 3: reproductor. */
        public int row = 1, col = 0, lastApp, index;
        public boolean library, daylight;
        /** -1 enfoca la cuadrícula; los demás valores indican la columna del encabezado. */
        public int libraryTab = -1;
        public float tabPosition = Float.NaN, tabFocus = Float.NaN;
        public float pageReveal = 1, pageDirection, libraryReveal = 1, libraryDirection;
        public float cardsReveal = 1, cardsDirection, weatherReveal = 1, playerReveal = 1;
        public float focusReveal = 1, homeOffset, launchPress;
        final Solar solar = new Solar();
        public boolean dynamicBackground;
        public float haloX, haloY, haloStrength;
        long haloTime = -1;
        public String previousFavorite;
        public float favoriteTint = 1;
        public long ambientMs = -1;
        String previousTime;
        final int[][] minuteDots = new int[10][];
        public float minuteReveal = 1;
        public int clockStyle;
        public int weatherCode;
        boolean forecastPage;
        int page() { return forecastPage ? 2 : library ? 1 : 0; }
        int headerColumn() { return page() != 0 ? libraryTab : row == 0 ? col : -1; }
        public List<String> catalog = new ArrayList<>(), titles = new ArrayList<>();
        /** "Auto", "Claro" u "Oscuro". */
        public String themeMode = "Auto";
        /** Texto del botón de apagado; null si el TV no lo permite. */
        public String timer;
        /** Sesión multimedia; track es null si no hay nada. */
        public String track, artist = "", source = "";
        public float progress = -1;
        public int controls = 7;
        public static final int STOP_CONTROL = 8;

        public int action(int column) {
            for (int bit = 1; bit <= STOP_CONTROL; bit <<= 1)
                if ((controls & bit) != 0 && column-- == 0) return bit;
            return 0;
        }
        public boolean playing, mediaAccess = true;
        /** Se está cambiando de sitio la app enfocada. */
        public boolean moving;
        /** Nombres de las entradas del TV; vacía en un Chromecast u otra caja. */
        public List<String> inputs = new ArrayList<String>();
        /** Nombre que le puso el usuario a cada entrada, en el mismo orden; "" si no tiene. */
        public List<String> inputNames = new ArrayList<String>();
        public boolean light, originalIcons;
        /** Se están leyendo recomendaciones; reserva la fila aunque el skeleton aún no se vea. */
        public boolean suggestionsLoading;
        /** Ya pasó la espera mínima: dibuja el skeleton animado. */
        public boolean suggestionsSkeleton;
        /** Se está consultando el clima; anima la matriz decorativa. */
        public boolean weatherLoading, weatherConfigured;
        /** Algún póster visible se está descargando. */
        public boolean posterLoading;
        /** Algún icono visible se está preparando. */
        public boolean iconLoading;
        /** Momento de la animación en milisegundos. */
        public long anim;
        /** Barras de señal Wi-Fi (1 a 4); 0 si no hay Wi-Fi. */
        public List<Accessory> accessories = new ArrayList<>();
    }

    public static int columns(State s, int row) {
        return State.mediaRow(row) ? s.media(row).size() : row == 0 ? (s.timer == null ? 6 : 7) : row == 1 ? s.apps.size() + 1 : row == 2 ? s.inputs.size() : s.track == null ? 0 : Integer.bitCount(s.controls);
    }

    /** Posición solar aproximada para la iluminación. Se actualiza una vez por minuto. */
    static final class Solar {
        float x, y;
        int tint, secondary;

        void update(Calendar now, double latitude, double longitude) {
            double minutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
            double elevation, hour;
            if (Math.abs(latitude) <= 90 && Math.abs(longitude) <= 180) {
                double utc = minutes - (now.get(Calendar.ZONE_OFFSET) + now.get(Calendar.DST_OFFSET)) / 60000d;
                double year = 2 * Math.PI * (now.get(Calendar.DAY_OF_YEAR) - 1 + (utc - 720) / 1440)
                        / now.getActualMaximum(Calendar.DAY_OF_YEAR);
                double correction = 229.18 * (.000075 + .001868*Math.cos(year) - .032077*Math.sin(year)
                        - .014615*Math.cos(2*year) - .040849*Math.sin(2*year));
                double decl = .006918 - .399912*Math.cos(year) + .070257*Math.sin(year)
                        - .006758*Math.cos(2*year) + .000907*Math.sin(2*year)
                        - .002697*Math.cos(3*year) + .00148*Math.sin(3*year);
                hour = (utc + longitude * 4 + correction - 720) * Math.PI / 720;
                double lat = Math.toRadians(latitude);
                elevation = Math.toDegrees(Math.asin(Math.sin(lat)*Math.sin(decl)
                        + Math.cos(lat)*Math.cos(decl)*Math.cos(hour)));
            } else {
                hour = (minutes - 780) * Math.PI / 720;
                elevation = 45 * Math.cos(hour);
            }
            float side = (float)Math.sin(hour);
            x = 672 + 355 * side;
            y = 235 - 108 * smooth(-6, 48, elevation);
            int warm = blend(0xFFFFB477, 0xFFF36849, (side + 1) / 2);
            int night = blend(0xFF666982, 0xFF678AD0, smooth(-40, -10, elevation));
            float dawn = smooth(-10, 0, elevation), day = smooth(1, 26, elevation);
            tint = blend(blend(night, warm, dawn), 0xFF99B5BF, day);
            int horizon = blend(0xFFE89FAF, 0xFFFFB15A, (side + 1) / 2);
            secondary = blend(blend(0xFF9785BE, horizon, dawn), 0xFFFFE2BC, day);
        }

        private static float smooth(double start, double end, double value) {
            float t = (float)Math.max(0, Math.min(1, (value - start) / (end - start)));
            return t*t*(3-2*t);
        }
    }

    public static void draw(G g, State s) {
        theme(s.light);
        s.posterLoading = false;
        s.iconLoading = false;
        g.homeLighting(s.light);
        if (s.page() == 0 && !s.dynamicBackground) g.ambientBackdrop(suggestionTop(s, s.row) - homeScrollTarget(s));
        g.homeGrid(18, 16, 34, 1.6f, DOTS, s.light);
        if (s.dynamicBackground) {
            // Solo la matriz responde al foco. La luz ambiental tiene su propio recorrido.
            g.ambientLights(s.light, s.haloTime, s.solar.tint, s.solar.secondary);
            float x = s.solar.x, y = s.solar.y;
            if (s.haloTime >= 0) {
                double phase = (s.haloTime % 44000) * (2 * Math.PI / 44000);
                x = WIDTH / 2f + .18f * (x - WIDTH / 2f) + 455 * (float)Math.sin(phase);
                y = 236 + .55f * (y - 180) + 99 * (float)Math.sin(2 * phase + .6);
            }
            float f = s.haloStrength;
            g.solarHalo(s.light, x + (s.haloX - x) * f, y + (s.haloY - y) * f,
                    s.solar.tint, s.page() != 0 ? 0 : s.homeOffset, f);
        }
        float libraryAmount = Float.isNaN(s.tabPosition) ? (s.library ? 1 : 0) : 1 - Math.abs(1 - s.tabPosition);
        if (libraryAmount > 0) {
            g.rect(0, 0, WIDTH, HEIGHT, 0, (Math.round(42 * libraryAmount) << 24) | (BG & 0xFFFFFF));
        }
        header(g, s);
        g.beginMotion(0, 84, WIDTH, HEIGHT, 42 * s.pageDirection * (1 - s.pageReveal),
                0, .15f + .85f * s.pageReveal);
        if (s.forecastPage) {
            g.drawForecast();
        } else if (s.library) {
            g.beginMotion(0, 84, WIDTH, HEIGHT, 18 * s.libraryDirection * (1 - s.libraryReveal),
                    0, .55f + .45f * s.libraryReveal);
            if (g.beginRows()) {
                library(g, s);
                g.endRows();
            }
            g.endMotion();
        } else {
            g.beginHomeViewport(s.homeOffset);
            g.beginMotion(800, 88, WIDTH, 350, 0, 8 * (1 - s.weatherReveal), s.weatherReveal);
            if (!s.weather.isEmpty()) weather(g, s);
            else if (!s.weatherConfigured && !s.weatherLoading) weatherSetup(g, s);
            else decorativeMatrix(g, s);
            g.endMotion();
            clock(g, s);
            if (s.track != null) {
                g.beginMotion(60, 110, 798, 365, 0, 10 * (1 - s.playerReveal), s.playerReveal);
                player(g, s);
                g.endMotion();
            }
            if (g.beginRows()) {
                apps(g, s);
                suggestions(g, s, State.CONTINUE);
                suggestions(g, s, State.FOR_YOU);
                inputs(g, s);
                g.endRows();
            }
            g.endHomeViewport();
        }
        g.endMotion();
    }

    private static void header(G g, State s) {

        // Botones, de derecha a izquierda: ajustes, opciones, tema y apagado (si el TV lo permite).
        int first = s.timer == null ? 1 : 0;
        int column = s.headerColumn();
        int focused = column >= 3 ? column - 3 + first : -1;
        float x = WIDTH - 102;
        symbol(g, x + 17, 4, focused == 3);
        x = pill(g, "Opciones", x - 10, focused == 2);
        x -= 44;
        int selected = "Claro".equals(s.themeMode) ? 2 : "Oscuro".equals(s.themeMode) ? 3 : 1;
        symbol(g, x + 17, selected, focused == 1);
        if (s.timer != null) x = pill(g, s.timer, x - 10, focused == 0);
        String status = fit(g, s.network, 16, G.SANS, 172);
        float right = x - 22 - g.measure(status, 16, G.SANS);
        g.text(status, right, 69, 16, G.SANS, GREY);
        right -= 16;
        int count = s.accessories.size();
        if (count > 3) {
            String more = "+" + (count - 3);
            right -= g.measure(more, 14, G.SANS);
            g.text(more, right, 68, 14, G.SANS, GREY);
            right -= 8;
        }
        for (int i = Math.min(3, count) - 1; i >= 0; i--) {
            Accessory item = s.accessories.get(i);
            String level = item.level();
            right -= g.measure(level, 15, G.SANS);
            g.text(level, right, 69, 15, G.SANS, GREY);
            right -= 16;
            String[] dots = ACCESSORY_ICONS[item.kind];
            for (int r = 0; r < dots.length; r++)
                for (int c = 0; c < dots[r].length(); c++)
                    if (dots[r].charAt(c) == '#') g.circle(right+(c-4)*2.4f,63+(r-4)*2.4f,1.04f,FG);
            right -= 24;
        }
        tabs(g, s);
    }

    private static void tabs(G g, State s) {
        float x = 68, y = 44, height = 38;
        int fontSize = 17;
        String home = "Inicio";
        String apps = "Aplicaciones";
        float width = Math.max(g.measure(home, fontSize, G.SANS), g.measure(apps, fontSize, G.SANS)) + 32;
        float position = Float.isNaN(s.tabPosition) ? s.page() : s.tabPosition;
        int column = s.headerColumn();
        boolean focused = column >= 0 && column < 3;
        int track = blend(BG, CARD, .7f);
        float emphasis = Float.isNaN(s.tabFocus) ? (focused ? 1 : 0) : s.tabFocus;
        int indicator = blend(track, FG, .15f + .85f * emphasis);
        int activeInk = blend(FG, BG, emphasis);
        g.rect(x, y, width * 3, height, 19, track);
        g.rect(x + width * position + 3, 47, width - 6, 32, 16, indicator);
        tab(g, home, x, width, fontSize, position < .5f ? activeInk : GREY);
        tab(g, apps, x + width, width, fontSize, position >= .5f && position < 1.5f ? activeInk : GREY);
        tab(g, "Tiempo", x + width * 2, width, fontSize, position >= 1.5f ? activeInk : GREY);
    }

    private static void tab(G g, String title, float x, float width, int fontSize, int ink) {
        g.text(title, x + (width - g.measure(title, fontSize, G.SANS)) / 2, 69, fontSize, G.SANS, ink);
    }

    public static final class Accessory {
        public final String name;
        final int kind, percent;
        public Accessory(String name, int kind, int percent) {
            this.name = name;
            this.kind = kind;
            this.percent = percent;
        }
        public String level() { return percent >= 0 && percent <= 100 ? percent + "%" : ""; }
    }

    // Bluetooth, auriculares y mando de juegos.
    private static final String[][] ACCESSORY_ICONS = {
        {"....#....","....##...","..#.#.#..","...###...","....#....","...###...","..#.#.#..","....##...","....#...."},
        {"...###...","..#...#..",".#.....#.","#.......#","#.......#","###...###","###...###","###...###",".#.....#."},
        {".........",".........",".#######.","#.#.....#","####..#.#","#.#..#..#","#..###..#",".##...##.","........."}
    };

    // Sistema, claro, oscuro y ajustes en una matriz de 9 × 9.
    private static final String[][] SYMBOLS = {
        {".#######.", "#.......#", "#.......#", "#.......#", "#.......#", ".#######.", "....#....", "..#####..", "........."},
        {"....#....", ".#.....#.", "...###...", "..#...#..", "#.#...#.#", "..#...#..", "...###...", ".#.....#.", "....#...."},
        {"...##....", "..##.....", ".###.....", "####.....", "####....#", "#####..##", ".#######.", "..#####..", "...###..."},
        {"...###...", ".#.###.#.", ".#######.", "###...###", "###...###", "###...###", ".#######.", ".#.###.#.", "...###..."}
    };

    private static void symbol(G g, float x, int id, boolean focus) {
        headerGlyph(g, x, SYMBOLS[id - 1], focus);
    }

    private static void headerGlyph(G g, float x, String[] pattern, boolean focus) {
        int ink = focus ? BG : FG, base = focus ? FG : CARD;
        g.circle(x, 63, 17, base);
        for (int row = 0; row < pattern.length; row++)
            for (int col = 0; col < pattern[row].length(); col++)
                if (pattern[row].charAt(col) == '#')
                    g.circle(x + (col - 4) * 2.25f, 63 + (row - 4) * 2.25f, 0.96f, ink);
    }

    /** Botón que termina en "right"; devuelve dónde empieza. */
    private static float pill(G g, String label, float right, boolean focus) {
        float w = g.measure(label, 15, G.SANS) + 32, x = right - w;
        g.rect(x, 46, w, 34, 17, focus ? FG : CARD);
        g.text(label, x + 16, 69, 15, G.SANS, focus ? BG : FG);
        return x;
    }

    /** Hora en formato de 12 horas, sin cero delante: "2:41". */
    public static String clock12(Calendar c) {
        int hour = c.get(Calendar.HOUR), minute = c.get(Calendar.MINUTE);
        return (hour == 0 ? 12 : hour) + (minute < 10 ? ":0" : ":") + minute;
    }

    public static String ampm(Calendar c) {
        return c.get(Calendar.AM_PM) == Calendar.AM ? "AM" : "PM";
    }

    /** "JUEVES 17 DE DICIEMBRE", sin tildes para la fuente de puntos. */
    public static String date(Calendar c) {
        String[] days = {"DOMINGO", "LUNES", "MARTES", "MIERCOLES", "JUEVES", "VIERNES", "SABADO"};
        String[] months = {"ENERO", "FEBRERO", "MARZO", "ABRIL", "MAYO", "JUNIO", "JULIO", "AGOSTO",
                "SEPTIEMBRE", "OCTUBRE", "NOVIEMBRE", "DICIEMBRE"};
        return days[c.get(Calendar.DAY_OF_WEEK) - 1] + " " + c.get(Calendar.DAY_OF_MONTH)
                + " DE " + months[c.get(Calendar.MONTH)];
    }

    // Línea base y centro vertical comunes para la hora grande, la temperatura y el tiempo.
    private static final float HERO_BASELINE = 268;
    static final float HERO_CENTER = 206;
    private static final int WEATHER_LEFT = 922;
    private static final String[] SUN = {
        ".....#.....",".#...#...#.","..#.....#..","....###....","...#####...",
        "##.#####.##","...#####...","....###....","..#.....#..",".#...#...#.",".....#....."};
    private static final String[] MOON = {
        "....##.....","..###......",".####......",".###....+..","####...+++.",
        "####....+..","#####......",".#####....#",".##########","..########.","....####..."};
    private static final String[] CLOUD = {
        ".....####....","....######...","...########..",".###########.",
        "#############","#############",".###########."};
    private static final String[] PARTLY = {
        "....+..........",".+..+..+.......","...+++.........","..+++++.####...",
        "++++++++#####..","..++++########.","...+##########.", "..#############",
        "..#############","...###########."};
    private static final String[] RAIN = {"...++..++..++","..++..++..++.","..+...+...+.."};
    private static final String[] SNOW = {"..+...+...+..",".+++.+++.+++.","..+...+...+.."};
    private static final String[] FOG = {"..##########...","..##########...","...............",
        "###############","###############","...............","....##########.","....##########."};
    private static final String[] STORM = {".......++....","......++.....",".....++++....",".......+.....","......+......"};

    private static void weather(G g, State s) {
        float x = 1084, width = WIDTH - 68 - x;
        float naturalWidth = s.clockStyle == 0 ? g.measure(s.weather, 80, G.DOT)
                : g.displayWidth(s.weather, s.clockStyle, 56);
        float size = 80 * Math.min(1, width / naturalWidth);
        // La altura visible de los dígitos de puntos es el 70 % del cuerpo.
        float digitsHeight = .7f * size;
        float cityHeight = .7f * 22;
        float gap = 20;
        float temperatureBaseline = HERO_CENTER + (cityHeight + gap + digitsHeight) / 2;
        float cityBaseline = temperatureBaseline - digitsHeight - gap;
        g.text(fit(g, s.city, 22, G.DOT_BOLD, width), x, cityBaseline, 22, G.DOT_BOLD, GREY);
        if (s.clockStyle == 0) g.text(s.weather, x - 3, temperatureBaseline, size, G.DOT, FG);
        else g.styledClock(s.weather, s.clockStyle, x, temperatureBaseline, digitsHeight, FG);
        weatherIcon(g, s.weatherCode, s.daylight, s.light, s.ambientMs);
    }

    static void weatherIcon(G g, int c, boolean daylight, boolean light, long ms) {
        if (c < 0) return;
        String[] icon = CLOUD, drops = null;
        if (c <= 1) icon = daylight ? SUN : MOON;
        else if (c == 2 && daylight) icon = PARTLY;
        else if (c == 45 || c == 48) icon = FOG;
        else if (c >= 95) drops = STORM;
        else if ((c >= 71 && c <= 77) || c == 85 || c == 86) drops = SNOW;
        else if (c >= 51) drops = RAIN;

        matrix(g, icon, drops, light, ms);
    }

    private static void weatherSetup(G g, State s) {
        matrix(g, CLOUD, null, s.light, -1);
        float x = 1084;
        g.text("TIEMPO", x, 184, 22, G.DOT_BOLD, GREY);
        g.text("Añade una ciudad", x, 218, 21, G.SANS, FG);
        g.text("Opciones › Tiempo", x, 242, 17, G.SANS, GREY);
    }

    /** Matriz decorativa; mientras se consulta el clima, una onda recorre los puntos. */
    private static void decorativeMatrix(G g, State s) {
        double t = s.anim / 1000.0;
        for (int j = 0; j < 11; j++) {
            for (int i = 0; i < 24; i++) {
                double d = Math.hypot(i - 8, j - 5);
                float r = (float) Math.max(0.8, 5.2 - d * 0.55);
                int ink = d < 2.3 ? FG : ART;
                if (s.weatherLoading) {
                    double phase = i * 0.5 + j * 0.35 - t * Math.PI;
                    float wave = (float) (0.5 + 0.5 * Math.sin(phase));
                    ink = blend(BG, ink, 0.28f + 0.72f * wave);
                }
                g.circle(WEATHER_LEFT + i * 14, HERO_CENTER + (j - 5) * 14, r, ink);
            }
        }
    }

    private static void matrix(G g, String[] icon, String[] drops, boolean light, long ms) {
        float breath = wave(ms, 5200, 0);
        int top = drops != null ? 0 : (11 - icon.length) / 2;
        for (int j = 0; j < 11; j++) {
            int row = j - top;
            String line = row >= 0 && row < icon.length ? icon[row] : "";
            if (drops != null && j >= 11 - drops.length) line = drops[j - (11 - drops.length)];
            for (int col = 0; col < line.length(); col++) {
                char pixel = line.charAt(col);
                if (pixel == '.') continue;
                int i = col - line.length()/2;
                float d = (float)Math.hypot(i, j - 5);
                float x = 18 + (82 + i) * (34f/3), y = HERO_CENTER + (j-5)*(34f/3);
                int ink = FG;
                if (pixel == '#' && (icon == CLOUD || icon == PARTLY)) {
                    int cloudRow = icon == PARTLY ? row - 3 : row;
                    float depth = Math.max(0, Math.min(1, cloudRow / 6f));
                    ink = blend(light ? ART : GREY, light ? GREY : ART, depth);
                }
                if (icon == SUN || (icon == PARTLY && pixel == '+')) {
                    double distance = icon == SUN ? d : Math.hypot(i+3,row-4);
                    int opacity = distance <= 2.9 ? 255 : 155 + Math.round(63 * breath);
                    ink = (opacity << 24) | 0xF33732;
                } else if (pixel == '+' && drops != null) {
                    int opacity = drops == RAIN ? 145 + (j-8)*55
                            : drops == SNOW && j != 9 ? 175 : 255;
                    if (ms >= 0) {
                        if (drops == STORM) opacity = 218 + Math.round(37 * wave(ms, 3800, 0));
                        else opacity = 185 + Math.round(70 * wave(ms, drops == RAIN ? 1600 : 3200,
                                (j - 8) * 1.55 + Math.floorDiv(i + 6, 4) * 2));
                    }
                    ink = (opacity << 24) | 0xF33732;
                } else if (icon == FOG || (icon == MOON && pixel == '+')) {
                    ink = ART;
                }
                if (ms >= 0 && (icon == FOG || (icon == MOON && pixel == '+')
                        || (pixel == '#' && (icon == CLOUD || icon == PARTLY)))) {
                    float shimmer = wave(ms, 7000, i * .38 + j * .12);
                    ink = opacity(ink, .92f + .08f * shimmer);
                }
                g.circle(x,y,5.1f-d*.14f,ink);
            }
        }
    }

    private static int blend(int a, int b, float t) {
        int color=0xff000000;
        for(int shift=0; shift<=16; shift+=8)
            color |= Math.round(((a>>shift)&255)*(1-t)+((b>>shift)&255)*t)<<shift;
        return color;
    }

    private static float wave(long ms, int period, double phase) {
        return ms < 0 ? 0 : (float)Math.sin((ms % period) * (2 * Math.PI / period) - phase);
    }

    private static int opacity(int ink, float amount) {
        return (ink & 0xffffff) | (Math.round((ink >>> 24) * amount) << 24);
    }

    // Doto 900, matriz 5 × 7 por filas desde la esquina superior izquierda.
    private static final long[] DIGIT_MASKS = {
        0x11518c544L, 0x7c84214c4L, 0x7c226422eL, 0x3a306221fL, 0x211f4a988L,
        0x3a309b43fL, 0x3a336844cL, 0x08444221fL, 0x3a317462eL, 0x1910b662eL
    };

    private static int[] shuffledDots(char digit) {
        long mask = DIGIT_MASKS[digit - '0'];
        int[] dots = new int[Long.bitCount(mask)];
        java.util.concurrent.ThreadLocalRandom random = java.util.concurrent.ThreadLocalRandom.current();
        for (int n = 0; mask != 0; n++, mask &= mask - 1) {
            int k = random.nextInt(n + 1);
            dots[n] = dots[k];
            dots[k] = Long.numberOfTrailingZeros(mask);
        }
        return dots;
    }

    static void prepareMinute(State s, String old) {
        s.previousTime = old;
        if (s.clockStyle != 0) return;
        java.util.Arrays.fill(s.minuteDots, null);
        for (int i = 0; i < s.time.length(); i++) {
            char digit = s.time.charAt(i);
            int prev = old.length() - s.time.length() + i;
            if (digit == ':' || (prev >= 0 && digit == old.charAt(prev))) continue;
            s.minuteDots[2*i] = prev < 0 ? new int[0] : shuffledDots(old.charAt(prev));
            s.minuteDots[2*i+1] = shuffledDots(digit);
        }
    }

    private static void clockDigits(G g, State s) {
        float x = 62;
        float t = s.minuteReveal;
        for (int i = 0; i < s.time.length(); i++) {
            String digit = s.time.substring(i, i + 1);
            if (digit.equals(":")) {
                // En esta fuente los dos puntos quedan una fila por debajo del centro.
                g.text(digit, x, HERO_BASELINE - 16.8f, 176, G.DOT, FG);
            } else if (t < 1 && s.minuteDots[2*i] != null) {
                boolean erase = t < .5f;
                int[] dots = s.minuteDots[2*i + (erase ? 0 : 1)];
                int count = Math.round(dots.length * Math.abs(1 - 2*t));
                if (count > 0) {
                    if (erase) {
                        int prev = s.previousTime.length() - s.time.length() + i;
                        digit = s.previousTime.substring(prev, prev + 1);
                    }
                    g.clockDigit(digit, x, HERO_BASELINE, 176, FG, dots, count);
                }
            } else g.text(digit, x, HERO_BASELINE, 176, G.DOT, FG);
            x += g.measure(digit, 176, G.DOT);
        }
    }

    private static void clock(G g, State s) {
        if (s.track == null) {
            g.text(s.date, 68, 124, 22, G.DOT_BOLD, GREY);
            if (s.clockStyle != 0) {
                float end = g.animatedClock(s, 68, HERO_BASELINE, 124, FG);
                if (!s.ampm.isEmpty()) g.text(s.ampm, end+10, HERO_BASELINE, 27, G.DOT_BOLD, GREY);
                return;
            }
            clockDigits(g, s);
            g.text(s.ampm, 62 + g.measure(s.time, 176, G.DOT) + 16, HERO_BASELINE, 40, G.DOT_BOLD, GREY);
            return;
        }
        // Con una sesión de medios activa la hora se compacta para dejar sitio al reproductor.
        float x = 68;
        g.text(s.date, x, 124, 22, G.DOT_BOLD, GREY);
        x += g.measure(s.date, 22, G.DOT_BOLD) + 22;
        g.circle(x, 116, 2.5f, GREY);
        x += 22;
        g.text(s.time, x, 124, 26, G.DOT, FG);
        x += g.measure(s.time, 26, G.DOT) + 8;
        if (!s.ampm.isEmpty()) g.text(s.ampm, x, 124, 16, G.DOT_BOLD, GREY);
    }

    /** Selector de entrada, abajo a la izquierda. Los nombres largos se recortan. */
    private static void inputs(G g, State s) {
        float x = 68, y = inputTop(s);
        for (int i = 0; i < s.inputs.size(); i++) {
            String own = i < s.inputNames.size() ? s.inputNames.get(i) : "";
            // Con nombre propio van dos líneas: la entrada arriba y el nombre debajo.
            boolean two = own.length() > 0;
            float size = two ? 16 : 19;
            String name = fit(g, s.inputs.get(i), size, G.SANS, 78);
            own = fit(g, own, 14, G.SANS, 78);
            float w = Math.min(146, Math.max(g.measure(name, size, G.SANS), g.measure(own, 14, G.SANS)) + 76);
            boolean f = s.row == 2 && s.col == i;
            g.rect(x, y, w, 64, 22, f ? FG : CARD);
            port(g, x + 18, y + 24, f ? BG : FG);
            g.text(name, x + 58, two ? y + 28 : y + 39, size, G.SANS, f ? BG : FG);
            if (two) g.text(own, x + 58, y + 50, 14, G.SANS, f ? BG : GREY);
            x += w + 10;
        }
    }

    static String fit(G g, String text, float size, int font, float max) {
        if (g.measure(text, size, font) <= max) return text;
        while (text.length() > 1 && g.measure(text + "…", size, font) > max)
            text = text.substring(0, text.length() - 1);
        return text + "…";
    }

    /** Conector HDMI en matriz de puntos, con los contactos en rojo. */
    private static void port(G g, float x, float y, int color) {
        String[] rows = {"#########", "#.......#", "#.ooooo.#", "##.....##", ".#######."};
        for (int r = 0; r < rows.length; r++)
            for (int c = 0; c < rows[r].length(); c++) {
                char p = rows[r].charAt(c);
                if (p != '.') g.rect(x + c * 3.3f, y + r * 3.3f, 2.9f, 2.9f, 0, color);
            }
    }

    private static void suggestions(G g, State s, int row) {
        List<Program> programs = s.media(row);
        String heading = row == State.CONTINUE ? "CONTINUAR VIENDO" : "PARA TI";
        float top = suggestionTop(s, row), headingY = top - 16;
        if (headingY - s.homeOffset > HEIGHT + 28) return;
        float height = CARD_HEIGHT;
        if (programs.isEmpty()) {
            if (row != State.FOR_YOU || !s.suggestionsSkeleton || !s.resumed.isEmpty()) return;
            g.text(heading, 68, headingY, 20, G.DOT_BOLD, blend(GREY, FG, .45f));
            skeleton(g, s);
            return;
        }
        int first = s.mediaIndex(row) / 5 * 5;
        g.text(heading, 68, headingY, 20, G.DOT_BOLD, blend(GREY, FG, .45f));
        if (s.row == row && s.col >= 0 && s.col < programs.size()) {
            String counter = (s.col + 1) + " / " + programs.size();
            float counterX = 1276 - g.measure(counter, 16, G.DOT_BOLD);
            float titleX = 68 + g.measure(heading, 20, G.DOT_BOLD) + 22;
            Program item = programs.get(s.col);
            String detail = item.remainingMillis > 0
                    ? "Quedan " + (1 + (item.remainingMillis - 1) / 60000) + " min" : "";
            float end = counterX - 24;
            if (row == State.CONTINUE && item.progress > 0) {
                int dots = 24;
                int watched = Math.min(dots, Math.max(1, Math.round(dots * item.progress)));
                float start = end - (dots - 1) * 5.3f;
                for (int i = 0; i < dots; i++)
                    g.circle(start + i * 5.3f, headingY - 5, i < watched ? 2 : 1.35f,
                            i < watched ? 0xFFF33732 : DIM);
                end = start - 18;
            }
            if (!detail.isEmpty()) {
                end -= g.measure(detail, 16, G.SANS);
                g.text(detail, end, headingY, 16, G.SANS, GREY);
                end -= 24;
            }
            String title = fit(g, item.title, 18, G.SANS, end - titleX);
            g.text(title, titleX, headingY, 18, G.SANS, FG);
            g.text(counter, counterX, headingY, 16, G.DOT_BOLD, GREY);
        }
        float reveal = s.row == row ? s.cardsReveal : 1;
        g.beginMotion(44, top - 20, 1300, top + height + 24,
                18 * s.cardsDirection * (1 - reveal), 8 * (1 - reveal), .35f + .65f * reveal);
        int limit = Math.min(first + 5, programs.size());
        for (int i = first; i < limit; i++) {
            boolean selected = s.row == row && s.col == i;
            float opacity = (s.light ? .24f : .14f) + (selected ? .14f * s.focusReveal : 0);
            g.posterGlow(programs.get(i), 68 + (i - first) * CARD_STEP, top, opacity);
        }
        for (int i = first; i < limit; i++) {
            Program p = programs.get(i);
            boolean selected = s.row == row && s.col == i;
            float grow = selected ? 4 * s.focusReveal : 0;
            float x = 68 + (i - first) * CARD_STEP - grow;
            float y = top - grow * height / CARD_WIDTH;
            float width = CARD_WIDTH + 2 * grow;
            float h = height * width / CARD_WIDTH;
            float radius = CARD_RADIUS * width / CARD_WIDTH;
            int base = selected ? FOCUS : CARD;
            g.rect(x, y, width, h, radius, base);
            if (g.poster(p, x, y, width, h)) {
                g.sourceLogo(p.pkg, x + 7, y + 7, 32);
            } else {
                if (g.posterPending(p)) {
                    s.posterLoading = true;
                    skeletonDots(g, s, x, y, width, h, base, i);
                } else g.plainIcon(p.pkg, x + width / 2 - 22, y + h / 2 - 22, 44, FG);
            }
            if (selected) {
                int accent = g.posterAccent(p);
                int border = accent == 0 ? FG : blend(FG, accent, s.focusReveal * .78f);
                g.stroke(x - 3, y - 3, width + 6, h + 6, radius + 3, border, 2.8f, false);
            }
        }
        g.endMotion();
    }

    static final float CARD_RADIUS = 29;
    static final float CARD_WIDTH = 228;
    private static final float CARD_STEP = 245;
    static final float CARD_HEIGHT = 150;

    private static float suggestionTop(State s, int row) {
        float first = s.inputs.isEmpty() ? 544 : 504;
        return s.twoMediaRows() && row == State.FOR_YOU ? first + MEDIA_ROW_SPACING : first;
    }

    private static final float MEDIA_ROW_SPACING = 216;
    private static final float SCROLL_PAST_HERO = 200;

    private static float inputTop(State s) {
        return s.twoMediaRows() ? 670 + MEDIA_ROW_SPACING : 670;
    }

    static float homeScrollTarget(State s) {
        if (s.row == State.FOR_YOU && s.twoMediaRows())
            return Math.max(SCROLL_PAST_HERO, suggestionTop(s, s.row) + CARD_HEIGHT + 22 - HEIGHT);
        if (s.row == 2) return Math.max(0, inputTop(s) + 64 + 22 - HEIGHT);
        return 0;
    }

    /** Cinco tarjetas vacías con una ola de puntos mientras llegan las recomendaciones. */
    private static void skeleton(G g, State s) {
        float top = suggestionTop(s, State.FOR_YOU);
        for (int i = 0; i < 5; i++) {
            float x = 68 + i * CARD_STEP;
            g.rect(x, top, CARD_WIDTH, CARD_HEIGHT, CARD_RADIUS, CARD);
            skeletonDots(g, s, x, top, CARD_WIDTH, CARD_HEIGHT, CARD, i);
        }
    }

    /** Ola de puntos que cubre toda la tarjeta en espera. */
    private static void skeletonDots(G g, State s, float x, float y, float w, float h, int base, int index) {
        double t = s.anim / 1000.0;
        float step = 14;
        int cols = Math.max(1, (int) ((w - 24) / step) + 1);
        int rows = Math.max(1, (int) ((h - 24) / step) + 1);
        float left = x + (w - (cols - 1) * step) / 2, top = y + (h - (rows - 1) * step) / 2;
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                double phase = (c + r * 0.7 + index * 2.2) * 0.72 - t * Math.PI * 2 / 1.6;
                float wave = (float) (0.5 + 0.5 * Math.sin(phase));
                g.circle(left + c * step, top + r * step, 2.4f,
                        blend(base, GREY, 0.16f + 0.46f * wave));
            }
        }
    }

    private static float favoritesTop(State s) {
        boolean cards = !s.programs.isEmpty() || !s.resumed.isEmpty() || s.suggestionsLoading;
        return cards ? (s.inputs.isEmpty() ? 338 : 308) : (s.inputs.isEmpty() ? 372 : 360);
    }

    private static float entryOffset(State s, int order) {
        float delay = Math.min(order, 9) * .045f;
        float progress = Math.max(0, (s.pageReveal - delay) / (1 - delay));
        return 12 * (1 - progress) * (1 - progress);
    }

    private static void apps(G g, State s) {
        float top = favoritesTop(s);
        float tile = 120;
        for (int i = 0; i < s.apps.size(); i++) {
            String label = s.moving ? "‹ Mover ›" : s.labels.get(i);
            String pkg = s.apps.get(i);
            boolean focused = s.row == 1 && s.col == i;
            float amount = focused ? s.favoriteTint : pkg.equals(s.previousFavorite) ? 1 - s.favoriteTint : 0;
            int accent = amount > 0 && !s.originalIcons ? favoriteAccent(pkg) : 0;
            int ink = accent == 0 ? FG : blend(FG, accent, amount * (s.light ? .84f : .91f));
            appTile(g, s, pkg, label, 68 + i * 136f, top + entryOffset(s, i), focused, i, tile, ink);
        }
        addFavorite(g, 68 + s.apps.size() * 136f, top + entryOffset(s, s.apps.size()), s.row == 1 && s.col == s.apps.size(), s.focusReveal, tile);
    }

    private static int favoriteAccent(String pkg) {
        switch (pkg) {
            case "com.netflix.ninja": return 0xFFE50914;
            case "com.google.android.youtube.tv":
            case "com.google.android.youtube.tvmusic":
            case "io.gh.reisxd.tizentube.cobalt": return 0xFFFF3737;
            case "com.amazon.amazonvideo.livingroom":
            case "com.amazon.avod.thirdpartyclient": return 0xFF00A8E1;
            case "com.spotify.tv.android": return 0xFF1ED760;
            case "com.wbd.stream":
            case "com.disney.disneyplus": return 0xFF506AEE;
            case "com.stremio.one": return 0xFF7B5BF5;
            case "org.jellyfin.androidtv": return 0xFF00A4DC;
            case "tv.twitch.android.app": return 0xFF9146FF;
            case "com.android.vending": return 0xFF24B86F;
            default: return 0;
        }
    }

    private static void addFavorite(G g, float x, float y, boolean focused, float focusReveal, float tile) {
        float cx = x + tile / 2, cy = y + tile / 2;
        float radius = tile / 2 + (focused ? 2 + 3 * focusReveal : 0);
        int ink = focused ? FG : GREY;
        g.stroke(cx - radius, cy - radius, radius * 2, radius * 2, radius,
                focused ? FG : DIM, focused ? 2.5f : 2, !focused);
        for (int i = -2; i <= 2; i++) {
            g.circle(cx + i * 6, cy, 2.2f, ink);
            if (i != 0) g.circle(cx, cy + i * 6, 2.2f, ink);
        }
        if (focused) {
            String label = "Añadir favoritos";
            g.text(label, cx - g.measure(label, 14, G.SANS) / 2, cy + radius + 23, 14, G.SANS, FG);
        }
    }

    private static void appTile(G g, State s, String pkg, String label, float x, float y, boolean f, int index, float tile, int ink) {
        float size = tile;
        if (f) {
            float grow = 2 + 3 * s.focusReveal + 4 * s.launchPress;
            x -= grow;
            y -= grow;
            size += 2 * grow;
        }
        int base = f ? FOCUS : CARD;
        g.rect(x, y, size, size, size / 2, base);
        if (s.originalIcons) g.icon(pkg, x, y, size, FG);
        else {
            float inner = size * 88f / 108f;
            g.icon(pkg, x + (size - inner) / 2, y + (size - inner) / 2, inner, ink);
        }
        if (g.iconPending(pkg)) {
            g.rect(x, y, size, size, size / 2, base);
            skeletonDots(g, s, x + size * .15f, y + size * .15f, size * .7f, size * .7f, base, index);
            s.iconLoading = true;
        }
        if (f) g.stroke(x, y, size, size, size / 2, ink, 2.5f, false);
        if (f) {
            label = fit(g, label, 14, G.SANS, 147);
            g.text(label, x + size / 2 - g.measure(label, 14, G.SANS) / 2, y + size + 23, 14, G.SANS, FG);
        }
    }

    /** Widget de reproducción en el hueco superior izquierdo, donde estaba la hora grande. */
    private static void player(G g, State s) {
        if (s.track == null) return;
        float width = 720, height = 124, x = 68, y = 152;
        boolean focus = s.row == 3;
        g.rect(x, y, width, height, 22, CARD);
        float inset = 14, art = 96;
        g.rect(x + inset, y + inset, art, art, 18, FOCUS);
        glyph(g, NOTE, x + inset + art / 2 - 2.44f * 4.6f, y + inset + art / 2 - 2.44f * 4.6f, 4.6f, GREY);
        g.cover(x + inset, y + inset, art);
        String head = s.playing ? "REPRODUCIENDO" : "EN PAUSA";
        int count = columns(s, 3);
        float textX = x + 128;
        float textWidth = width - 164 - count * 58;
        g.text(head, textX, y + 32, 13, G.DOT_BOLD, GREY);
        g.text(fit(g, s.track, 21, G.SANS, textWidth), textX, y + 63, 21, G.SANS, FG);
        String detail = s.artist.isEmpty() ? s.source : s.source.isEmpty() ? s.artist : s.artist + "  ·  " + s.source;
        g.text(fit(g, detail, 14, G.SANS, textWidth), textX, y + 88, 14, G.SANS, GREY);
        if (s.progress >= 0) {
            float radius = 1.8f;
            float rightInset = 24;
            float start = textX + radius, end = x + width - rightInset - radius;
            float baseline = y + height - inset - radius;
            int intervals = Math.round((end - start) / 6);
            int played = Math.round(s.progress * (intervals + 1));
            for (int i = 0; i <= intervals; i++)
                g.circle(start + (end - start) * i / intervals, baseline, radius,
                        i < played ? 0xFFF33732 : DIM);
        }
        for (int i = 0; i < count; i++) {
            float cx = x + width - 42 - (count - 1 - i) * 58, cy = y + height / 2;
            boolean f = focus && s.col == i;
            g.circle(cx, cy, f ? 24 + 2 * s.focusReveal : 24, f ? FG : FOCUS);
            int action = s.action(i);
            String[] b = action == State.STOP_CONTROL ? STOP : action == 1 ? PREVIOUS
                    : action == 4 ? NEXT : s.playing ? PAUSE : PLAY;
            glyph(g, b, cx - b[0].length() * 1.6f, cy - b.length * 1.6f, 3.2f, f ? BG : FG);
        }
    }

    static float libraryX(int index) {
        return 120 + index % Navigation.COLS * 168;
    }

    static float libraryY(int index) {
        return 132 + index % Navigation.PAGE / Navigation.COLS * 132;
    }

    static float haloCenterY(State s) {
        return s.library ? libraryY(s.index) + 48 : favoritesTop(s) + 60 - s.homeOffset;
    }

    private static void library(G g, State s) {
        int start = s.index / Navigation.PAGE * Navigation.PAGE;
        int pages = Math.max(1, (s.catalog.size() + Navigation.PAGE - 1) / Navigation.PAGE);
        g.text((1 + start / Navigation.PAGE) + " / " + pages, 1160, 109, 20, G.DOT_BOLD, GREY);
        if (s.catalog.isEmpty()) g.text("Sin aplicaciones visibles", 68, 213, 24, G.SANS, FG);
        for (int i = start; i < Math.min(start + Navigation.PAGE, s.catalog.size()); i++) {
            int order = (i - start) / Navigation.COLS + i % Navigation.COLS;
            float x = libraryX(i);
            float y = libraryY(i) + entryOffset(s, order);
            boolean focused = s.libraryTab < 0 && i == s.index;
            appTile(g, s, s.catalog.get(i), s.titles.get(i), x, y, focused, i, 96, FG);
        }
        g.text("OK   Abrir       ·       Mantén OK   Editar favoritos u ocultar       ·       Atrás   Volver", 68, 696, 18, G.SANS, GREY);
    }

    private static final String[] NOTE = {"..###", "..#.#", "..#..", "###..", "###.."};
    private static final String[] PLAY = {"#...", "##..", "###.", "####", "###.", "##..", "#..."};
    private static final String[] STOP = {"#####", "#####", "#####", "#####", "#####"};
    private static final String[] PAUSE = {"##.##", "##.##", "##.##", "##.##", "##.##"};
    private static final String[] NEXT = {"#...#", "##..#", "###.#", "##..#", "#...#"};
    private static final String[] PREVIOUS = {"#...#", "#..##", "#.###", "#..##", "#...#"};

    /** Icono en matriz de puntos. */
    private static void glyph(G g, String[] rows, float x, float y, float cell, int color) {
        for (int r = 0; r < rows.length; r++)
            for (int c = 0; c < rows[r].length(); c++)
                if (rows[r].charAt(c) == '#') g.rect(x + c * cell, y + r * cell, cell * 0.88f, cell * 0.88f, 0, color);
    }
}
