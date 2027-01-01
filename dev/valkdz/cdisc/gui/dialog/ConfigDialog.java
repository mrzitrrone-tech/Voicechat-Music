/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  io.papermc.paper.dialog.Dialog
 *  io.papermc.paper.dialog.DialogResponseView
 *  io.papermc.paper.registry.data.dialog.ActionButton
 *  io.papermc.paper.registry.data.dialog.DialogBase
 *  io.papermc.paper.registry.data.dialog.DialogBase$DialogAfterAction
 *  io.papermc.paper.registry.data.dialog.DialogRegistryEntry$Builder
 *  io.papermc.paper.registry.data.dialog.action.DialogAction
 *  io.papermc.paper.registry.data.dialog.body.DialogBody
 *  io.papermc.paper.registry.data.dialog.body.PlainMessageDialogBody
 *  io.papermc.paper.registry.data.dialog.input.DialogInput
 *  io.papermc.paper.registry.data.dialog.type.DialogType
 *  net.kyori.adventure.audience.Audience
 *  net.kyori.adventure.dialog.DialogLike
 *  net.kyori.adventure.text.Component
 *  net.kyori.adventure.text.event.ClickCallback$Options
 *  net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
 *  org.bukkit.Bukkit
 *  org.bukkit.entity.Entity
 *  org.bukkit.entity.Player
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.gui.dialog;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.config.ConfigEditor;
import dev.valkdz.cdisc.gui.dialog.Dialogs;
import dev.valkdz.cdisc.util.Tasks;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.DialogRegistryEntry;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.body.PlainMessageDialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import java.time.Duration;
import java.time.temporal.TemporalAmount;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.dialog.DialogLike;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

final class ConfigDialog {
    private static final int PAGE_SIZE = 12;
    private static final int INPUT_WIDTH = 300;
    private static final int TAB_WIDTH = 100;
    private static final long IDLE_MS = Duration.ofMinutes(15L).toMillis();
    private static final ClickCallback.Options CLICKS = (ClickCallback.Options)ClickCallback.Options.builder().uses(1).lifetime((TemporalAmount)Duration.ofMillis(IDLE_MS)).build();
    private static final Map<UUID, Session> SESSIONS = new ConcurrentHashMap<UUID, Session>();

    private ConfigDialog() {
    }

    static boolean permitted(Main plugin, Player player) {
        return player.isOnline() && player.hasPermission("cdisc.admin.config") && plugin.cdiscConfig().isConfigDialogEnabled() && Dialogs.supported();
    }

    static void open(Main plugin, Player player) {
        if (!ConfigDialog.permitted(plugin, player)) {
            return;
        }
        long now = System.currentTimeMillis();
        SESSIONS.values().removeIf(s -> now - s.touched > IDLE_MS);
        Session session = new Session(player.getUniqueId());
        SESSIONS.put(session.owner, session);
        ConfigDialog.show(plugin, player, session, List.of());
    }

    private static void show(Main plugin, Player player, Session session, List<Component> notices) {
        List<ConfigEditor.Field> fields;
        try {
            fields = ConfigEditor.fields(plugin, session.file);
        }
        catch (Exception e) {
            plugin.getLogger().warning("Settings window could not read " + session.file + ": " + String.valueOf(e));
            fields = List.of();
        }
        int pages = Math.max(1, (fields.size() + 12 - 1) / 12);
        session.page = Math.max(0, Math.min(session.page, pages - 1));
        List<ConfigEditor.Field> shown = fields.subList(session.page * 12, Math.min(fields.size(), (session.page + 1) * 12));
        int generation = ++session.generation;
        Map pending = session.pending.getOrDefault(session.file, Map.of());
        ArrayList<DialogInput> inputs = new ArrayList<DialogInput>();
        for (int i = 0; i < shown.size(); ++i) {
            inputs.add(ConfigDialog.input(plugin, player, "f" + i, shown.get(i), pending.get(shown.get(i).path()), session.revealed));
        }
        ArrayList<PlainMessageDialogBody> body = new ArrayList<PlainMessageDialogBody>();
        for (Component component : notices) {
            body.add(DialogBody.plainMessage((Component)component));
        }
        body.add(DialogBody.plainMessage((Component)ConfigDialog.text(plugin, player, "config_dialog.hint", new Object[0])));
        body.add(DialogBody.plainMessage((Component)ConfigDialog.text(plugin, player, "config_dialog.page", session.page + 1, pages)));
        if (session.pendingCount() > 0) {
            body.add(DialogBody.plainMessage((Component)ConfigDialog.text(plugin, player, "config_dialog.pending", session.pendingCount())));
        }
        ArrayList<ActionButton> buttons = new ArrayList<ActionButton>();
        for (String file : ConfigEditor.FILES) {
            String color = file.equals(session.file) ? "\u00a7a\u00a7n" : "\u00a77";
            buttons.add(ConfigDialog.button(plugin, session, generation, shown, ConfigDialog.legacy(color + file), 100, (p, s) -> {
                s.file = file;
                s.page = 0;
            }));
        }
        if (session.page > 0) {
            buttons.add(ConfigDialog.button(plugin, session, generation, shown, ConfigDialog.text(plugin, player, "config_dialog.prev", new Object[0]), 100, (p, s) -> --s.page));
        }
        buttons.add(ConfigDialog.saveButton(plugin, session, generation, shown, ConfigDialog.text(plugin, player, "config_dialog.save", new Object[0])));
        if (fields.stream().anyMatch(f -> f.kind() == ConfigEditor.Kind.SECRET)) {
            String string = session.revealed ? "config_dialog.conceal" : "config_dialog.reveal";
            buttons.add(ConfigDialog.button(plugin, session, generation, shown, ConfigDialog.text(plugin, player, string, new Object[0]), 100, (p, s) -> {
                boolean bl = s.revealed = !s.revealed;
                if (s.revealed) {
                    plugin.getLogger().info(p.getName() + " (" + String.valueOf(p.getUniqueId()) + ") revealed the secrets of " + s.file + " in the settings window.");
                }
            }));
        }
        if (session.page < pages - 1) {
            buttons.add(ConfigDialog.button(plugin, session, generation, shown, ConfigDialog.text(plugin, player, "config_dialog.next", new Object[0]), 100, (p, s) -> ++s.page));
        }
        ActionButton actionButton = ActionButton.create((Component)ConfigDialog.text(plugin, player, "config_dialog.close", new Object[0]), null, (int)100, (DialogAction)DialogAction.customClick((view, audience) -> SESSIONS.remove(session.owner, session), (ClickCallback.Options)CLICKS));
        DialogBase base = DialogBase.builder((Component)ConfigDialog.text(plugin, player, "config_dialog.title", session.file)).canCloseWithEscape(true).pause(false).afterAction(DialogBase.DialogAfterAction.CLOSE).body(body).inputs(inputs).build();
        ConfigDialog.audience(player).showDialog((DialogLike)Dialog.create(factory -> ((DialogRegistryEntry.Builder)factory.empty()).base(base).type((DialogType)DialogType.multiAction((List)buttons).exitAction(close).columns(4).build())));
    }

    private static DialogInput input(Main plugin, Player player, String key, ConfigEditor.Field field, Object pending, boolean revealed) {
        String initial;
        Component label = ConfigDialog.legacy("\u00a7f" + field.label());
        if (field.kind() == ConfigEditor.Kind.BOOL) {
            boolean bl;
            if (pending instanceof Boolean) {
                Boolean b = (Boolean)pending;
                bl = b;
            } else {
                bl = Boolean.TRUE.equals(field.value());
            }
            boolean initial2 = bl;
            return DialogInput.bool((String)key, (Component)label).initial(initial2).build();
        }
        if (field.kind() == ConfigEditor.Kind.SECRET && revealed) {
            label = ConfigDialog.text(plugin, player, "config_dialog.secret_shown", field.label());
            initial = pending != null ? ConfigDialog.displayOf(pending) : field.display();
        } else if (field.kind() == ConfigEditor.Kind.SECRET) {
            boolean set = field.value() != null && !field.display().isEmpty();
            label = ConfigDialog.text(plugin, player, set ? "config_dialog.secret_set" : "config_dialog.secret_empty", field.label());
            initial = "";
        } else {
            initial = pending != null ? ConfigDialog.displayOf(pending) : field.display();
        }
        return DialogInput.text((String)key, (Component)label).initial(initial.length() > 1024 ? initial.substring(0, 1024) : initial).maxLength(1024).width(300).build();
    }

    private static String displayOf(Object value) {
        String string;
        if (value instanceof List) {
            List list = (List)value;
            string = String.join((CharSequence)", ", list.stream().map(String::valueOf).toList());
        } else {
            string = String.valueOf(value);
        }
        return string;
    }

    private static ActionButton button(Main plugin, Session session, int generation, List<ConfigEditor.Field> shown, Component label, int width, Step step) {
        return ActionButton.create((Component)label, null, (int)width, (DialogAction)DialogAction.customClick((view, audience) -> ConfigDialog.handle(plugin, session, generation, audience, player -> {
            List<Component> errors = ConfigDialog.stash(plugin, player, session, shown, view);
            if (errors.isEmpty()) {
                step.run((Player)player, session);
            }
            ConfigDialog.show(plugin, player, session, errors);
        }), (ClickCallback.Options)CLICKS));
    }

    private static ActionButton saveButton(Main plugin, Session session, int generation, List<ConfigEditor.Field> shown, Component label) {
        return ActionButton.create((Component)label, null, (int)100, (DialogAction)DialogAction.customClick((view, audience) -> ConfigDialog.handle(plugin, session, generation, audience, player -> {
            List<Component> errors = ConfigDialog.stash(plugin, player, session, shown, view);
            ConfigDialog.show(plugin, player, session, errors.isEmpty() ? ConfigDialog.save(plugin, player, session) : errors);
        }), (ClickCallback.Options)CLICKS));
    }

    private static void handle(Main plugin, Session session, int generation, Audience audience, Consumer<Player> action) {
        Player owner = Bukkit.getPlayer((UUID)session.owner);
        if (owner == null) {
            return;
        }
        Tasks.onEntity((Plugin)plugin, (Entity)owner, () -> {
            boolean current;
            Player player;
            if (!(audience instanceof Player) || !(player = (Player)audience).getUniqueId().equals(session.owner)) {
                return;
            }
            boolean bl = current = SESSIONS.get(session.owner) == session && session.generation == generation;
            if (!current || System.currentTimeMillis() - session.touched > IDLE_MS) {
                SESSIONS.remove(session.owner, session);
                ConfigDialog.audience(player).sendMessage(ConfigDialog.text(plugin, player, "config_dialog.expired", new Object[0]));
                return;
            }
            if (!ConfigDialog.permitted(plugin, player)) {
                SESSIONS.remove(session.owner, session);
                ConfigDialog.audience(player).closeDialog();
                plugin.getLogger().warning(player.getName() + " used the settings window without cdisc.admin.config or while it is switched off; nothing was changed.");
                ConfigDialog.audience(player).sendMessage(ConfigDialog.text(plugin, player, "perms.denied", "cdisc.admin.config"));
                return;
            }
            session.touched = System.currentTimeMillis();
            action.accept(player);
        });
    }

    private static List<Component> stash(Main plugin, Player player, Session session, List<ConfigEditor.Field> shown, DialogResponseView view) {
        Map pending = session.pending.computeIfAbsent(session.file, f -> new LinkedHashMap());
        ArrayList<Component> errors = new ArrayList<Component>();
        for (int i = 0; i < shown.size(); ++i) {
            boolean masked;
            ConfigEditor.Field field = shown.get(i);
            String key = "f" + i;
            if (field.kind() == ConfigEditor.Kind.BOOL) {
                Boolean value = view.getBoolean(key);
                if (value == null) continue;
                if (value.equals(field.value())) {
                    pending.remove(field.path());
                    continue;
                }
                pending.put(field.path(), value);
                continue;
            }
            String raw = view.getText(key);
            boolean bl = masked = field.kind() == ConfigEditor.Kind.SECRET && !session.revealed;
            if (raw == null || masked && raw.isEmpty()) continue;
            if (!masked && raw.trim().equals(field.display())) {
                pending.remove(field.path());
                continue;
            }
            try {
                pending.put(field.path(), ConfigEditor.parse(field.kind(), raw));
                continue;
            }
            catch (IllegalArgumentException e) {
                errors.add(ConfigDialog.text(plugin, player, "config_dialog.bad_value", field.label(), plugin.getMessageManager().get(player, "config_dialog.bad_" + e.getMessage(), new Object[0])));
            }
        }
        if (pending.isEmpty()) {
            session.pending.remove(session.file);
        }
        return errors;
    }

    private static List<Component> save(Main plugin, Player player, Session session) {
        if (session.pendingCount() == 0) {
            return List.of(ConfigDialog.text(plugin, player, "config_dialog.nothing", new Object[0]));
        }
        int written = 0;
        for (Map.Entry<String, Map<String, Object>> entry : new ArrayList<Map.Entry<String, Map<String, Object>>>(session.pending.entrySet())) {
            String file = entry.getKey();
            Map<String, Object> changes = entry.getValue();
            Map<String, ConfigEditor.Kind> kinds = ConfigDialog.kindsOf(plugin, file);
            try {
                ConfigEditor.write(plugin, file, changes);
            }
            catch (Exception e) {
                plugin.getLogger().warning(player.getName() + " could not save " + file + " from the settings window: " + e.getMessage());
                if (written > 0) {
                    plugin.reloadEverything();
                }
                return List.of(ConfigDialog.text(plugin, player, "config_dialog.failed", file, String.valueOf(e.getMessage())));
            }
            for (Map.Entry<String, Object> change : changes.entrySet()) {
                boolean secret = !kinds.containsKey(change.getKey()) || kinds.get(change.getKey()) == ConfigEditor.Kind.SECRET;
                plugin.getLogger().info(player.getName() + " (" + String.valueOf(player.getUniqueId()) + ") set " + file + " " + ConfigEditor.labelOf(change.getKey()) + " to " + (secret ? "<hidden>" : ConfigDialog.displayOf(change.getValue())) + " in the settings window.");
            }
            written += changes.size();
            session.pending.remove(file);
        }
        plugin.reloadEverything();
        return List.of(ConfigDialog.text(plugin, player, "config_dialog.saved", written));
    }

    private static Map<String, ConfigEditor.Kind> kindsOf(Main plugin, String file) {
        LinkedHashMap<String, ConfigEditor.Kind> kinds = new LinkedHashMap<String, ConfigEditor.Kind>();
        try {
            for (ConfigEditor.Field field : ConfigEditor.fields(plugin, file)) {
                kinds.put(field.path(), field.kind());
            }
        }
        catch (Exception exception) {
            // empty catch block
        }
        return kinds;
    }

    private static Component text(Main plugin, Player player, String key, Object ... args) {
        return ConfigDialog.legacy(plugin.getMessageManager().get(player, key, args));
    }

    private static Audience audience(Player player) {
        return (Audience)player;
    }

    private static Component legacy(String text) {
        return LegacyComponentSerializer.legacySection().deserialize(text == null ? "" : text);
    }

    private static final class Session {
        final UUID owner;
        final Map<String, Map<String, Object>> pending = new LinkedHashMap<String, Map<String, Object>>();
        String file = ConfigEditor.FILES.get(0);
        int page;
        int generation;
        boolean revealed;
        long touched = System.currentTimeMillis();

        Session(UUID owner) {
            this.owner = owner;
        }

        int pendingCount() {
            return this.pending.values().stream().mapToInt(Map::size).sum();
        }
    }

    private static interface Step {
        public void run(Player var1, Session var2);
    }
}

