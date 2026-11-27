package ru.masedhelper;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.class_1109;
import net.minecraft.class_124;
import net.minecraft.class_1657;
import net.minecraft.class_2561;
import net.minecraft.class_304;
import net.minecraft.class_310;
import net.minecraft.class_3417;
import net.minecraft.class_3675;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

public class MasedHelper implements ClientModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("masedhelper");

    public static Config cfg;
    public static Detector detector;
    public static final Punisher punisher = new Punisher();
    /** Последние писавшие в чат — для быстрого выбора цели в меню. */
    public static final LinkedList<String> recentNicks = new LinkedList<>();
    public static String target = "";

    private static class_304 radialKey, applyKey;
    private static final List<class_304> customKeys = new ArrayList<>();
    private static final List<Config.CustomBind> activeCustomBinds = new ArrayList<>();
    private static boolean radialOpenedForPress = false;

    @Override
    public void onInitializeClient() {
        reload();
        registerCustomBinds();

        radialKey = KeyBindingHelper.registerKeyBinding(new class_304(
                "key.masedhelper.radial", class_3675.class_307.field_1668, GLFW.GLFW_KEY_R, class_304.class_11900.field_62556));
        applyKey = KeyBindingHelper.registerKeyBinding(new class_304(
                "key.masedhelper.apply", class_3675.class_307.field_1668, GLFW.GLFW_KEY_Y, class_304.class_11900.field_62556));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            punisher.tick(cfg);
            // KeyBinding.isPressed() может сбрасываться Minecraft при открытом Screen.
            // Поэтому для режима «удерживать R» читаем физическое состояние клавиши напрямую.
            boolean radialHeld = GLFW.glfwGetKey(mc.method_22683().method_4490(), GLFW.GLFW_KEY_R) == GLFW.GLFW_PRESS;
            if (radialHeld && !radialOpenedForPress) {
                radialOpenedForPress = true;
                if (mc.field_1755 == null) {
                    String looked = lookedAt(mc);
                    if (looked != null) target = looked;
                    else if (target.isEmpty() && punisher.pending != null) target = punisher.pending.nick();
                    mc.method_1507(new RadialScreen());
                }
            } else if (!radialHeld && radialOpenedForPress) {
                radialOpenedForPress = false;
                if (mc.field_1755 instanceof RadialScreen) mc.method_1507(null);
            }
            while (applyKey.method_1436()) punisher.applyPending(cfg);
            for (int i = 0; i < customKeys.size(); i++) {
                while (customKeys.get(i).method_1436()) runCustomCommand(activeCustomBinds.get(i).command);
            }
        });

        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) onChatLine(message.getString());
        });
        ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, time) ->
                onChatLine(message.getString()));

        ClientCommandRegistrationCallback.EVENT.register((d, ctx) -> {
        d.register(literal("s").then(argument("nick", StringArgumentType.word())
                .suggests((c, b) -> {
                    for (String n : recentNicks) b.suggest(n);
                    return b.buildFuture();
                })
                .executes(c -> {
                    String n = StringArgumentType.getString(c, "nick");
                    rememberTarget(n);
                    Punisher.send(cfg.tpHereCommand.replace("{nick}", n));
                    say(class_2561.method_43470("[MH] Телепорт к себе: " + n).method_27692(class_124.field_1060));
                    return 1;
                })));
        d.register(literal("mh")
                .executes(c -> {
                    help();
                    return 1;
                })
                .then(literal("reload").executes(c -> {
                    reload();
                    say(class_2561.method_43470("[MH] Конфиг перезагружен").method_27692(class_124.field_1060));
                    return 1;
                }))
                .then(literal("mode").then(argument("m", StringArgumentType.word())
                        .suggests((c, b) -> {
                            b.suggest("off");
                            b.suggest("suggest");
                            b.suggest("auto");
                            return b.buildFuture();
                        })
                        .executes(c -> {
                            setMode(StringArgumentType.getString(c, "m"));
                            return 1;
                        })))
                .then(literal("punish").then(argument("nick", StringArgumentType.word())
                        .then(argument("rule", StringArgumentType.word())
                                .suggests((c, b) -> {
                                    for (Config.RuleDef r : cfg.rules) b.suggest(r.id);
                                    return b.buildFuture();
                                })
                                .executes(c -> {
                                    punisher.punish(cfg, StringArgumentType.getString(c, "nick"),
                                            StringArgumentType.getString(c, "rule"));
                                    return 1;
                                }))))
                .then(literal("ignore").then(argument("nick", StringArgumentType.word()).executes(c -> {
                    String n = StringArgumentType.getString(c, "nick");
                    toggle(cfg.ignoredNicks, n, "игнор");
                    return 1;
                })))
                .then(literal("staff").then(argument("nick", StringArgumentType.word()).executes(c -> {
                    String n = StringArgumentType.getString(c, "nick");
                    toggle(cfg.staffNicks, n, "персонал");
                    return 1;
                })))
                .then(literal("test").then(argument("text", StringArgumentType.greedyString()).executes(c -> {
                    Detector.Violation v = detector.test(StringArgumentType.getString(c, "text"));
                    say(class_2561.method_43470(v == null ? "[MH] Нарушений не найдено"
                                    : "[MH] Нарушение " + v.ruleId() + " (" + v.reason() + ")")
                            .method_27692(v == null ? class_124.field_1060 : class_124.field_1061));
                    return 1;
                })))
                .then(literal("apply").executes(c -> {
                    punisher.applyPending(cfg);
                    return 1;
                }))
                .then(literal("menu").executes(c -> {
                    class_310 mc = class_310.method_1551();
                    mc.execute(() -> mc.method_1507(new RadialScreen()));
                    return 1;
                }))
                .then(literal("run").then(argument("name", StringArgumentType.word())
                        .suggests((c, b) -> {
                            for (Config.CustomCommand cmd : cfg.customCommands) b.suggest(cmd.name);
                            return b.buildFuture();
                        })
                        .executes(c -> {
                            String name = StringArgumentType.getString(c, "name");
                            Config.CustomCommand found = findCustomCommand(name);
                            if (found == null) say(class_2561.method_43470("[MH] Неизвестная команда: " + name).method_27692(class_124.field_1061));
                            else runCustomCommand(found.command);
                            return 1;
                        })))
        );
        });
        LOG.info("MasedWorld Helper загружен");
    }

    private static void registerCustomBinds() {
        customKeys.clear();
        activeCustomBinds.clear();
        for (Config.CustomBind bind : cfg.customBinds) {
            if (bind == null || bind.keyCode <= 0 || bind.command == null || bind.command.isBlank()) continue;
            String id = (bind.name == null || bind.name.isBlank()) ? "custom" : bind.name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]+", "_");
            customKeys.add(KeyBindingHelper.registerKeyBinding(new class_304(
                    "key.masedhelper.custom." + id, class_3675.class_307.field_1668,
                    bind.keyCode, class_304.class_11900.field_62556)));
            activeCustomBinds.add(bind);
        }
    }

    private static Config.CustomCommand findCustomCommand(String name) {
        if (cfg.customCommands == null) return null;
        for (Config.CustomCommand cmd : cfg.customCommands)
            if (cmd != null && cmd.name != null && cmd.name.equalsIgnoreCase(name)) return cmd;
        return null;
    }

    private static void runCustomCommand(String template) {
        if (template == null || template.isBlank()) return;
        String command = template.replace("{nick}", target == null ? "" : target).trim();
        if (command.startsWith("/")) command = command.substring(1);
        if (!command.isBlank()) Punisher.send(command);
    }

    public static void reload() {
        cfg = Config.load();
        detector = new Detector(cfg);
    }

    private static void help() {
        say(class_2561.method_43470("""
                [MasedWorld Helper]
                R — круговое меню, Y — наказать за последнее нарушение
                /mh mode off|suggest|auto — режим слежения (сейчас: %s)
                /mh punish <ник> <правило> — наказать по правилу
                /mh ignore <ник> — вкл/выкл игнор игрока
                /mh staff <ник> — вкл/выкл ник как персонал (для 6.2)
                /s <ник> — телепортировать игрока к себе
                /mh test <текст> — проверить фразу детектором
                /mh reload — перечитать config/masedhelper/config.json""".formatted(cfg.mode))
                .method_27692(class_124.field_1075));
    }

    public static void setMode(String m) {
        m = m.toUpperCase(Locale.ROOT);
        if (!m.equals("OFF") && !m.equals("SUGGEST") && !m.equals("AUTO")) {
            say(class_2561.method_43470("[MH] Режимы: off, suggest, auto").method_27692(class_124.field_1061));
            return;
        }
        cfg.mode = m;
        cfg.save();
        say(class_2561.method_43470("[MH] Режим: " + modeName(m)).method_27692(class_124.field_1060));
    }

    public static String modeName(String m) {
        return switch (m.toUpperCase(Locale.ROOT)) {
            case "OFF" -> "выключен";
            case "AUTO" -> "АВТО-наказание";
            default -> "подсказки";
        };
    }

    private static void toggle(List<String> list, String nick, String what) {
        boolean removed = list.removeIf(s -> s.equalsIgnoreCase(nick));
        if (!removed) list.add(nick);
        cfg.save();
        detector = new Detector(cfg);
        say(class_2561.method_43470("[MH] " + nick + (removed ? " убран из списка: " : " добавлен в список: ") + what)
                .method_27692(class_124.field_1054));
    }

    private static void onChatLine(String line) {
        if (line.startsWith("[MH]") || line.startsWith("[MasedWorld Helper]")) return;
        Detector.Parsed p = detector.parse(line);
        if (p == null) return;
        class_310 mc = class_310.method_1551();
        String self = mc.field_1724 != null ? mc.field_1724.method_5477().getString() : "";

        recentNicks.removeIf(n -> n.equalsIgnoreCase(p.nick()));
        recentNicks.addFirst(p.nick());
        while (recentNicks.size() > 8) recentNicks.removeLast();

        if ("OFF".equalsIgnoreCase(cfg.mode)) return;
        if (p.nick().equalsIgnoreCase(self)) return;
        for (String n : cfg.ignoredNicks) if (n.equalsIgnoreCase(p.nick())) return;
        for (String n : cfg.staffNicks) if (n.equalsIgnoreCase(p.nick())) return;

        Detector.Violation v = detector.check(p.nick(), p.msg());
        if (v == null) return;

        // оскорбление игрока (6.1) дополнительно проверяет ИИ: «ты ...» наказываем, «я ...» нет
        if (cfg.llm7Enabled && v.ruleId().equals("6.1") && !v.reason().startsWith("угроза")) {
            final Detector.Violation viol = v;
            Llm7.isDirectedInsult(cfg, p.msg()).thenAccept(directed -> {
                if (Boolean.FALSE.equals(directed)) {
                    Punisher.log("LLM7 SKIP " + viol.nick() + ": " + viol.message());
                    return;
                }
                class_310.method_1551().execute(() -> punisher.onViolation(cfg, viol));
            });
        } else {
            punisher.onViolation(cfg, v);
        }
    }

    /** Запоминает цель в список «предыдущих целей». */
    public static void rememberTarget(String nick) {
        if (nick == null || !nick.matches("[A-Za-z0-9_]{3,16}")) return;
        if (cfg.targetHistory == null) cfg.targetHistory = new ArrayList<>();
        if (!cfg.targetHistory.isEmpty() && cfg.targetHistory.get(0).equalsIgnoreCase(nick)) return;
        cfg.targetHistory.removeIf(n -> n.equalsIgnoreCase(nick));
        cfg.targetHistory.add(0, nick);
        while (cfg.targetHistory.size() > 10) cfg.targetHistory.remove(cfg.targetHistory.size() - 1);
        cfg.save();
    }

    private static String lookedAt(class_310 mc) {
        if (mc.field_1692 instanceof class_1657 pl && pl != mc.field_1724) return pl.method_5477().getString();
        return null;
    }

    public static List<String> targets() {
        List<String> out = new ArrayList<>(recentNicks);
        return out;
    }

    public static void say(class_2561 c) {
        class_310 mc = class_310.method_1551();
        mc.execute(() -> mc.field_1705.method_1743().method_1812(c));
    }

    public static void ping(Config cfg) {
        if (!cfg.soundAlert) return;
        class_310 mc = class_310.method_1551();
        mc.execute(() -> mc.method_1483().method_4873(class_1109.method_47978(class_3417.field_14622, 1.6f)));
    }
}
