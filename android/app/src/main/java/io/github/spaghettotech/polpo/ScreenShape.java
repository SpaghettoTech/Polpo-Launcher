package io.github.spaghettotech.polpo;

import java.util.List;

/**
 * The home on screens of different shapes. A page made for one of them is cut
 * in two where nothing is cut through, and the halves stand side by side on a
 * wide screen, or one above the other on a narrow one.
 *
 * Places are {x, y, w, h} in parts of the space for the content.
 */
final class ScreenShape {

    private ScreenShape() {
    }

    /** The kind of screen: each has a layout of its own. */
    static String of(float wide, float tall) {
        float a = tall / Math.max(1f, wide);
        return (a > 1.2f ? "tall" : a < 0.83f ? "wide" : "square") + (Math.min(wide, tall) >= 600f ? "_large" : "");
    }

    /**
     * Moves everything in place. What finds no place gets x = -1.
     *
     * @param panels the notifications and the terminal, null when hidden
     * @param cards  the widgets
     * @param from   width and height in pixels these were made for
     * @param to     width and height now
     * @param fold   where a hinge begins and ends across the width, or null
     */
    static void arrange(float[][] panels, List<float[]> cards, float[] from, float[] to, float[] fold) {
        float turn = to[0] / to[1] / (from[0] / from[1]);
        // What hung over the edge of the content comes in.
        float low = 0f, high = 1f;
        for (float[] c : cards) {
            low = Math.min(low, c[0]);
            high = Math.max(high, c[0] + c[2]);
        }
        for (float[] c : cards) {
            c[0] = (c[0] - low) / (high - low);
            c[2] /= high - low;
        }
        boolean wider = to[0] / to[1] > 0.78f && (turn > 1.6f || fold != null && turn > 1.1f);
        if (wider) {
            split(panels, cards, from, to, fold, cut(panels, cards));
        } else if (turn < 0.69f) {
            flip(panels, cards);
            float at = cut(panels, cards);
            boolean clean = !cards.isEmpty();
            for (float[] c : cards)
                clean &= !crosses(c, at);
            if (clean)
                split(panels, cards, new float[] { from[1], from[0] }, new float[] { to[1], to[0] }, null, at);
            flip(panels, cards);
            if (!clean)
                fit(cards, 0, to[0] / from[0], to[1] / from[1]);
        } else {
            fit(cards, 0, to[0] / from[0], to[1] / from[1]);
        }
    }

    private static void flip(float[][] panels, List<float[]> cards) {
        for (float[] p : panels)
            flip(p);
        for (float[] c : cards)
            flip(c);
    }

    private static void flip(float[] r) {
        if (r == null)
            return;
        float t = r[0];
        r[0] = r[1];
        r[1] = t;
        t = r[2];
        r[2] = r[3];
        r[3] = t;
    }

    private static boolean crosses(float[] r, float at) {
        return r[1] < at - 0.02f && r[1] + r[3] > at + 0.02f;
    }

    /** The height at which the page is cut. */
    private static float cut(float[][] panels, List<float[]> cards) {
        float best = 0.5f, least = Float.MAX_VALUE;
        for (float at = 0.25f; at <= 0.751f; at += 0.005f) {
            float cost = Math.abs(at - 0.5f);
            for (float[] c : cards)
                if (crosses(c, at))
                    cost += 10f;
            for (int i = 0; i < panels.length; i++)
                if (panels[i] != null && crosses(panels[i], at))
                    cost += (i == 0 ? 2f : 1f) * Math.min(at - panels[i][1], panels[i][1] + panels[i][3] - at);
            if (cost < least - 0.0001f) {
                least = cost;
                best = at;
            }
        }
        return best;
    }

    private static void split(float[][] panels, List<float[]> cards, float[] from, float[] to, float[] fold, float at) {
        int shown = 0;
        for (float[] p : panels)
            shown += p != null ? 1 : 0;
        if (cards.isEmpty() && shown < 2)
            return; // alone it takes all there is
        float left = fold != null ? fold[0] : 0.5f, right = fold != null ? fold[1] : 0.5f;
        int[] cardsIn = new int[2], panelsIn = new int[2];
        for (float[] c : cards)
            cardsIn[c[1] + c[3] / 2 < at ? 0 : 1]++;
        for (float[] p : panels)
            if (p != null)
                panelsIn[p[1] + p[3] / 2 < at ? 0 : 1]++;
        for (float[] p : panels) {
            if (p == null)
                continue;
            int half = p[1] + p[3] / 2 < at ? 0 : 1;
            float low = half == 0 ? 0f : at, high = half == 0 ? at : 1f;
            float y0 = Math.max(p[1], low), y1 = Math.min(p[1] + p[3], high);
            place(p, half, left, right, at, y0, y1);
            if (cardsIn[half] == 0 && panelsIn[half] == 1) {
                p[1] = 0f;
                p[3] = 1f;
            }
        }
        for (float[] c : cards) {
            if (crosses(c, at)) {
                c[0] = c[1] = -1f;
                continue;
            }
            int half = c[1] + c[3] / 2 < at ? 0 : 1;
            place(c, half, left, right, at, Math.max(c[1], half == 0 ? 0f : at), Math.min(c[1] + c[3], half == 0 ? at : 1f));
        }
        for (int half = 0; half < 2; half++) {
            float room = half == 0 ? left : 1f - right, tall = half == 0 ? at : 1f - at;
            java.util.ArrayList<float[]> some = new java.util.ArrayList<>();
            for (float[] c : cards)
                if (c[0] >= 0f && (c[0] >= right - 0.001f) == (half == 1))
                    some.add(c);
            fit(some, half == 0 ? 0f : right, to[0] * room / from[0], to[1] / (from[1] * tall));
        }
    }

    private static void place(float[] r, int half, float left, float right, float at, float y0, float y1) {
        float room = half == 0 ? left : 1f - right;
        r[0] = (half == 0 ? 0f : right) + r[0] * room;
        r[2] *= room;
        float low = half == 0 ? 0f : at, tall = half == 0 ? at : 1f - at;
        r[1] = Math.max(0f, (y0 - low) / tall);
        r[3] = Math.min(1f - r[1], (y1 - y0) / tall);
    }

    /** Cards do not grow without end: beyond a point the space stays free. */
    private static void fit(List<float[]> cards, float edge, float growW, float growH) {
        float w = Math.min(1f, 1.6f / growW), h = Math.min(1f, 1.45f / growH);
        for (float[] c : cards) {
            if (c[0] < 0f)
                continue;
            c[0] = edge + (c[0] - edge) * w;
            c[2] *= w;
            c[1] *= h;
            c[3] *= h;
        }
    }

    // ── A wide screen ───────────────────────────────────────────────────────

    static final int CLOCK = 7, DOCK = 6, CALENDAR = 2, BAR = 8, NOTICES = 9;
    /** What a widget needs to be of use, in dp, its best proportion, and how gladly it takes free space. */
    private static final float[][] NEEDS = {
            { 230, 118, 1.9f, 1f }, { 120, 110, 1.2f, 2f }, { 190, 180, 1f, 1f }, { 136, 116, 1f, 0.3f },
            { 170, 236, 0.78f, 0.3f }, { 190, 120, 1.6f, 1.5f }, { 150, 110, 1.2f, 0.3f }, { 190, 100, 1.8f, 0.5f },
            { 120, 180, 0.7f, 0.3f }, { 220, 180, 1.2f, 1f }, { 150, 118, 1.3f, 1f }, { 150, 116, 1.4f, 1f },
            { 210, 118, 1.7f, 4f } };

    /**
     * The home of a wide screen, thought out for it: at the left the hour, the
     * notifications and the favourite apps, beside them the widgets on one even
     * grid that takes all the height, with the same gap everywhere.
     *
     * @param kinds  which widget each card is
     * @param wide   width of the space in dp, tall its height
     * @param fold   where a hinge begins and ends in parts of the width, or null: the grid stands beyond it
     * @param bar    the command bar is shown
     * @param margin at the outer edges in dp, gap between the parts, air what a card leaves free inside its edge
     */
    static void desk(float[][] panels, List<float[]> cards, List<Integer> kinds, float wide, float tall, float margin,
            float gap, float air, float[] fold, boolean bar) {
        boolean large = tall > 480f;
        float x0 = margin, y0 = gap + air, w = wide - margin - gap - air, h = tall - 2 * y0;
        float[] clock = null, dock = null, middle = null;
        List<float[]> rest = new java.util.ArrayList<>();
        List<Integer> what = new java.util.ArrayList<>();
        int shown = (panels[0] != null ? 1 : 0) + (panels[1] != null ? 1 : 0);
        for (int i = 0; i < cards.size(); i++) {
            int k = kinds.get(i);
            if (k == CLOCK)
                clock = cards.get(i);
            else if (k == DOCK)
                dock = cards.get(i);
            else if (k == CALENDAR && shown == 0 && large)
                middle = cards.get(i);
            else {
                rest.add(cards.get(i));
                what.add(k);
            }
        }
        boolean side = clock != null || dock != null || middle != null || shown > 0;
        if (fold != null && !side && rest.size() > 1) {
            // Nothing for the first half but widgets.
            int half = rest.size() / 2;
            grid(rest.subList(0, half), what.subList(0, half), x0, y0, fold[0] * wide - gap - x0, h, gap, wide, tall, 0.3f);
            rest = rest.subList(half, rest.size());
            what = what.subList(half, what.size());
            x0 = fold[1] * wide + gap;
            w = wide - gap - air - x0;
        }
        if (side) {
            float sw = fold != null ? fold[0] * wide - gap - x0 : rest.isEmpty() ? Math.min(w, large ? 620f : 420f) : Math.max(204f, Math.min(large ? 312f : 236f, w * 0.31f));
            float top = y0, low = y0 + h;
            if (clock != null) {
                float ch = shown == 0 && middle == null ? Math.min(h * 0.55f, large ? 220f : 150f) : Math.min(h * 0.36f, large ? 148f : 96f);
                put(clock, x0, top, sw, ch, wide, tall);
                top += ch + gap;
            }
            if (dock != null) {
                float dh = Math.min(h * (shown > 0 ? 0.23f : 0.30f), large ? 84f : 68f);
                put(dock, x0, low - dh, sw, dh, wide, tall);
                low -= dh + gap;
            }
            if (middle != null)
                put(middle, x0, top, sw, Math.min(low - top, sw * 1.15f), wide, tall);
            float each = shown == 0 ? 0f : (low - top - gap * (shown - 1)) / shown;
            for (float[] p : panels)
                if (p != null) {
                    put(p, x0, top, sw, Math.max(48f, each), wide, tall);
                    top += each + gap;
                }
            x0 = fold != null ? fold[1] * wide + gap : x0 + sw + gap;
            w = wide - gap - air - x0;
        }
        // Too many to be of use: first goes what the home shows already, then all get smaller.
        if (!grid(rest, what, x0, y0, w, h, gap, wide, tall, 0.8f) && bar)
            drop(rest, what, BAR);
        if (!grid(rest, what, x0, y0, w, h, gap, wide, tall, 0.8f) && panels[0] != null)
            drop(rest, what, NOTICES);
        grid(rest, what, x0, y0, w, h, gap, wide, tall, 0.3f);
    }

    /** Leaves out the widget of this kind. */
    private static void drop(List<float[]> cards, List<Integer> kinds, int kind) {
        int i = kinds.indexOf(kind);
        if (i < 0)
            return;
        cards.get(i)[0] = cards.get(i)[1] = -1f;
        cards.remove(i);
        kinds.remove(i);
    }

    private static void put(float[] r, float x, float y, float w, float h, float wide, float tall) {
        r[0] = x / wide;
        r[1] = y / tall;
        r[2] = w / wide;
        r[3] = h / tall;
    }

    /** Tries many ways to lay the cards on grids of some sizes and keeps the one that suits them best. */
    private static boolean grid(List<float[]> cards, List<Integer> kinds, float x0, float y0, float w, float h, float gap,
            float wide, float tall, float least) {
        int n = cards.size();
        if (n == 0)
            return true;
        java.util.Random dice = new java.util.Random(7);
        int[][] best = null;
        float cheapest = Float.MAX_VALUE, bestW = 0f, bestH = 0f;
        for (float ease = 1f; best == null && ease > least; ease -= 0.06f) // with little room all get smaller
        for (int rows = 1; rows <= 4; rows++)
            for (int cols = 1; cols <= 8; cols++) {
                float cw = (w - gap * (cols - 1)) / cols, ch = (h - gap * (rows - 1)) / rows;
                if (cols * rows < n || cw < 84f * ease || rows > 1 && ch < 84f * Math.max(0.75f, ease))
                    continue;
                List<Integer> order = new java.util.ArrayList<>();
                for (int i = 0; i < n; i++)
                    order.add(i);
                order.sort((a, b) -> Float.compare(NEEDS[kinds.get(b)][3], NEEDS[kinds.get(a)][3]));
                for (int t = 0; t < 40; t++) {
                    int[][] at = lay(order, kinds, cols, rows, cw, ch, gap, ease);
                    java.util.Collections.shuffle(order, dice);
                    if (at == null)
                        continue;
                    float cost = 0f, area = 0f;
                    for (int i = 0; i < n; i++) {
                        float[] need = NEEDS[kinds.get(i)];
                        float pw = at[i][2] * (cw + gap) - gap, ph = at[i][3] * (ch + gap) - gap;
                        cost += Math.abs((float) Math.log(pw / ph / need[2]));
                        cost += 6f * Math.max(0f, need[0] / pw - 1f) + 6f * Math.max(0f, need[1] / ph - 1f);
                        cost -= 1.1f * need[3] * (pw * ph) / (w * h);
                        // The one that shows most stands first.
                        cost += 0.05f * need[3] * (at[i][0] + at[i][1]);
                        area += at[i][2] * at[i][3];
                    }
                    cost += 5f * (1f - area / (cols * rows));
                    if (cost < cheapest) {
                        cheapest = cost;
                        best = at;
                        bestW = cw;
                        bestH = ch;
                    }
                }
            }
        for (int i = 0; i < n; i++) {
            if (best == null) { // more than the screen can hold: each finds a place by itself
                cards.get(i)[0] = cards.get(i)[1] = -1f;
                continue;
            }
            int[] a = best[i];
            put(cards.get(i), x0 + a[0] * (bestW + gap), y0 + a[1] * (bestH + gap), a[2] * (bestW + gap) - gap,
                    a[3] * (bestH + gap) - gap, wide, tall);
        }
        return best != null;
    }

    /** Each card in the first free place, then the free cells go to those beside them. */
    private static int[][] lay(List<Integer> order, List<Integer> kinds, int cols, int rows, float cw, float ch,
            float gap, float ease) {
        int[][] at = new int[order.size()][];
        boolean[][] full = new boolean[rows][cols];
        for (int i : order) {
            float[] need = NEEDS[kinds.get(i)];
            int sw = Math.min(cols, (int) Math.ceil((need[0] * ease + gap) / (cw + gap) - 0.04f)),
                    sh = Math.min(rows, (int) Math.ceil((need[1] * ease + gap) / (ch + gap) - 0.04f));
            search:
            for (int y = 0; y + sh <= rows; y++)
                for (int x = 0; x + sw <= cols; x++)
                    if (free(full, x, y, sw, sh)) {
                        at[i] = new int[] { x, y, sw, sh };
                        fill(full, x, y, sw, sh);
                        break search;
                    }
            if (at[i] == null)
                return null;
        }
        for (boolean grew = true; grew;) {
            grew = false;
            for (int i : order) {
                int[] a = at[i];
                float pw = a[2] * (cw + gap), ph = a[3] * (ch + gap);
                boolean broad = pw / ph < NEEDS[kinds.get(i)][2]; // first the way that suits its proportion
                for (int turn = 0; turn < 2 && !grew; turn++)
                    if (broad == (turn == 0)) {
                        if (a[0] + a[2] < cols && free(full, a[0] + a[2], a[1], 1, a[3]))
                            a[2]++;
                        else if (a[0] > 0 && free(full, a[0] - 1, a[1], 1, a[3])) {
                            a[0]--;
                            a[2]++;
                        } else
                            continue;
                        grew = true;
                    } else {
                        if (a[1] + a[3] < rows && free(full, a[0], a[1] + a[3], a[2], 1))
                            a[3]++;
                        else if (a[1] > 0 && free(full, a[0], a[1] - 1, a[2], 1)) {
                            a[1]--;
                            a[3]++;
                        } else
                            continue;
                        grew = true;
                    }
                if (grew) {
                    fill(full, a[0], a[1], a[2], a[3]);
                    break;
                }
            }
        }
        return at;
    }

    private static boolean free(boolean[][] full, int x, int y, int w, int h) {
        for (int j = y; j < y + h; j++)
            for (int i = x; i < x + w; i++)
                if (full[j][i])
                    return false;
        return true;
    }

    private static void fill(boolean[][] full, int x, int y, int w, int h) {
        for (int j = y; j < y + h; j++)
            for (int i = x; i < x + w; i++)
                full[j][i] = true;
    }
}
