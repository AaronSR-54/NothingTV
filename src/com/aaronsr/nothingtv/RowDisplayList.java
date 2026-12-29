package com.aaronsr.nothingtv;

import android.graphics.Canvas;
import android.graphics.RenderNode;

/** Se instancia solo en API 29+. El desplazamiento y la transición se aplican desde el lienzo padre. */
@android.annotation.TargetApi(29)
final class RowDisplayList {
    private final RenderNode node = new RenderNode("NothingTV rows");
    private Canvas parent;

    RowDisplayList() {
        node.setPosition(0, 0, Ui.WIDTH, Ui.HEIGHT * 2);
        node.setClipToBounds(false);
    }

    boolean ready() { return node.hasDisplayList(); }
    boolean recording() { return parent != null; }

    Canvas record(Canvas target) {
        parent = target;
        return node.beginRecording();
    }

    Canvas finish() {
        node.endRecording();
        Canvas target = parent;
        parent = null;
        draw(target);
        return target;
    }

    void draw(Canvas target) { target.drawRenderNode(node); }
    void clear() { node.discardDisplayList(); }
}
