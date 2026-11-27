package ru.masedhelper;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import net.minecraft.class_124;
import net.minecraft.class_2558;
import net.minecraft.class_2561;
import net.minecraft.class_2568;
import net.minecraft.class_310;
import net.minecraft.class_5250;

/** Сборка и отправка команд наказаний, очередь авто-режима, журнал. */
public class Punisher {

    private final Deque<String> queue = new ArrayDeque<>();
    private long lastSent = 0;
    private final Map<String, Long> lastPunished = new HashMap<>();
    private final Map<String, Long> lastReported = new HashMap<>();

    /** Последнее найденное нарушение — его применяет клавиша Y и кнопка в меню. */
    public Detector.Violation pending;

    public static String buildCommand(Config cfg, Config.RuleDef r, String nick) {
        String tpl = switch (r.type.toUpperCase(Locale.ROOT)) {
            case "MUTE" -> cfg.muteCommand;
            case "BANIP" -> cfg.banIpCommand;
            default -> cfg.banCommand;
        };
        String cmd = tpl.replace("{nick}", nick)
                .replace("{time}", r.time == null ? "" : r.time)
                .replace("{rule}", r.id)
                .replace("{title}", r.title == null ? "" : r.title);
        cmd = cmd.replaceAll("\\s+", " ").strip();
        if (cmd.startsWith("/")) cmd = cmd.substring(1);
        return cmd;
    }

    /** Отправить команду на сервер (без "/"). */
    public static void send(String cmd) {
        class_310 mc = class_310.method_1551();
        if (mc.field_1724 == null || mc.field_1724.field_3944 == null) return;
        if (cmd.startsWith("/")) cmd = cmd.substring(1);
        mc.field_1724.field_3944.method_45730(cmd);
    }

    public void punish(Config cfg, String nick, String ruleId) {
        Config.RuleDef r = cfg.rule(ruleId);
        if (r == null) {
            MasedHelper.say(class_2561.method_43470("Нет правила " + ruleId).method_27692(class_124.field_1061));
            return;
        }
        String cmd = buildCommand(cfg, r, nick);
        send(cmd);
        lastPunished.put(nick.toLowerCase(Locale.ROOT), System.currentTimeMillis());
        log("PUNISH " + nick + " " + r.id + " -> /" + cmd);
        if (r.removeDonate) {
            MasedHelper.say(class_2561.method_43470("Правило " + r.id + ": не забудь снять донат у " + nick + "!")
                    .method_27692(class_124.field_1065));
        }
        if (pending != null && pending.nick().equalsIgnoreCase(nick)) pending = null;
    }

    /** Обработка найденного нарушения с учётом режима. */
    public void onViolation(Config cfg, Detector.Violation v) {
        long now = System.currentTimeMillis();
        String key = v.nick().toLowerCase(Locale.ROOT) + "|" + v.ruleId();
        Long prev = lastReported.get(key);
        if (prev != null && now - prev < cfg.dedupeSec * 1000L) return;
        lastReported.put(key, now);

        Config.RuleDef r = cfg.rule(v.ruleId());
        if (r == null) return;
        String cmd = buildCommand(cfg, r, v.nick());
        log("DETECT " + v.nick() + " " + v.ruleId() + " (" + v.reason() + "): " + v.message());

        if ("AUTO".equalsIgnoreCase(cfg.mode)) {
            Long lp = lastPunished.get(v.nick().toLowerCase(Locale.ROOT));
            if (lp != null && now - lp < cfg.autoCooldownSec * 1000L) return;
            lastPunished.put(v.nick().toLowerCase(Locale.ROOT), now);
            queue.add(cmd);
            log("AUTO -> /" + cmd);
            MasedHelper.say(class_2561.method_43470("[MH] ").method_27692(class_124.field_1079)
                    .method_10852(class_2561.method_43470("Авто: /" + cmd).method_27692(class_124.field_1061))
                    .method_10852(class_2561.method_43470("  «" + cut(v.message()) + "»").method_27692(class_124.field_1080)));
            if (r.removeDonate)
                MasedHelper.say(class_2561.method_43470("Правило " + r.id + ": не забудь снять донат у " + v.nick() + "!")
                        .method_27692(class_124.field_1065));
            MasedHelper.ping(cfg);
            return;
        }

        pending = v;
        class_5250 line = class_2561.method_43470("[MH] ").method_27692(class_124.field_1065)
                .method_10852(class_2561.method_43470(v.nick()).method_27695(class_124.field_1068, class_124.field_1067))
                .method_10852(class_2561.method_43470(" → " + r.id + " ").method_27692(class_124.field_1061))
                .method_10852(class_2561.method_43470("(" + v.reason() + ") ").method_27692(class_124.field_1054))
                .method_10852(class_2561.method_43470("«" + cut(v.message()) + "» ").method_27692(class_124.field_1080))
                .method_10852(button("[НАКАЗАТЬ]", class_124.field_1060, "/" + cmd,
                        "Вставит в чат: /" + cmd + "\nНажми Enter. Или клавиша Y — сразу."))
                .method_10852(class_2561.method_43470(" "))
                .method_10852(button("[ИГНОР]", class_124.field_1063, "/mh ignore " + v.nick(),
                        "Больше не проверять этого игрока"));
        MasedHelper.say(line);
        MasedHelper.ping(cfg);
    }

    private static class_5250 button(String text, class_124 color, String suggest, String hover) {
        return class_2561.method_43470(text).method_27694(s -> s.method_10977(color).method_10982(true)
                .method_10958(new class_2558.class_10610(suggest))
                .method_10949(new class_2568.class_10613(class_2561.method_43470(hover))));
    }

    /** Вызывать каждый тик: отправляет команды авто-режима с паузой. */
    public void tick(Config cfg) {
        if (queue.isEmpty()) return;
        long now = System.currentTimeMillis();
        if (now - lastSent < cfg.autoGlobalIntervalSec * 1000L) return;
        lastSent = now;
        send(queue.poll());
    }

    public void applyPending(Config cfg) {
        if (pending == null) {
            MasedHelper.say(class_2561.method_43470("[MH] Нет нарушения для применения").method_27692(class_124.field_1080));
            return;
        }
        Detector.Violation v = pending;
        punish(cfg, v.nick(), v.ruleId());
        MasedHelper.say(class_2561.method_43470("[MH] Применено: " + v.nick() + " " + v.ruleId()).method_27692(class_124.field_1060));
    }

    static String cut(String s) {
        return s.length() > 60 ? s.substring(0, 57) + "..." : s;
    }

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public static void log(String line) {
        try {
            Files.createDirectories(Config.dir());
            Files.writeString(Config.dir().resolve("log.txt"),
                    "[" + LocalDateTime.now().format(TS) + "] " + line + System.lineSeparator(),
                    StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception ignored) {
        }
    }
}
