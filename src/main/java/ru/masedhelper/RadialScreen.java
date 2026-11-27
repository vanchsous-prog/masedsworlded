package ru.masedhelper;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.class_11908;
import net.minecraft.class_11909;
import net.minecraft.class_124;
import net.minecraft.class_2561;
import net.minecraft.class_332;
import net.minecraft.class_342;
import net.minecraft.class_437;

/** Круговое меню модератора. ЛКМ — выбрать, ПКМ — назад, Esc — закрыть. */
public class RadialScreen extends class_437 {

    private enum Page { MAIN, RULES, MORE, TARGET, PREV }

    private record Item(String label, String hint, int color, Runnable action) {}

    private Page page = Page.MAIN;
    private final List<Item> items = new ArrayList<>();
    private int hovered = -1;
    private class_342 nickBox;
    private float anim = 0f;

    private static final int C_TEXT = 0xFFFFFFFF;
    private static final int C_DIM = 0xFFAAAAAA;
    private static final int C_MUTE = 0xFFFFC94A;
    private static final int C_BAN = 0xFFFF5A5A;
    private static final int C_ACT = 0xFF6FD3FF;
    private static final int C_NAV = 0xFFB98CFF;

    public RadialScreen() {
        super(class_2561.method_43470("MasedWorld Helper"));
    }

    @Override
    protected void method_25426() {
        nickBox = new class_342(field_22793, field_22789 / 2 - 70, field_22790 - 32, 140, 18, class_2561.method_43470("Ник"));
        nickBox.method_1880(16);
        nickBox.method_1852(MasedHelper.target);
        nickBox.method_47404(class_2561.method_43470("ник нарушителя").method_27692(class_124.field_1063));
        nickBox.method_1863(s -> MasedHelper.target = s.strip());
        method_37063(nickBox);
        build();
    }

    @Override
    public void method_25432() {
        MasedHelper.rememberTarget(MasedHelper.target);
        super.method_25432();
    }

    @Override
    public boolean method_25421() {
        return false;
    }

    // ---------------- Пункты ----------------

    private static String humanTime(String t) {
        if (t == null || t.isBlank()) return "навсегда";
        return t.replace("mo", "мес").replace("m", "м").replace("h", "ч").replace("d", "д").replace("s", "с");
    }

    private static String typeName(String type) {
        return switch (type.toUpperCase(Locale.ROOT)) {
            case "MUTE" -> "Мут";
            case "BANIP" -> "IP-бан";
            default -> "Бан";
        };
    }

    private void go(Page p) {
        page = p;
        anim = 0f;
        build();
    }

    private boolean needTarget() {
        if (MasedHelper.target.isBlank()) {
            MasedHelper.say(class_2561.method_43470("[MH] Сначала укажи ник (поле внизу, «Цель» или наведи прицел на игрока)")
                    .method_27692(class_124.field_1061));
            return false;
        }
        return true;
    }

    private void run(String cmdTemplate) {
        if (cmdTemplate.contains("{nick}") && !needTarget()) return;
        Punisher.send(cmdTemplate.replace("{nick}", MasedHelper.target));
        method_25419();
    }

    private void build() {
        items.clear();
        Config cfg = MasedHelper.cfg;
        switch (page) {
            case MAIN -> {
                items.add(new Item("Наказать ▸", "Выбрать правило 6.x / 7.x", C_BAN, () -> go(Page.RULES)));
                Detector.Violation p = MasedHelper.punisher.pending;
                items.add(new Item(p == null ? "Последнее —" : "⚡ " + p.nick() + " " + p.ruleId(),
                        p == null ? "Нарушений пока нет" : "Наказать за: " + p.reason() + " «" + Punisher.cut(p.message()) + "»",
                        p == null ? C_DIM : C_MUTE, () -> {
                    if (MasedHelper.punisher.pending != null) {
                        MasedHelper.punisher.applyPending(cfg);
                        method_25419();
                    }
                }));
                for (Config.Action a : cfg.mainActions)
                    items.add(new Item(a.label, "/" + a.command, C_ACT, () -> run(a.command)));
                items.add(new Item("Ещё ▸", "Другие действия", C_NAV, () -> go(Page.MORE)));
                items.add(new Item("Цель ▸", "Выбрать из последних писавших в чат", C_NAV, () -> go(Page.TARGET)));
                items.add(new Item("Режим: " + MasedHelper.modeName(cfg.mode), "Выкл → подсказки → авто", C_NAV, () -> {
                    String next = switch (cfg.mode.toUpperCase(Locale.ROOT)) {
                        case "OFF" -> "suggest";
                        case "SUGGEST" -> "auto";
                        default -> "off";
                    };
                    MasedHelper.setMode(next);
                    build();
                }));
            }
            case RULES -> {
                for (Config.RuleDef r : cfg.rules) {
                    String label = r.id + " " + typeName(r.type) + " " + humanTime(r.time);
                    String hint = r.title + (r.removeDonate ? " (+ снять донат)" : "") + " → /"
                            + Punisher.buildCommand(cfg, r, MasedHelper.target.isBlank() ? "<ник>" : MasedHelper.target);
                    int color = r.type.equalsIgnoreCase("MUTE") ? C_MUTE : C_BAN;
                    items.add(new Item(label, hint, color, () -> {
                        if (!needTarget()) return;
                        MasedHelper.punisher.punish(cfg, MasedHelper.target, r.id);
                        method_25419();
                    }));
                }
                items.add(new Item("◂ Назад", "", C_NAV, () -> go(Page.MAIN)));
            }
            case MORE -> {
                for (Config.Action a : cfg.moreActions)
                    items.add(new Item(a.label, "/" + a.command, C_ACT, () -> run(a.command)));
                items.add(new Item("Перезагр.", "Перечитать config.json", C_NAV, () -> {
                    MasedHelper.reload();
                    build();
                }));
                items.add(new Item("◂ Назад", "", C_NAV, () -> go(Page.MAIN)));
            }
            case TARGET -> {
                items.add(new Item("Предыдущие ▸", "Кого ты выбирал раньше", C_NAV, () -> go(Page.PREV)));
                for (String n : MasedHelper.targets())
                    items.add(new Item(n, "Сделать целью", C_TEXT, () -> {
                        MasedHelper.target = n;
                        nickBox.method_1852(n);
                        go(Page.MAIN);
                    }));
                if (MasedHelper.targets().isEmpty())
                    items.add(new Item("Пусто", "Никто ещё не писал в чат", C_DIM, () -> go(Page.MAIN)));
                items.add(new Item("◂ Назад", "", C_NAV, () -> go(Page.MAIN)));
            }
            case PREV -> {
                if (cfg.targetHistory != null)
                    for (String n : cfg.targetHistory)
                        items.add(new Item(n, "Сделать целью", C_TEXT, () -> {
                            MasedHelper.target = n;
                            nickBox.method_1852(n);
                            go(Page.MAIN);
                        }));
                if (items.isEmpty())
                    items.add(new Item("Пусто", "Ты ещё никого не выбирал", C_DIM, () -> go(Page.TARGET)));
                items.add(new Item("◂ Назад", "", C_NAV, () -> go(Page.TARGET)));
            }
        }
    }

    // ---------------- Геометрия ----------------

    private int cx() { return field_22789 / 2; }
    private int cy() { return (field_22790 - 40) / 2; }
    private int radius() { return Math.max(60, Math.min(120, (field_22790 - 40) / 2 - 30)); }

    private double angleOf(int i) {
        return -Math.PI / 2 + i * 2 * Math.PI / items.size();
    }

    private int pick(double mx, double my) {
        double dx = mx - cx(), dy = my - cy();
        double dist = Math.sqrt(dx * dx + dy * dy);
        if (dist < 28 || dist > radius() + 80 || items.isEmpty()) return -1;
        double a = Math.atan2(dy, dx) + Math.PI / 2;           // 0 = верх
        double step = 2 * Math.PI / items.size();
        a = (a + step / 2) % (2 * Math.PI);
        if (a < 0) a += 2 * Math.PI;
        return (int) (a / step) % items.size();
    }

    // ---------------- Отрисовка ----------------

    @Override
    public void method_25420(class_332 g, int mouseX, int mouseY, float delta) {
        // фон убран: рисуем только круг
    }

    @Override
    public void method_25394(class_332 g, int mouseX, int mouseY, float delta) {
        super.method_25394(g, mouseX, mouseY, delta);
        anim = Math.min(1f, anim + delta * 0.25f);
        float ease = 1f - (1f - anim) * (1f - anim);
        int cx = cx(), cy = cy();
        int r = (int) (radius() * (0.6f + 0.4f * ease));

        hovered = nickBox.method_25370() && mouseY > field_22790 - 40 ? -1 : pick(mouseX, mouseY);

        // кольцо из точек, подсвеченный сектор
        int n = Math.max(1, items.size());
        int dots = 96;
        for (int d = 0; d < dots; d++) {
            double a = -Math.PI / 2 + d * 2 * Math.PI / dots;
            int sector = (int) Math.round((a + Math.PI / 2) / (2 * Math.PI / n)) % n;
            boolean hot = sector == hovered;
            int rr = r - 30;
            int x = cx + (int) (Math.cos(a) * rr), y = cy + (int) (Math.sin(a) * rr);
            int s = hot ? 2 : 1;
            g.method_25294(x - s, y - s, x + s + 1, y + s + 1, hot ? items.get(hovered).color : 0x66FFFFFF);
        }

        // центр
        g.method_25294(cx - 26, cy - 14, cx + 26, cy + 14, 0xCC101018);
        outline(g, cx - 26, cy - 14, 52, 28, 0xFF444455);
        String tgt = MasedHelper.target.isBlank() ? "нет цели" : MasedHelper.target;
        g.method_25300(field_22793, pageTitle(), cx, cy - 10, C_DIM);
        g.method_25300(field_22793, fit(tgt, 90), cx, cy + 2, MasedHelper.target.isBlank() ? C_BAN : C_TEXT);

        // линия к выбранному
        if (hovered >= 0) {
            double a = angleOf(hovered);
            for (int k = 28; k < r - 34; k += 3) {
                int x = cx + (int) (Math.cos(a) * k), y = cy + (int) (Math.sin(a) * k);
                g.method_25294(x, y, x + 1, y + 1, items.get(hovered).color);
            }
        }

        // пункты
        for (int i = 0; i < items.size(); i++) {
            Item it = items.get(i);
            double a = angleOf(i);
            int x = cx + (int) (Math.cos(a) * r), y = cy + (int) (Math.sin(a) * r);
            String label = fit(it.label, 110);
            int w = field_22793.method_1727(label) + 12, h = 18;
            boolean hot = i == hovered;
            int bx = x - w / 2, by = y - h / 2;
            g.method_25294(bx, by, bx + w, by + h, hot ? 0xEE22222E : 0xCC101018);
            outline(g, bx, by, w, h, hot ? it.color : 0xFF333344);
            if (hot) g.method_25294(bx, by + h - 2, bx + w, by + h, it.color);
            g.method_25303(field_22793, label, bx + 6, by + 5, hot ? it.color : C_TEXT);
        }

        // подсказка
        String hint = hovered >= 0 ? items.get(hovered).hint : "ЛКМ — выбрать · ПКМ — назад · Esc — закрыть";
        if (!hint.isEmpty()) g.method_25300(field_22793, fit(hint, field_22789 - 20), cx, field_22790 - 46, C_DIM);
    }

    private String pageTitle() {
        return switch (page) {
            case MAIN -> "Цель";
            case RULES -> "Правило";
            case MORE -> "Ещё";
            case TARGET -> "Выбор";
            case PREV -> "Раньше";
        };
    }

    private String fit(String s, int max) {
        if (field_22793.method_1727(s) <= max) return s;
        while (s.length() > 1 && field_22793.method_1727(s + "…") > max) s = s.substring(0, s.length() - 1);
        return s + "…";
    }

    private static void outline(class_332 g, int x, int y, int w, int h, int c) {
        g.method_25294(x, y, x + w, y + 1, c);
        g.method_25294(x, y + h - 1, x + w, y + h, c);
        g.method_25294(x, y, x + 1, y + h, c);
        g.method_25294(x + w - 1, y, x + w, y + h, c);
    }

    // ---------------- Ввод ----------------

    @Override
    public boolean method_25402(class_11909 event, boolean doubleClick) {
        if (super.method_25402(event, doubleClick)) return true;
        int target = pick(event.comp_4798(), event.comp_4799());
        if (event.method_74245() == 1) {
            if (page == Page.MAIN) method_25419();
            else go(Page.MAIN);
            return true;
        }
        if (event.method_74245() == 0 && target >= 0) {
            items.get(target).action.run();
            return true;
        }
        return false;
    }

    @Override
    public boolean method_25404(class_11908 event) {
        if (!nickBox.method_25370()) {
            int k = event.comp_4795();
            if (k >= 49 && k <= 57) {                       // 1..9 — быстрый выбор
                int i = k - 49;
                if (i < items.size()) items.get(i).action.run();
                return true;
            }
        }
        return super.method_25404(event);
    }
}
