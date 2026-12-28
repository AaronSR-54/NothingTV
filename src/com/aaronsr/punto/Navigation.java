package com.aaronsr.punto;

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
        if (dy < 0) {
            if ((row == 2 || row == 3) && !s.programs.isEmpty()) {
                col = s.programIndex;
                row = 4;
            } else if (row > 1) { row = 1; col = s.lastApp; }
            else if (row == 1) { row = 0; col = Ui.columns(s, 0) - 1; }
        } else if (dy > 0) {
            if (row == 0) { row = 1; col = s.lastApp; }
            else if (row == 1 && !s.programs.isEmpty()) {
                row = 4;
                col = s.programIndex;
            } else if (row == 1 || row == 4) {
                if (row == 4 && s.inputs.isEmpty() && Ui.columns(s,3) == 0) return;
                if (row == 4) col = col % 5 * 2 + 1;
                if (Ui.columns(s, 3) > 0 && (s.inputs.isEmpty() || col >= 5)) row = 3;
                else if (!s.inputs.isEmpty()) row = 2;
                if (row == 3) col = (s.controls & 3) == 3 ? 1 : 0;
            }
        } else if (dx < 0 && row == 3 && col == 0 && !s.inputs.isEmpty()) {
            row = 2; col = s.inputs.size() - 1;
        } else if (dx > 0 && Ui.columns(s, 3) > 0 && row == 2 && col == s.inputs.size() - 1) {
            row = 3; col = 0;
        } else col += dx;
        s.row = row;
        s.col = Math.max(0, Math.min(col, Ui.columns(s, row) - 1));
        if (row == 4) s.programIndex = s.col;
        if (row == 1) s.lastApp = s.col;
    }
}
