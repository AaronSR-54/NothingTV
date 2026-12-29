package com.aaronsr.nothingtv;

/** Lo mínimo que la interfaz necesita para dibujarse: Android en el TV, Java2D en la vista previa. */
public interface G {
    int SANS = 0, DOT = 1, DOT_BOLD = 2;
    default void beginMotion(float left, float top, float right, float bottom,
                             float dx, float dy, float opacity) {}
    default void endMotion() {}
    /** false si el dispositivo ya ha reproducido la lista de dibujo de esta sección. */
    default boolean beginRows() { return true; }
    default void endRows() {}
    default void beginHomeViewport(float offset) {}
    default void endHomeViewport() {}
    default void ambientBackdrop(float cardTop) {}
    default void homeLighting(boolean light) { rect(0, 0, Ui.WIDTH, Ui.HEIGHT, 0, Ui.BG); }
    default void drawForecast() {}
    default void ambientLights(boolean light, long time, int primary, int secondary) {}
    default void solarHalo(boolean light, float x, float y, int tint, float scroll, float focus) {}
    default void homeGrid(float x0, float y0, float step, float r, int color, boolean light) {
        grid(x0, y0, step, r, color);
    }
    void rect(float x, float y, float w, float h, float r, int color);
    void stroke(float x, float y, float w, float h, float r, int color, float width, boolean dashed);
    /** Puntos del fondo, cada "step" desde (x0, y0) hasta llenar el lienzo. */
    void grid(float x0, float y0, float step, float r, int color);
    void circle(float cx, float cy, float r, int color);
    void line(float x1, float y1, float x2, float y2, int color, float width);
    void text(String s, float x, float baseline, float size, int font, int color);
    default float displayWidth(String value, int style, float height) {
        return measure(value, height, SANS);
    }
    default float styledClock(String time, int style, float left, float baseline, float height, int color) {
        text(time, left, baseline, height, SANS, color);
        return left + measure(time, height, SANS);
    }
    default float animatedClock(Ui.State s, float left, float baseline, float height, int color) {
        return styledClock(s.time, s.clockStyle, left, baseline, height, color);
    }
    default void clockDigit(String digit, float x, float baseline, float size, int color,
                            int[] dots, int count) {
        text(digit, x, baseline, size, DOT, color);
    }
    float measure(String s, float size, int font);
    /** Figura del icono de la app, de un solo color, centrada en el cuadro. */
    void icon(String pkg, float x, float y, float size, int color);
    /** Figura lisa de la app, aunque el modo de iconos activo sea otro. */
    default void plainIcon(String pkg, float x, float y, float size, int color) {
        icon(pkg, x, y, size, color);
    }
    /** El icono se está preparando en segundo plano. */
    default boolean iconPending(String pkg) { return false; }
    /** Carátula de lo que suena, en blanco y negro. No dibuja nada si no hay. */
    void cover(float x, float y, float size);
    default void sourceLogo(String pkg, float x, float y, float size) {
        plainIcon(pkg, x, y, size, 0xFFFFFFFF);
    }
    default int posterAccent(Ui.Program item) { return 0; }
    default void posterGlow(Ui.Program item, float x, float y, float opacity) {}
    default boolean poster(Ui.Program item, float x, float y, float width, float height) { return false; }
    /** El póster se está descargando; la tarjeta muestra un skeleton mientras tanto. */
    default boolean posterPending(Ui.Program item) { return false; }
}
