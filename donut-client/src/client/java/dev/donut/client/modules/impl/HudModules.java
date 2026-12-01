package dev.donut.client.modules.impl;

import dev.donut.client.modules.HudModule;
import dev.donut.client.modules.ModuleCategory;
import dev.donut.client.modules.ModuleManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** Small, always-on-top readouts that the click GUI can switch on individually. */
public final class HudModules {
    private HudModules() { }

    public static void register(ModuleManager manager) {
        manager.register(new Fps());
        manager.register(new Ping());
        manager.register(new Coordinates());
        manager.register(new Speedometer());
        manager.register(new Clock());
        manager.register(new Watermark());
        manager.register(new Potions());
        manager.register(new Armor());
        manager.register(new Totems());
    }

    abstract static class Line extends HudModule {
        Line(String id, String name, String description) {
            super(id, name, ModuleCategory.HUD, description, Anchor.TOP_LEFT);
        }
    }

    static final class Fps extends Line {
        Fps() {
            super("fps", "FPS", "Frame rate readout.");
        }

        @Override
        public List<String> lines(Minecraft client) {
            return List.of("FPS " + client.getFps());
        }
    }

    static final class Ping extends Line {
        Ping() {
            super("ping", "Ping", "Server latency readout.");
        }

        @Override
        public List<String> lines(Minecraft client) {
            LocalPlayer player = client.player;
            if (player == null || client.getConnection() == null) return List.of();
            PlayerInfo info = client.getConnection().getPlayerInfo(player.getUUID());
            return List.of("Ping " + (info == null ? 0 : info.getLatency()) + "ms");
        }
    }

    static final class Coordinates extends Line {
        private final dev.donut.client.modules.Setting.Toggle labels =
                add(new dev.donut.client.modules.Setting.Toggle("labels", "XYZ labels", true));

        Coordinates() {
            super("coords", "Coordinates", "Your position, rounded to blocks.");
        }

        @Override
        public List<String> lines(Minecraft client) {
            LocalPlayer player = client.player;
            if (player == null) return List.of();
            String value = player.getBlockX() + ", " + player.getBlockY() + ", " + player.getBlockZ();
            return List.of(labels.value() ? "XYZ " + value : value);
        }
    }

    static final class Speedometer extends Line {
        Speedometer() {
            super("bps", "Speed", "Blocks per second while moving.");
        }

        @Override
        public List<String> lines(Minecraft client) {
            LocalPlayer player = client.player;
            if (player == null) return List.of();
            Vec3 motion = player.getDeltaMovement();
            double bps = Math.sqrt(motion.x * motion.x + motion.z * motion.z) * 20.0;
            return List.of(String.format(Locale.ROOT, "%.1f bps", bps));
        }
    }

    static final class Clock extends Line {
        Clock() {
            super("time", "World Time", "In-game clock.");
        }

        @Override
        public List<String> lines(Minecraft client) {
            if (client.level == null) return List.of();
            long time = client.level.getDayTime() % 24000L;
            long hours = (time / 1000L + 6L) % 24L;
            long minutes = time % 1000L * 60L / 1000L;
            return List.of(String.format(Locale.ROOT, "%02d:%02d", hours, minutes));
        }
    }

    static final class Watermark extends HudModule {
        Watermark() {
            super("watermark", "Watermark", ModuleCategory.HUD, "Client name in the corner.", Anchor.TOP_RIGHT);
        }

        @Override
        public List<String> lines(Minecraft client) {
            return List.of("Taco Client");
        }
    }

    static final class Potions extends Line {
        Potions() {
            super("potions", "Potion Effects", "Active effect timers.");
        }

        @Override
        public List<String> lines(Minecraft client) {
            LocalPlayer player = client.player;
            if (player == null || player.getActiveEffects().isEmpty()) return List.of();
            List<String> rows = new ArrayList<>();
            for (MobEffectInstance effect : player.getActiveEffects()) {
                int seconds = effect.getDuration() / 20;
                rows.add(effect.getEffect().value().getDisplayName().getString() + " "
                        + (seconds >= 60 ? seconds / 60 + "m" : seconds + "s"));
                if (rows.size() == 6) break;
            }
            return rows;
        }
    }

    static final class Armor extends Line {
        Armor() {
            super("armor", "Armor", "Durability left on each worn piece.");
        }

        @Override
        public List<String> lines(Minecraft client) {
            LocalPlayer player = client.player;
            if (player == null) return List.of();
            int percent = 0;
            for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST,
                    EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                ItemStack stack = player.getItemBySlot(slot);
                if (stack.isEmpty() || stack.getMaxDamage() <= 0) continue;
                percent += Math.round(100f * (stack.getMaxDamage() - stack.getDamageValue()) / stack.getMaxDamage());
            }
            return List.of("Armor " + percent / 4 + "%");
        }
    }

    static final class Totems extends Line {
        Totems() {
            super("totems", "Totem Count", "Totems carried in your inventory.");
        }

        @Override
        public List<String> lines(Minecraft client) {
            LocalPlayer player = client.player;
            if (player == null) return List.of();
            int count = 0;
            for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
                if (player.getInventory().getItem(slot).is(Items.TOTEM_OF_UNDYING)) count++;
            }
            return List.of("Totems " + count);
        }
    }
}
