/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.command.CommandSender
 *  org.bukkit.permissions.PermissionDefault
 */
package dev.valkdz.cdisc.permission;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.bukkit.command.CommandSender;
import org.bukkit.permissions.PermissionDefault;

public final class PermissionRule {
    private final List<String> entries;

    private PermissionRule(List<String> entries) {
        this.entries = entries;
    }

    public static PermissionRule parse(Object raw) {
        ArrayList<String> entries = new ArrayList<String>();
        if (raw instanceof Iterable) {
            Iterable many = (Iterable)raw;
            for (Object one : many) {
                String entry = PermissionRule.clean(one);
                if (entry == null) continue;
                entries.add(entry);
            }
        } else {
            String entry = PermissionRule.clean(raw);
            if (entry != null) {
                entries.add(entry);
            }
        }
        return new PermissionRule(List.copyOf(entries));
    }

    private static String clean(Object raw) {
        if (raw == null) {
            return null;
        }
        String text = String.valueOf(raw).trim();
        return text.isEmpty() ? null : text;
    }

    public boolean isEmpty() {
        return this.entries.isEmpty();
    }

    public boolean test(CommandSender sender) {
        for (String entry : this.entries) {
            if (!PermissionRule.matches(sender, entry)) continue;
            return true;
        }
        return false;
    }

    private static boolean matches(CommandSender sender, String entry) {
        boolean bl;
        boolean negated = entry.startsWith("!");
        String subject = negated ? entry.substring(1).trim() : entry;
        PermissionDefault word = PermissionRule.word(subject);
        if (word == null) {
            bl = sender.hasPermission(subject);
        } else {
            switch (word) {
                default: {
                    throw new IncompatibleClassChangeError();
                }
                case TRUE: {
                    bl = true;
                    break;
                }
                case FALSE: {
                    bl = false;
                    break;
                }
                case OP: {
                    bl = sender.isOp();
                    break;
                }
                case NOT_OP: {
                    bl = !sender.isOp();
                }
            }
        }
        boolean held = bl;
        return negated != held;
    }

    public PermissionDefault asDefault() {
        if (this.entries.size() != 1) {
            return null;
        }
        String only = this.entries.get(0);
        if (only.startsWith("!")) {
            PermissionDefault word = PermissionRule.word(only.substring(1).trim());
            if (word == PermissionDefault.OP) {
                return PermissionDefault.NOT_OP;
            }
            if (word == PermissionDefault.NOT_OP) {
                return PermissionDefault.OP;
            }
            if (word == PermissionDefault.TRUE) {
                return PermissionDefault.FALSE;
            }
            if (word == PermissionDefault.FALSE) {
                return PermissionDefault.TRUE;
            }
            return null;
        }
        return PermissionRule.word(only);
    }

    private static PermissionDefault word(String entry) {
        return switch (entry.toLowerCase(Locale.ROOT)) {
            case "true", "yes", "all", "everyone" -> PermissionDefault.TRUE;
            case "false", "no", "none", "nobody" -> PermissionDefault.FALSE;
            case "op", "operator", "ops" -> PermissionDefault.OP;
            case "notop", "not-op", "not_op" -> PermissionDefault.NOT_OP;
            default -> null;
        };
    }

    public String toString() {
        return this.entries.size() == 1 ? this.entries.get(0) : String.join((CharSequence)", ", this.entries);
    }
}

