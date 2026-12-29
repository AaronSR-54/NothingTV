package com.aaronsr.nothingtv;
import java.util.*;

public class NavigationTest {
    private static final int[][] KEYS = {{1,0},{-1,0},{0,1},{0,-1}};
    public static void main(String[] args) {
        int cases = 0;
        for (int apps = 0; apps <= 8; apps++)
        for (int hdmi = 0; hdmi <= 4; hdmi++)
        for (int cards : new int[]{0, 1, 8})
        for (int flags = 0; flags < 18; flags++) {
            Ui.State s = new Ui.State();
            s.programs = Collections.nCopies(cards,new Ui.Program());
            s.timer = (flags & 1) != 0 ? "Timer" : null;
            s.track = flags >= 2 ? "Song" : null;
            s.controls = flags < 2 ? 0 : flags / 2 - 1;
            s.apps = Collections.nCopies(apps, "app");
            s.inputs = Collections.nCopies(hdmi, "HDMI");
            int count = 0;
            for (int r = 0; r < 5; r++) count += Ui.columns(s, r);
            Set<Integer> reached = new HashSet<>();
            Queue<Integer> q = new ArrayDeque<>();
            q.add(100);
            while (!q.isEmpty()) {
                int n = q.remove();
                if (!reached.add(n)) continue;
                for (int[] key : KEYS) {
                    s.row = n/100; s.col = n/10%10; s.lastApp = n%10;
                    Navigation.move(s, key[0], key[1]);
                    assert s.col >= 0 && s.col < Ui.columns(s, s.row);
                    q.add(100*s.row + 10*s.col + s.lastApp);
                }
            }
            assert reached.stream().map(n -> n/10).distinct().count() == count;
            s.row = s.col = 0;
            Navigation.move(s, -1, 0);
            assert s.col == Ui.columns(s, 0)-1;
            Navigation.move(s, 1, 0);
            assert s.col == 0;
            s.library = true;
            s.libraryTab = 1;
            Navigation.move(s, 1, 0);
            assert s.headerColumn() == 2;
            s.library = false;
            s.forecastPage = true;
            Navigation.move(s, -1, 0);
            assert s.headerColumn() == 1;
            s.libraryTab = Ui.columns(s, 0)-1;
            Navigation.move(s, 1, 0);
            assert s.headerColumn() == 0;
            s.forecastPage = false;
            s.row = 1; s.col = s.lastApp = apps;
            boolean controls = Ui.columns(s, 3) > 0;
            Navigation.move(s, 0, -1);
            if (controls) {
                assert s.row == 3;
                Navigation.move(s, 0, -1);
            }
            assert s.row == 0 && s.col == 0;
            Navigation.move(s, 0, 1);
            assert s.row == 1 && s.col == apps;
            if (cards > 0) {
                Navigation.move(s,0,1);
                assert s.row == 4;
                for (int i=1;i<cards;i++) Navigation.move(s,1,0);
                assert s.col == cards-1;
                Navigation.move(s,0,-1);
                assert s.row == 1 && s.col == apps;
            }
            cases++;
        }
        for (int n = 0; n <= 200; n++) {
            int idx = 0;
            for (int i = 0; i < n; i++) {
                assert idx == i;
                for (int[] k : KEYS) {
                    int next = Navigation.libraryMove(idx, n, k[0], k[1]);
                    assert next >= 0 && next < n;
                }
                idx = Navigation.libraryMove(idx, n, 1, 0);
            }
            assert Navigation.libraryMove(idx, n, 1, 0) == Math.max(0, n-1);
        }
        Ui.State mediaRows = new Ui.State();
        mediaRows.resumed = Collections.nCopies(6, new Ui.Program());
        mediaRows.programs = Collections.nCopies(8, new Ui.Program());
        mediaRows.inputs = Collections.singletonList("HDMI");
        Navigation.move(mediaRows, 0, 1);
        assert mediaRows.row == Ui.State.CONTINUE && mediaRows.col == 0;
        assert Ui.homeScrollTarget(mediaRows) == 0;
        Navigation.move(mediaRows, 1, 0);
        Navigation.move(mediaRows, 0, 1);
        assert mediaRows.row == Ui.State.FOR_YOU && mediaRows.col == 0;
        float recommendationScroll = Ui.homeScrollTarget(mediaRows);
        assert recommendationScroll > 0;
        Navigation.move(mediaRows, 0, 1);
        assert mediaRows.row == 2;
        assert Ui.homeScrollTarget(mediaRows) > recommendationScroll;
        Navigation.move(mediaRows, 0, -1);
        Navigation.move(mediaRows, 0, -1);
        assert mediaRows.row == Ui.State.CONTINUE && mediaRows.col == 1;
        assert Ui.homeScrollTarget(mediaRows) == 0;
        mediaRows.programs = Collections.emptyList();
        Navigation.move(mediaRows, 0, 1);
        assert mediaRows.row == 2;
        List<String> apps = Arrays.asList("a","b");
        Order o = Order.decode(Order.encode(new Order(Order.dockKey(apps), apps, 2)));
        assert o.keys.equals(apps) && Order.docked(o, apps) == 2;
        assert Order.decode("tvhome-order 1\ndock a,b\na\na\n") == null;
        System.out.println(cases+" configuraciones, 201 tamaños de biblioteca, orden y duplicados OK");
    }
}
