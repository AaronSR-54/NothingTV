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
        int header = s.headerColumn();
        if (header >= 0 && dx != 0) {
            int next = Math.floorMod(header + dx, Ui.columns(s, 0));
            if (s.page() != 0) s.libraryTab = next;
            else s.col = next;
            return;
        }
        if (s.forecastPage) return;
        if (s.library) {
            if (s.libraryTab >= 0) {
                if (dy > 0 && !s.catalog.isEmpty()) s.libraryTab = -1;
            } else if (dy < 0 && s.index % PAGE < COLS) {
                s.libraryTab = 1;
            } else {
                s.index = libraryMove(s.index, s.catalog.size(), dx, dy);
            }
            return;
        }
        int row = s.row, col = s.col;
        if (dy != 0) {
            int[] order = {0, 3, 1, Ui.State.CONTINUE, Ui.State.FOR_YOU, 2};
            int position = 0;
            while (order[position] != row) position++;
            // Desde el encabezado se entra en favoritos, igual que al bajar del reproductor.
            if (row == 0 && dy > 0) position = 1;
            for (int next = position + dy; next >= 0 && next < order.length; next += dy) {
                int target = order[next];
                if (Ui.columns(s, target) == 0) continue;
                row = target;
                if (row == 0) col = 0;
                else if (row == 3) col = enterControls(s);
                else if (row == 1) col = s.lastApp;
                else if (Ui.State.mediaRow(row)) col = s.mediaIndex(row);
                break;
            }

        } else col += dx;
        s.row = row;
        s.col = Math.max(0, Math.min(col, Ui.columns(s, row) - 1));
        if (Ui.State.mediaRow(row)) s.setMediaIndex(row, s.col);
        if (row == 1) s.lastApp = s.col;
    }

    /** Al entrar en el reproductor, enfoca pausa/reanudar si está disponible. */
    private static int enterControls(Ui.State s) {
        return (s.controls & 3) == 3 ? 1 : 0;
    }
}
