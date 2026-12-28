package com.aaronsr.nothingtv;

final class Navigation {
    static final int COLS = 7, ROWS = 4, PAGE = COLS * ROWS;

    static int libraryMove(int index, int count, int dx, int dy) {
        if (count == 0) return 0;
        int next = index + dx + dy * COLS;
        if (next < 0) return index;
        if (next >= count) {
            if (dy > 0 && (index / COLS + 1) * COLS < count) return count - 1;
            return index;
        }
        return next;
    }

    static void move(Ui.State s, int dx, int dy) {
        if (s.library) {
            s.index = libraryMove(s.index, s.catalog.size(), dx, dy);
            return;
        }
        int row = s.row, col = s.col;
        boolean controls = Ui.columns(s, 3) > 0;
        if (dy < 0) {
            if (row == 1) {
                if (controls) { row = 3; col = enterControls(s); }
                else { row = 0; col = Ui.columns(s, 0) - 1; }
            } else if (row == 3) { row = 0; col = Ui.columns(s, 0) - 1; }
            else if ((row == 2) && !s.programs.isEmpty()) { row = 4; col = s.programIndex; }
            else if (row == 2) { row = 1; col = s.lastApp; }
            else if (row == 4) { row = 1; col = s.lastApp; }
        } else if (dy > 0) {
            if (row == 0) { row = 1; col = s.lastApp; }
            else if (row == 3) { row = 1; col = s.lastApp; }
            else if (row == 1 && !s.programs.isEmpty()) {
                row = 4;
                col = s.programIndex;
            } else if (row == 1) {
                if (!s.inputs.isEmpty()) { row = 2; col = Math.min(col, s.inputs.size() - 1); }
            } else if (row == 4) {
                if (!s.inputs.isEmpty()) { row = 2; col = Math.min(col, s.inputs.size() - 1); }
            }
        } else col += dx;
        s.row = row;
        s.col = Math.max(0, Math.min(col, Ui.columns(s, row) - 1));
        if (row == 4) s.programIndex = s.col;
        if (row == 1) s.lastApp = s.col;
    }

    /** Al entrar en el reproductor, enfoca pausa/reanudar si está disponible. */
    private static int enterControls(Ui.State s) {
        return (s.controls & 3) == 3 ? 1 : 0;
    }
}
