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
    }

    /** Datos que cambian. */
    public static final class State {
        public List<Program> programs = new ArrayList<>();
        public int programIndex;
        public String deviceName = "TV", time = "8:45", ampm = "PM", date = "JUEVES 17 DE DICIEMBRE", weather = "", city = "",
                network = "Sin red";
        public List<String> apps = new ArrayList<String>(), labels = new ArrayList<String>();
        /** fila 0: botones de arriba; 1: apps y Biblioteca; 2: entradas HDMI; 3: reproductor. */
        public int row = 1, col = 0, lastApp, index;
        public boolean library, daylight;
        public int weatherCode;
        public List<String> catalog = new ArrayList<>(), titles = new ArrayList<>();
        /** "Auto", "Claro" u "Oscuro". */
        public String themeMode = "Auto";
        /** Texto del botón de apagado; null si el TV no lo permite. */
        public String timer;
        /** Sesión multimedia; track es null si no hay nada. */
        public String track, artist = "", source = "";
        public float progress = -1;
        public int controls = 7;

        public int action(int column) {
            for (int bit = 1; bit <= 4; bit <<= 1)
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
        public boolean weatherLoading;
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
        return row == 4 ? s.programs.size() : row == 0 ? (s.timer == null ? 3 : 4) : row == 1 ? s.apps.size() + 1 : row == 2 ? s.inputs.size() : s.track == null ? 0 : Integer.bitCount(s.controls);
    }

    public static void draw(G g, State s) {
        theme(s.light);
        s.posterLoading = false;
        s.iconLoading = false;
        g.rect(0, 0, WIDTH, HEIGHT, 0, BG);
        g.grid(18, 16, 34, 1.6f, DOTS);
        if (s.library) { library(g, s); return; }
        header(g, s);
        if (s.weather.isEmpty()) decorativeMatrix(g, s);
        else weather(g, s);
        clock(g, s);
        if (s.track != null) player(g, s);
        apps(g, s);
        suggestions(g, s);
        inputs(g, s);
    }

    private static void header(G g, State s) {

        // Botones, de derecha a izquierda: ajustes, opciones, tema y apagado (si el TV lo permite).
        int first = s.timer == null ? 1 : 0;
        int focused = s.row == 0 ? s.col + first : -1;
        float x = WIDTH - 102;
        symbol(g, x + 17, 4, focused == 3);
        x = pill(g, "Opciones", x - 10, focused == 2);
        x -= 44;
        int selected = "Claro".equals(s.themeMode) ? 2 : "Oscuro".equals(s.themeMode) ? 3 : 1;
        symbol(g, x + 17, selected, focused == 1);
        if (s.timer != null) x = pill(g, s.timer, x - 10, s.row == 0 && s.col == 0);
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
        g.text(fit(g, s.deviceName, 19, G.DOT_BOLD, Math.max(50, Math.min(560, right-80))), 68, 70, 19, G.DOT_BOLD, GREY);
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
        int ink = focus ? BG : FG, base = focus ? FG : CARD;
        g.circle(x, 63, 17, base);
        String[] pattern = SYMBOLS[id - 1];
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
    private static final float HERO_CENTER = 206;
    // El bloque del tiempo se sitúa ligeramente por debajo de la hora.
    private static final float WEATHER_DROP = 8;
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
        float size = Math.min(80, 80 * width / g.measure(s.weather, 80, G.DOT));
        g.text(fit(g, s.city, 22, G.DOT_BOLD, width), x, 184 + WEATHER_DROP, 22, G.DOT_BOLD, GREY);
        g.text(s.weather, x - 3, HERO_BASELINE + WEATHER_DROP, size, G.DOT, FG);
        int c = s.weatherCode;
        String[] icon = CLOUD, drops = null;
        if (c <= 1) icon = s.daylight ? SUN : MOON;
        else if (c == 2 && s.daylight) icon = PARTLY;
        else if (c == 45 || c == 48) icon = FOG;
        else if (c >= 95) drops = STORM;
        else if ((c >= 71 && c <= 77) || c == 85 || c == 86) drops = SNOW;
        else if (c >= 51) drops = RAIN;

        matrix(g, icon, drops, s.light);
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
                g.circle(WEATHER_LEFT + i * 14, HERO_CENTER + WEATHER_DROP + (j - 5) * 14, r, ink);
            }
        }
    }

    private static void matrix(G g, String[] icon, String[] drops, boolean light) {
        int top = drops != null ? 0 : (11 - icon.length) / 2;
        for (int j = 0; j < 11; j++) {
            int row = j - top;
            String line = row >= 0 && row < icon.length ? icon[row] : "";
            if (drops != null && j >= 11 - drops.length) line = drops[j - (11 - drops.length)];
            for (int i = -8; i <= 8; i++) {
                int col = i + line.length()/2;
                char pixel = col >= 0 && col < line.length() ? line.charAt(col) : '.';
                float d = (float)Math.hypot(i, j - 5);
                float x = 18 + (82 + i) * (34f/3), y = HERO_CENTER + WEATHER_DROP + (j-5)*(34f/3);
                if (pixel == '.') {
                    float fade = Math.max(0, 1-d/7);
                    if (fade > 0) g.circle(x,y,0.65f + 2.4f*fade,blend(BG,ART,fade*0.68f));
                } else {
                    int ink = FG;
                    if (pixel == '#' && (icon == CLOUD || icon == PARTLY)) {
                        int cloudRow = icon == PARTLY ? row - 3 : row;
                        float depth = Math.max(0, Math.min(1, cloudRow / 6f));
                        ink = blend(light ? ART : GREY, light ? GREY : ART, depth);
                    }
                    if (icon == SUN || (icon == PARTLY && pixel == '+')) {
                        double distance = icon == SUN ? d : Math.hypot(i+3,row-4);
                        int opacity = distance <= 2.9 ? 255 : 155;
                        ink = (opacity << 24) | 0xF33732;
                    } else if (pixel == '+' && drops != null) {
                        int opacity = drops == RAIN ? 145 + (j-8)*55
                                : drops == SNOW && j != 9 ? 175 : 255;
                        ink = (opacity << 24) | 0xF33732;
                    } else if (icon == FOG || (icon == MOON && pixel == '+')) {
                        ink = ART;
                    }
                    g.circle(x,y,5.1f-d*.14f,ink);
                }
            }
        }
    }

    private static int blend(int a, int b, float t) {
        int color=0xff000000;
        for(int shift=0; shift<=16; shift+=8)
            color |= Math.round(((a>>shift)&255)*(1-t)+((b>>shift)&255)*t)<<shift;
        return color;
    }

    private static void clock(G g, State s) {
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
        float x = 68;
        for (int i = 0; i < s.inputs.size(); i++) {
            String own = i < s.inputNames.size() ? s.inputNames.get(i) : "";
            // Con nombre propio van dos líneas: la entrada arriba y el nombre debajo.
            boolean two = own.length() > 0;
            float size = two ? 16 : 19;
            String name = fit(g, s.inputs.get(i), size, G.SANS, 78);
            own = fit(g, own, 14, G.SANS, 78);
            float w = Math.min(146, Math.max(g.measure(name, size, G.SANS), g.measure(own, 14, G.SANS)) + 76);
            boolean f = s.row == 2 && s.col == i;
            g.rect(x, INPUT_Y, w, 64, 22, f ? FG : CARD);
            port(g, x + 18, INPUT_Y + 24, f ? BG : FG);
            g.text(name, x + 58, two ? INPUT_Y + 28 : INPUT_Y + 39, size, G.SANS, f ? BG : FG);
            if (two) g.text(own, x + 58, INPUT_Y + 50, 14, G.SANS, f ? BG : GREY);
            x += w + 10;
        }
    }

    private static String fit(G g, String text, float size, int font, float max) {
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

    private static void suggestions(G g, State s) {
        if (s.programs.isEmpty()) {
            if (!s.suggestionsSkeleton) return;
            g.text("PARA TI", 68, suggestionHeading(s), 18, G.DOT_BOLD, GREY);
            skeleton(g, s);
            return;
        }
        int first = s.programIndex / 5 * 5;
        g.text("PARA TI", 68, suggestionHeading(s), 18, G.DOT_BOLD, GREY);
        if (s.row == 4) {
            String counter = (s.col+1) + " / " + s.programs.size();
            g.text(counter, 1276-g.measure(counter,16,G.DOT_BOLD), suggestionHeading(s), 16, G.DOT_BOLD, GREY);
        }
        float top = suggestionTop(s);
        for (int i = first; i < Math.min(first+5, s.programs.size()); i++) {
            Program p = s.programs.get(i);
            float x = 68 + (i-first)*244;
            boolean selected = s.row == 4 && s.col == i;
            g.rect(x,top,232,CARD_HEIGHT,22,selected ? FOCUS : CARD);
            boolean poster = g.poster(p,x,top,232,CARD_HEIGHT,selected);
            if (!poster) {
                if (g.posterPending(p)) {
                    s.posterLoading = true;
                    skeletonDots(g, s, x, top, 232, CARD_HEIGHT, selected ? FOCUS : CARD, i);
                } else g.plainIcon(p.pkg,x+94,top+10,44,FG);
            }
            // La fuente se reconoce por su marca, como los iconos de la fila de Inicio.
            // El doble fondo oscuro mantiene legible el icono sin tapar demasiado el cartel.
            float badgeX = x + 8;
            g.rect(badgeX,top+6,36,32,16,0x550B0B0C);
            g.rect(badgeX+2,top+8,32,28,14,0x660B0B0C);
            g.plainIcon(p.pkg,badgeX+6,top+10,24,0xFFF4F4F4);
            if (selected) g.text(fit(g,p.title,16,G.SANS,204),x+14,top+CARD_HEIGHT-18,16,G.SANS,0xFFF4F4F4);
            if (poster && p.progress > 0) {
                for (int d=0; d<48; d++)
                    g.circle(x+15+d*4.25f,top+CARD_HEIGHT-9,d<Math.round(48*p.progress)?2.1f:1.35f,
                            d<Math.round(48*p.progress)?0xFFF33732:0xB3C9C9C6);
            }
            if (selected) g.stroke(x-3,top-3,238,CARD_HEIGHT+6,22,FG,2.5f,false);
        }
    }

    private static final float CARD_HEIGHT = 150;

    /** Las filas se reparten en la altura disponible; sin entradas HDMI sobra más aire. */
    private static float suggestionHeading(State s) { return s.inputs.isEmpty() ? 526 : 488; }
    private static float suggestionTop(State s) { return s.inputs.isEmpty() ? 544 : 504; }
    private static final float INPUT_Y = 670;

    /** Cinco tarjetas vacías con una ola de puntos mientras llegan las recomendaciones. */
    private static void skeleton(G g, State s) {
        float top = suggestionTop(s);
        for (int i = 0; i < 5; i++) {
            float x = 68 + i * 244;
            g.rect(x, top, 232, CARD_HEIGHT, 22, CARD);
            skeletonDots(g, s, x, top, 232, CARD_HEIGHT, CARD, i);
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

    private static void apps(G g, State s) {
        // Se reparte la altura disponible: con entradas HDMI el bloque va más compacto.
        boolean cards = !s.programs.isEmpty() || s.suggestionsLoading;
        float top = cards ? (s.inputs.isEmpty() ? 338 : 308)
                : (s.inputs.isEmpty() ? 372 : 360);
        for (int i = 0; i <= s.apps.size(); i++) {
            boolean library = i == s.apps.size();
            String label = library ? "Biblioteca" : s.moving ? "‹ Mover ›" : s.labels.get(i);
            appTile(g, s, library ? null : s.apps.get(i), label, 68 + i * 136f,
                    top, s.row == 1 && s.col == i, i, 120);
        }
    }

    private static void appTile(G g, State s, String pkg, String label, float x, float y, boolean f, int index, float tile) {
        float size = tile;
        if (f) { x -= 5; y -= 5; size += 10; }
        if (pkg == null) {
            g.stroke(x, y, size, size, size / 2, f ? FG : DIM, 2, true);
            for (int i = 0; i < 9; i++)
                g.circle(x + size / 2 + (i % 3 - 1) * 18, y + size / 2 + (i / 3 - 1) * 18, 5, f ? FG : GREY);
        } else {
            int base = f ? FOCUS : CARD;
            g.rect(x, y, size, size, size / 2, base);
            if (s.originalIcons) g.icon(pkg, x, y, size, FG);
            else {
                float inner = size * 88f / 108f;
                g.icon(pkg, x + (size - inner) / 2, y + (size - inner) / 2, inner, FG);
            }
            if (g.iconPending(pkg)) {
                g.rect(x, y, size, size, size / 2, base);
                skeletonDots(g, s, x + size * .15f, y + size * .15f, size * .7f, size * .7f, base, index);
                s.iconLoading = true;
            }
            if (f) g.stroke(x, y, size, size, size / 2, FG, 2.5f, false);
        }
        if (f) {
            label = fit(g, label, 14, G.SANS, 147);
            g.text(label, x + size / 2 - g.measure(label, 14, G.SANS) / 2, y + size + 23, 14, G.SANS, FG);
        }
    }

    /** Widget de reproducción en el hueco superior izquierdo, donde estaba la hora grande. */
    private static void player(G g, State s) {
        if (s.track == null) return;
        float width = 720, height = 124, x = 68, y = HERO_CENTER + WEATHER_DROP - height / 2;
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
            for (int i = 0; i <= (int)(textWidth / 6); i++)
                g.circle(textX + 1 + i * 6, y + 105, 1.8f,
                        i < s.progress * (1 + (int)(textWidth / 6)) ? 0xFFF33732 : DIM);
        }
        for (int i = 0; i < count; i++) {
            float cx = x + width - 42 - (count - 1 - i) * 58, cy = y + height / 2;
            boolean f = focus && s.col == i;
            g.circle(cx, cy, 24, f ? FG : FOCUS);
            String[] b = s.action(i) == 1 ? PREVIOUS : s.action(i) == 4 ? NEXT : s.playing ? PAUSE : PLAY;
            glyph(g, b, cx - b[0].length() * 1.6f, cy - b.length * 1.6f, 3.2f, f ? BG : FG);
        }
    }

    private static void library(G g, State s) {
        int start = s.index / Navigation.PAGE * Navigation.PAGE;
        int pages = Math.max(1, (s.catalog.size() + Navigation.PAGE - 1) / Navigation.PAGE);
        g.text("BIBLIOTECA", 68, 92, 40, G.DOT_BOLD, FG);
        g.text((1 + start / Navigation.PAGE) + " / " + pages, 1160, 90, 24, G.DOT_BOLD, GREY);
        if (s.catalog.isEmpty()) g.text("Sin aplicaciones visibles", 68, 213, 24, G.SANS, FG);
        for (int i = start; i < Math.min(start + Navigation.PAGE, s.catalog.size()); i++) {
            float x = 120 + (i - start) % Navigation.COLS * 168, y = 132 + (i - start) / Navigation.COLS * 132;
            appTile(g, s, s.catalog.get(i), s.titles.get(i), x, y, i == s.index, i, 96);
        }
        g.text("OK   Abrir       ·       Mantén OK   Editar favoritos u ocultar       ·       Atrás   Volver", 68, 696, 18, G.SANS, GREY);
    }

    private static final String[] NOTE = {"..###", "..#.#", "..#..", "###..", "###.."};
    private static final String[] PLAY = {"#...", "##..", "###.", "####", "###.", "##..", "#..."};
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
