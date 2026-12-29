import com.aaronsr.nothingtv.Ui;
import java.awt.image.BufferedImage;
import java.util.Arrays;

/** Comprueba la composición compartida con Android sin sobrescribir las capturas del repo. */
public class RenderTest extends Preview {
    int recorded, calls;
    boolean cached;
    float selectedSize, otherSize, center;

    RenderTest() throws Exception {
        super(new BufferedImage(Ui.WIDTH, Ui.HEIGHT, BufferedImage.TYPE_INT_RGB).createGraphics());
    }

    @Override public boolean beginRows() { return !cached; }
    @Override public void endRows() { recorded++; }
    @Override public void icon(String pkg, float x, float y, float side, int ink) {
        calls++;
        if (pkg.equals("a")) {
            selectedSize = side;
            center = x + side / 2;
        } else otherSize = side;
    }

    public static void main(String[] args) throws Exception {
        RenderTest p = new RenderTest();
        for (boolean library : new boolean[]{false,true}) {
            Ui.State s = new Ui.State();
            s.library = library;
            s.apps = s.catalog = Arrays.asList("a","b");
            s.labels = s.titles = Arrays.asList("A","B");
            p.cached = false;
            Ui.draw(p,s);
            float rest = p.selectedSize, other = p.otherSize, center = p.center;
            s.launchPress = 1;
            Ui.draw(p,s);
            assert p.selectedSize > rest && p.otherSize == other;
            assert Math.abs(center - p.center) < .001;
            int calls = p.calls, recorded = p.recorded;
            p.cached = true;
            s.dynamicBackground = true;
            Ui.draw(p,s);
            assert p.calls == calls && p.recorded == recorded;
            p.cached = false;
            s.launchPress = 0;
            Ui.draw(p,s);
            assert p.selectedSize == rest && p.calls > calls;
        }
        p.g.dispose();
        System.out.println("Expansión, centro, retorno y reutilización de filas OK");
    }
}
